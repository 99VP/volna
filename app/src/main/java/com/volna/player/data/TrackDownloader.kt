package com.volna.player.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.volna.player.net.BypassState
import com.volna.player.net.ProxyRuntime
import com.volna.player.util.DoH
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Скачивание аудио трека в память телефона (папка Музыка/Волна) через MediaStore. */
object TrackDownloader {

    private const val CHUNK_SIZE = 512L * 1024L
    private const val MAX_RETRIES = 3
    private const val RETRY_DELAY_MS = 500L

    /**
     * Скачивает трек и сама перезапускает попытку при обрыве связи или
     * устаревшей ссылке на поток. Пользователю не нужно нажимать заново.
     */
    suspend fun download(
        context: Context,
        track: Track,
        onProgress: (Float) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        repeat(3) { attempt ->
            try {
                return@withContext downloadOnce(context, track, onProgress)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (attempt < 2) delay(1000L * (attempt + 1))
            }
        }
        throw lastError ?: IOException("Не удалось скачать трек")
    }

    private suspend fun downloadOnce(
        context: Context,
        track: Track,
        onProgress: (Float) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        val page = track.pageUrl ?: throw IllegalStateException("Это локальный трек")
        val resolved = OnlineRepository.resolveForDownload(page, track.title, track.artist)
        val directUrl = resolved.url
        val mime = resolved.mimeType ?: "audio/mp4"
        val ext = when {
            mime.contains("mp4") || mime.contains("m4a") -> "m4a"
            mime.contains("webm") -> "webm"
            mime.contains("mpeg") -> "mp3"
            mime.contains("ogg") || mime.contains("opus") -> "ogg"
            else -> "m4a"
        }
        val title = track.title.ifBlank { "track" }
        val base = (if (track.artist.isNotBlank()) "${track.artist} - $title" else title)
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .trim()
            .take(120)
            .ifBlank { track.id }
        val fileName = "$base.$ext"

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Волна")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values)
            ?: throw IOException("Не удалось создать файл")

        try {
            val network = OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .dns(DoH.dns)
                .followRedirects(true)
                .build()
            val proxy = com.volna.player.net.ProxyRuntime.downloadProxy()
            val proxied = proxy?.let { network.newBuilder().proxy(it).build() }
            // Если обход уже выбран основным — начинаем с него. Иначе пробуем
            // прямое соединение: на обычном Wi-Fi оно быстрее.
            val bypassNeeded =
                com.volna.player.net.ProxyRuntime.state.value ==
                    com.volna.player.net.BypassState.READY
            val clients = if (bypassNeeded) {
                listOfNotNull(proxied, network)
            } else {
                listOfNotNull(network, proxied)
            }
            var preferred: OkHttpClient? = null

            suspend fun fetchRange(start: Long, end: Long): okhttp3.Response? {
                var lastError: Exception? = null
                repeat(2) {
                    val ordered = ArrayList<OkHttpClient>(clients.size)
                    preferred?.let { ordered += it }
                    clients.filterTo(ordered) { it !== preferred }
                    for (client in ordered) {
                        val result = runCatching {
                            client.newCall(
                                Request.Builder()
                                    .url(directUrl)
                                    .header("Range", "bytes=$start-$end")
                                    .header("Accept-Encoding", "identity")
                                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) VolnaPlayer")
                                    .build(),
                            ).execute()
                        }
                        val response = result.getOrNull()
                        if (response != null && (response.isSuccessful || response.code == 416)) {
                            preferred = client
                            return response
                        }
                        lastError = result.exceptionOrNull() as? Exception
                            ?: IOException("HTTP ${response?.code}")
                        response?.close()
                    }
                    delay(RETRY_DELAY_MS)
                }
                return null
            }

            fun totalFromContentRange(value: String?): Long? =
                value?.substringAfterLast('/')?.toLongOrNull()?.takeIf { it > 0 }

            resolver.openOutputStream(uri)?.use { output ->
                var offset = 0L
                var total = -1L
                var emptyChunks = 0
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val end = if (total > 0) minOf(offset + CHUNK_SIZE - 1, total - 1) else offset + CHUNK_SIZE - 1
                    if (total > 0 && offset >= total) break
                    var rangeDone = false
                    for (it in 0 until MAX_RETRIES) {
                        val response = fetchRange(offset, end)
                        if (response == null) {
                            if (it < MAX_RETRIES - 1) {
                                delay(RETRY_DELAY_MS * (it + 1))
                            }
                            continue
                        }
                        response.use { resp ->
                            if (resp.code == 416) {
                                total = offset
                                rangeDone = true
                            } else {
                                val body = resp.body ?: throw IOException("Пустой ответ")
                                if (resp.code == 200 && offset > 0) {
                                    throw IOException("Сервер не поддерживает докачку")
                                }
                                if (total <= 0) {
                                    total = totalFromContentRange(resp.header("Content-Range"))
                                        ?: if (resp.code == 200) {
                                            body.contentLength().takeIf { it > 0 } ?: -1L
                                        } else {
                                            -1L
                                        }
                                }
                                body.byteStream().use { input ->
                                    val buffer = ByteArray(64 * 1024)
                                    var chunkBytes = 0L
                                    var n = input.read(buffer)
                                    while (n >= 0) {
                                        currentCoroutineContext().ensureActive()
                                        output.write(buffer, 0, n)
                                        offset += n
                                        chunkBytes += n
                                        n = input.read(buffer)
                                    }
                                    if (chunkBytes == 0L) emptyChunks++ else emptyChunks = 0
                                }
                                if (resp.code == 200) {
                                    // Сервер проигнорировал Range и отдал весь файл.
                                    total = offset
                                }
                                rangeDone = true
                            }
                        }
                        if (rangeDone) break
                        if (it < MAX_RETRIES - 1) {
                            delay(RETRY_DELAY_MS * (it + 1))
                        }
                    }
                    if (!rangeDone) {
                        throw IOException("Не удалось скачать диапазон")
                    }
                    if (total > 0) {
                        onProgress((offset.toFloat() / total).coerceIn(0f, 1f))
                    }
                    if (total > 0 && offset >= total) break
                }
            } ?: throw IOException("Нет доступа на запись")
            onProgress(1f)
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri.toString()
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    /** Сохраняет обложку рядом с приложением, чтобы локальная копия выглядела так же. */
    suspend fun downloadArtwork(
        context: Context,
        url: String?,
        key: String,
    ): String? = withContext(Dispatchers.IO) {
        if (url.isNullOrBlank() || !url.startsWith("http")) return@withContext null
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(24)
        val dir = File(context.filesDir, "covers").apply { mkdirs() }
        val file = File(dir, "$hash.jpg")
        if (file.exists() && file.length() > 0) return@withContext Uri.fromFile(file).toString()

        val network = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .dns(DoH.dns)
            .followRedirects(true)
            .build()
        val proxy = ProxyRuntime.downloadProxy()
            ?.let { network.newBuilder().proxy(it).build() }
        val clients = if (ProxyRuntime.state.value == BypassState.READY) {
            listOfNotNull(proxy, network)
        } else {
            listOfNotNull(network, proxy)
        }
        for (client in clients) {
            val bytes = runCatching {
                client.newCall(
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) VolnaPlayer")
                        .build(),
                ).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    response.body?.bytes()
                }
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                runCatching { file.writeBytes(bytes) }
                if (file.length() > 0) return@withContext Uri.fromFile(file).toString()
            }
        }
        null
    }
}
