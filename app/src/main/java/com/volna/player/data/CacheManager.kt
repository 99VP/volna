package com.volna.player.data

import android.content.Context
import android.os.Environment
import java.io.File

/** Что занимает место и что можно безопасно удалить. */
object CacheManager {

    data class Usage(val label: String, val bytes: Long)

    private fun size(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { size(it) } ?: 0L
    }

    fun usages(context: Context): List<Usage> {
        val cache = context.cacheDir
        val external = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            "volna-update",
        )
        return listOf(
            Usage("Музыка", size(File(cache, "volna_media"))),
            Usage("Обложки", size(File(cache, "image_cache")) + size(File(cache, "image_http"))),
            Usage("Поиск", size(File(cache, "http_cache"))),
            Usage("Обновления", size(external)),
        )
    }

    fun total(context: Context): Long = usages(context).sumOf { it.bytes }

    /**
     * Удаляет только безопасное: HTTP-кэш поиска и скачанные обновления.
     * Кэш музыки и обложек чистится своими LRU-лимитами.
     */
    fun clearRuntime(context: Context): Long {
        var freed = 0L
        fun remove(file: File) {
            freed += size(file)
            runCatching { file.deleteRecursively() }
        }
        val httpCache = File(context.cacheDir, "http_cache")
        freed += size(httpCache)
        if (!VolnaDownloader.clearHttpCache()) {
            runCatching { httpCache.deleteRecursively() }
        }
        remove(
            File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                "volna-update",
            ),
        )
        return freed
    }

    fun format(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> "%.1f МБ".format(bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "%.0f КБ".format(bytes / 1024.0)
        else -> "$bytes Б"
    }
}
