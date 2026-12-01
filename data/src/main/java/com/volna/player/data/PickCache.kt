package com.volna.player.data

import android.content.Context
import java.io.File

/**
 * Кэш подборок и состояния плеера отдельными файлами.
 * Не раздувает общий volna_library и не заставляет переписывать
 * избранное с плейлистами при каждом сохранении.
 */
internal class PickCache(context: Context) {

    private val dir = File(context.filesDir, "pick_cache")

    private fun file(kind: String, id: String): File =
        File(dir, "${kind}_${id.replace('/', '_')}.json")

    @Synchronized
    fun save(kind: String, id: String, json: String) {
        if (!dir.isDirectory) dir.mkdirs()
        val target = file(kind, id)
        val temp = File(dir, "${target.name}.tmp")
        temp.writeText(json)
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            target.writeText(json)
            temp.delete()
        }
    }

    fun load(kind: String, id: String): String? =
        runCatching { file(kind, id).takeIf { it.isFile }?.readText() }.getOrNull()

    fun ageMs(kind: String, id: String): Long {
        val at = runCatching { file(kind, id).lastModified() }.getOrDefault(0L)
        return if (at <= 0L) Long.MAX_VALUE else System.currentTimeMillis() - at
    }

    fun delete(kind: String, id: String) {
        runCatching { file(kind, id).delete() }
    }

    @Synchronized
    fun clear(kind: String? = null) {
        if (kind == null) {
            runCatching { dir.deleteRecursively() }
            return
        }
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return
        files.filter { it.name.startsWith("${kind}_") }.forEach {
            runCatching { it.delete() }
        }
    }
}
