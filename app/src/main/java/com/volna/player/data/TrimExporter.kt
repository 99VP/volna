package com.volna.player.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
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
    ): String = withContext(Dispatchers.IO) {
        val source = track.localUri ?: throw IllegalStateException("Нет локального файла")
        val safeTitle = (title.ifBlank { track.title })
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .trim()
            .take(100)
            .ifBlank { "Обрезка" }
        val temp = File(context.cacheDir, "trim-${System.currentTimeMillis()}.mp4")
        val done = AtomicBoolean(false)

        suspendCancellableCoroutine<String> { cont ->
            val transformer = Transformer.Builder(context)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (!done.compareAndSet(false, true)) return
                        val uri = runCatching {
                            copyToMusic(context, temp, "$safeTitle.m4a")
                        }.getOrElse { error ->
                            temp.delete()
                            if (cont.isActive) cont.resumeWithException(error)
                            return
                        }
                        temp.delete()
                        if (cont.isActive) cont.resume(uri)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exception: ExportException,
                    ) {
                        if (!done.compareAndSet(false, true)) return
                        temp.delete()
                        if (cont.isActive) cont.resumeWithException(exception)
                    }
                })
                .build()
            cont.invokeOnCancellation {
                runCatching { transformer.cancel() }
                temp.delete()
            }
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
            runCatching { transformer.start(item, temp.absolutePath) }
                .onFailure {
                    if (done.compareAndSet(false, true)) {
                        temp.delete()
                        if (cont.isActive) cont.resumeWithException(it)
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
