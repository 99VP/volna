package com.volna.player.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Обрезает локальный трек в отдельную копию через Media3 Transformer. */
@androidx.annotation.OptIn(UnstableApi::class)
object TrimExporter {

    suspend fun export(
        context: Context,
        track: Track,
        title: String,
        artist: String,
        startMs: Long,
        endMs: Long,
    ): String {
        val source = track.localUri ?: throw IllegalStateException("Нет локального файла")
        val safeTitle = safeName(title.ifBlank { track.title })
        val start = startMs.coerceAtLeast(0L)
        val end = if (endMs > start) endMs else track.durationMs
        // Копия без обрезки — просто копируем файл, без перекодирования.
        if (start == 0L && end <= 0L) {
            return copyOriginal(context, track, title.ifBlank { track.title })
        }
        // MP4/AAC режем без перекодирования: это в разы быстрее Transformer.
        if (end > start) {
            fastSegments(context, track, safeTitle, listOf(start to end))?.let { return it }
        }
        return exportInternal(context, safeTitle, trimOptimization = true) { transformer, path ->
            val item = MediaItem.Builder()
                .setUri(source)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(title.ifBlank { track.title })
                        .setArtist(artist.ifBlank { track.artist })
                        .build(),
                )
                .apply {
                    if (startMs > 0L || endMs > startMs) {
                        val clip = MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(startMs.coerceAtLeast(0L))
                        if (endMs > startMs) clip.setEndPositionMs(endMs)
                        setClippingConfiguration(clip.build())
                    }
                }
                .build()
            transformer.start(item, path)
        }
    }

    /** Вырезает отмеченные участки и склеивает оставшиеся куски в один файл. */
    suspend fun exportSegments(
        context: Context,
        track: Track,
        title: String,
        artist: String,
        segments: List<Pair<Long, Long>>,
    ): String {
        val source = track.localUri ?: throw IllegalStateException("Нет локального файла")
        if (segments.isEmpty()) throw IllegalStateException("Нечего вырезать")
        val safeTitle = safeName(title.ifBlank { track.title })
        fastSegments(context, track, safeTitle, segments)?.let { return it }
        return exportInternal(context, safeTitle) { transformer, path ->
            val items = segments.map { (from, to) ->
                val item = MediaItem.Builder()
                    .setUri(source)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(title.ifBlank { track.title })
                            .setArtist(artist.ifBlank { track.artist })
                            .build(),
                    )
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(from.coerceAtLeast(0L))
                            .setEndPositionMs(to)
                            .build(),
                    )
                    .build()
                EditedMediaItem.Builder(item)
                    .setRemoveVideo(true)
                    .build()
            }
            transformer.start(
                Composition.Builder(EditedMediaItemSequence(items)).build(),
                path,
            )
        }
    }

    /**
     * Быстрый путь для MP4/AAC: копирует сжатые сэмплы в новый MP4 без
     * перекодирования. Если формат не подходит, возвращает null и работает Transformer.
     */
    private suspend fun fastSegments(
        context: Context,
        track: Track,
        safeTitle: String,
        segments: List<Pair<Long, Long>>,
    ): String? {
        val source = track.localUri ?: return null
        val temp = File(context.cacheDir, "cut-${System.nanoTime()}.mp4")
        return try {
            val ok = withContext(Dispatchers.IO) {
                copyAacSegments(context, source, temp, segments)
            }
            if (ok && temp.length() > 0L) {
                withContext(Dispatchers.IO) {
                    copyToMusic(context, temp, "$safeTitle.m4a")
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            temp.delete()
        }
    }

    private fun copyAacSegments(
        context: Context,
        source: String,
        temp: File,
        segments: List<Pair<Long, Long>>,
    ): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(context, Uri.parse(source), null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm") {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return false
            extractor.selectTrack(trackIndex)

            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                44100
            }
            val frameUs = 1024L * 1_000_000L / sampleRate.coerceAtLeast(8000)
            val maxSize = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(64 * 1024)
            } else {
                256 * 1024
            }
            val buffer = ByteBuffer.allocateDirect(maxSize)
            val info = MediaCodec.BufferInfo()

            val out = MediaMuxer(temp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = out
            val outTrack = out.addTrack(format)
            out.start()

            var outputUs = 0L
            var wrote = false
            for ((fromMs, toMs) in segments) {
                if (toMs <= fromMs) continue
                val fromUs = fromMs * 1000L
                val toUs = toMs * 1000L
                extractor.seekTo(fromUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                var firstUs = -1L
                var lastUs = -1L
                while (true) {
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    val sampleUs = extractor.sampleTime
                    if (sampleUs >= toUs) break
                    val sampleFlags = extractor.sampleFlags
                    if (sampleUs >= fromUs) {
                        if (sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED != 0) {
                            return false
                        }
                        if (firstUs < 0) firstUs = sampleUs
                        val outFlags =
                            if (sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                                MediaCodec.BUFFER_FLAG_KEY_FRAME
                            } else {
                                0
                            }
                        info.set(0, size, outputUs + (sampleUs - firstUs), outFlags)
                        out.writeSampleData(outTrack, buffer, info)
                        lastUs = sampleUs
                        wrote = true
                    }
                    if (!extractor.advance()) break
                }
                if (firstUs >= 0 && lastUs >= firstUs) {
                    outputUs += (lastUs - firstUs) + frameUs
                }
            }
            return wrote
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            extractor.release()
        }
    }

    private fun safeName(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .trim()
            .take(100)
            .ifBlank { "Обрезка" }

    private suspend fun exportInternal(
        context: Context,
        safeTitle: String,
        trimOptimization: Boolean = false,
        startExport: (Transformer, String) -> Unit,
    ): String {
        val temp = File(context.cacheDir, "trim-${System.nanoTime()}.mp4")
        val done = AtomicBoolean(false)

        // Transformer должен работать на потоке с Looper: вызываем его на main.
        return withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine<String> { cont ->
                val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val builder = Transformer.Builder(context)
                    .setLooper(Looper.getMainLooper())
                    .setRemoveVideo(true)
                if (trimOptimization) {
                    builder.experimentalSetTrimOptimizationEnabled(true)
                }
                val transformer = builder
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (!done.compareAndSet(false, true)) return
                            io.launch {
                                val result = runCatching {
                                    copyToMusic(context, temp, "$safeTitle.m4a")
                                }
                                temp.delete()
                                withContext(Dispatchers.Main.immediate) {
                                    if (cont.isActive) {
                                        result.onSuccess { cont.resume(it) }
                                            .onFailure { cont.resumeWithException(it) }
                                    }
                                }
                            }
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exception: ExportException,
                        ) {
                            if (!done.compareAndSet(false, true)) return
                            io.cancel()
                            temp.delete()
                            if (cont.isActive) cont.resumeWithException(exception)
                        }
                    })
                    .build()
                cont.invokeOnCancellation {
                    io.cancel()
                    runCatching { transformer.cancel() }
                    temp.delete()
                }
                runCatching { startExport(transformer, temp.absolutePath) }
                    .onFailure {
                        if (done.compareAndSet(false, true)) {
                            io.cancel()
                            temp.delete()
                            if (cont.isActive) cont.resumeWithException(it)
                        }
                    }
            }
        }
    }

    private fun copyToMusic(context: Context, source: File, fileName: String): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Волна")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Не удалось создать файл")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(source).use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("Нет доступа на запись")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri.toString()
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    fun copyOriginal(context: Context, track: Track, title: String): String {
        val source = track.localUri?.let { Uri.parse(it) } ?: throw IllegalStateException("Нет файла")
        val resolver = context.contentResolver
        val originalName = runCatching {
            resolver.query(
                source,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        val ext = originalName?.substringAfterLast('.', "")?.takeIf { it.length in 1..5 } ?: "m4a"
        val mime = resolver.getType(source) ?: "audio/mp4"
        val name = (title.ifBlank { track.title })
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .trim()
            .take(100)
            .ifBlank { "Копия" } + ".$ext"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Волна")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val target = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Не удалось создать файл")
        try {
            resolver.openInputStream(source)?.use { input ->
                resolver.openOutputStream(target)?.use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Нет доступа к файлу")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(target, values, null, null)
            return target.toString()
        } catch (e: Exception) {
            runCatching { resolver.delete(target, null, null) }
            throw e
        }
    }
}
