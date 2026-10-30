package com.volna.player.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Playlist(
    val id: String,
    var name: String,
    val tracks: MutableList<Track> = mutableListOf(),
    var artworkUri: String? = null,
)

/** Пользовательские правки локального файла: теги, обложка и границы. */
data class LocalEdit(
    val title: String = "",
    val artist: String = "",
    val artworkUri: String? = null,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
)

/** Локальное хранилище избранного и плейлистов (SharedPreferences + JSON). */
class LibraryStore(context: Context) {

    private val prefs = context.getSharedPreferences("volna_library", Context.MODE_PRIVATE)

    // ---- Избранное -------------------------------------------------------

    fun favorites(): List<Track> = parseTracks(prefs.getString(KEY_FAV, null))

    fun isFavorite(track: Track): Boolean = favorites().any { sameTrack(it, track) }

    fun toggleFavorite(track: Track): List<Track> {
        val list = favorites().toMutableList()
        val index = list.indexOfFirst { sameTrack(it, track) }
        // новые - наверх
        if (index >= 0) list.removeAt(index) else list.add(0, track)
        prefs.edit().putString(KEY_FAV, tracksToJson(list).toString()).apply()
        return list
    }

    // ---- Плейлисты -------------------------------------------------------

    fun playlists(): List<Playlist> {
        val raw = prefs.getString(KEY_PL, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                Playlist(
                    id = obj.optString("id"),
                    name = obj.optString("name"),
                    tracks = parseTracks(obj.optJSONArray("tracks")?.toString()).toMutableList(),
                    artworkUri = obj.optString("artworkUri").ifBlank { null },
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun savePlaylists(list: List<Playlist>) {
        val array = JSONArray()
        for (p in list) {
            array.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("tracks", tracksToJson(p.tracks))
                put("artworkUri", p.artworkUri ?: "")
            })
        }
        prefs.edit().putString(KEY_PL, array.toString()).apply()
    }

    fun createPlaylist(name: String): List<Playlist> {
        val list = playlists().toMutableList()
        list.add(
            Playlist(
                id = "pl_" + System.currentTimeMillis(),
                name = name.trim().ifBlank { "Плейлист" },
            ),
        )
        savePlaylists(list)
        return list
    }

    fun deletePlaylist(id: String): List<Playlist> {
        val list = playlists().toMutableList()
        list.removeAll { it.id == id }
        savePlaylists(list)
        return list
    }

    fun addToPlaylist(id: String, track: Track): List<Playlist> {
        val list = playlists().toMutableList()
        val playlist = list.firstOrNull { it.id == id } ?: return list
        if (playlist.tracks.none { sameTrack(it, track) }) playlist.tracks.add(track)
        savePlaylists(list)
        return list
    }

    fun removeFromPlaylist(id: String, track: Track): List<Playlist> {
        val list = playlists().toMutableList()
        list.firstOrNull { it.id == id }?.tracks?.removeAll { sameTrack(it, track) }
        savePlaylists(list)
        return list
    }

    fun toggleInPlaylist(id: String, track: Track): List<Playlist> {
        val list = playlists().toMutableList()
        val playlist = list.firstOrNull { it.id == id } ?: return list
        val index = playlist.tracks.indexOfFirst { sameTrack(it, track) }
        if (index >= 0) playlist.tracks.removeAt(index) else playlist.tracks.add(track)
        savePlaylists(list)
        return list
    }

    fun renamePlaylist(id: String, name: String): List<Playlist> {
        val list = playlists().toMutableList()
        list.firstOrNull { it.id == id }?.name = name.trim().ifBlank { "Плейлист" }
        savePlaylists(list)
        return list
    }

    fun setPlaylistArtwork(id: String, uri: String?): List<Playlist> {
        val list = playlists().toMutableList()
        list.firstOrNull { it.id == id }?.artworkUri = uri
        savePlaylists(list)
        return list
    }

    // ---- Скрытые локальные треки -----------------------------------------

    fun hiddenLocal(): List<Track> = parseTracks(prefs.getString(KEY_HIDDEN_LOCAL, null))

    fun hideLocal(track: Track): List<Track> {
        val list = hiddenLocal().toMutableList()
        if (list.none { sameTrack(it, track) }) list.add(0, track)
        prefs.edit().putString(KEY_HIDDEN_LOCAL, tracksToJson(list).toString()).apply()
        return list
    }

    fun restoreLocal(track: Track): List<Track> {
        val list = hiddenLocal().toMutableList()
        list.removeAll { sameTrack(it, track) }
        prefs.edit().putString(KEY_HIDDEN_LOCAL, tracksToJson(list).toString()).apply()
        return list
    }

    fun removeHiddenByUri(uri: String): List<Track> {
        val list = hiddenLocal().filterNot { it.localUri == uri }
        prefs.edit().putString(KEY_HIDDEN_LOCAL, tracksToJson(list).toString()).apply()
        return list
    }

    // ---- Правки локальных треков -----------------------------------------

    fun localEdits(): Map<String, LocalEdit> {
        val raw = prefs.getString(KEY_LOCAL_EDITS, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val out = HashMap<String, LocalEdit>()
            for (key in obj.keys()) {
                val o = obj.optJSONObject(key) ?: continue
                out[key] = LocalEdit(
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    artworkUri = o.optString("artworkUri").ifBlank { null },
                    trimStartMs = o.optLong("trimStartMs"),
                    trimEndMs = o.optLong("trimEndMs"),
                )
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveLocalEdit(uri: String, edit: LocalEdit) {
        val map = localEdits().toMutableMap()
        map[uri] = edit
        saveLocalEdits(map)
    }

    fun removeLocalEdit(uri: String) {
        val map = localEdits().toMutableMap()
        map.remove(uri)
        saveLocalEdits(map)
    }

    private fun saveLocalEdits(map: Map<String, LocalEdit>) {
        val obj = JSONObject()
        for ((key, edit) in map) {
            obj.put(key, JSONObject().apply {
                put("title", edit.title)
                put("artist", edit.artist)
                put("artworkUri", edit.artworkUri ?: "")
                put("trimStartMs", edit.trimStartMs)
                put("trimEndMs", edit.trimEndMs)
            })
        }
        prefs.edit().putString(KEY_LOCAL_EDITS, obj.toString()).apply()
    }

    // ---- Скачанные треки --------------------------------------------------

    fun downloaded(): Map<String, String> {
        val raw = prefs.getString(KEY_DOWNLOADED, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val out = HashMap<String, String>()
            for (key in obj.keys()) out[key] = obj.optString(key)
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun markDownloaded(track: Track, localUri: String): Map<String, String> {
        val map = downloaded().toMutableMap()
        map[downloadKey(track)] = localUri
        val obj = JSONObject()
        for ((key, value) in map) obj.put(key, value)
        prefs.edit().putString(KEY_DOWNLOADED, obj.toString()).apply()
        return map
    }

    fun isDownloaded(track: Track): Boolean = downloaded().containsKey(downloadKey(track))

    fun removeDownloadedByUri(uri: String): Map<String, String> {
        val map = downloaded().filterValues { it != uri }
        val obj = JSONObject()
        for ((key, value) in map) obj.put(key, value)
        prefs.edit().putString(KEY_DOWNLOADED, obj.toString()).apply()
        return map
    }

    private fun downloadKey(track: Track): String =
        track.pageUrl ?: track.streamUrl ?: track.id

    /** Убирает трек из избранного, истории и всех плейлистов. */
    fun removeTrackFromLibrary(track: Track) {
        val fav = favorites().filterNot { sameTrack(it, track) }
        val hist = history().filterNot { sameTrack(it, track) }
        val lists = playlists()
        for (playlist in lists) {
            playlist.tracks.removeAll { sameTrack(it, track) }
        }
        prefs.edit()
            .putString(KEY_FAV, tracksToJson(fav).toString())
            .putString(KEY_HIST, tracksToJson(hist).toString())
            .apply()
        savePlaylists(lists)
    }

    /** Полная очистка избранного и плейлистов. */
    fun clear() {
        prefs.edit()
            .remove(KEY_FAV)
            .remove(KEY_PL)
            .remove(KEY_HIST)
            .remove(KEY_HIDDEN_LOCAL)
            .remove(KEY_LOCAL_EDITS)
            .remove(KEY_DOWNLOADED)
            .apply()
    }

    // ---- Кэш трендов -----------------------------------------------------

    fun saveTrend(kind: String, tracks: List<Track>) {
        prefs.edit()
            .putString("trend_$kind", tracksToJson(tracks).toString())
            .putLong("trend_${kind}_at", System.currentTimeMillis())
            .apply()
    }

    fun loadTrend(kind: String): List<Track> =
        parseTracks(prefs.getString("trend_$kind", null))

    /** Сколько миллисекунд назад обновлялся кэш трендов. */
    fun trendAgeMs(kind: String): Long {
        val at = prefs.getLong("trend_${kind}_at", 0L)
        return if (at <= 0L) Long.MAX_VALUE else System.currentTimeMillis() - at
    }

    /** Удалить только кэш трендов (не трогая избранное/историю/плейлисты). */
    fun clearTrends() {
        val keys = prefs.all.keys.filter { it.startsWith("trend_") }
        val editor = prefs.edit()
        for (k in keys) editor.remove(k)
        editor.apply()
    }

    // ---- История прослушиваний ------------------------------------------

    fun history(): List<Track> = parseTracks(prefs.getString(KEY_HIST, null))

    fun addHistory(track: Track): List<Track> {
        val list = history().toMutableList()
        list.removeAll { sameTrack(it, track) }
        list.add(0, track)
        val trimmed = list.take(200)
        prefs.edit().putString(KEY_HIST, tracksToJson(trimmed).toString()).apply()
        return trimmed
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HIST).apply()
    }

    // ---- Недавние поисковые запросы -------------------------------------

    fun recentSearches(): List<String> {
        val raw = prefs.getString(KEY_SEARCHES, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                array.optString(i).takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addSearch(query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        val list = recentSearches().toMutableList()
        list.removeAll { it.equals(q, ignoreCase = true) }
        list.add(0, q)
        prefs.edit()
            .putString(KEY_SEARCHES, JSONArray(list.take(30)).toString())
            .apply()
    }

    // ---- Очередь видео для «Просмотра» --------------------------------

    fun videoQueue(): List<Track> = parseTracks(prefs.getString(KEY_VIDEO_QUEUE, null))

    fun saveVideoQueue(tracks: List<Track>) {
        prefs.edit().putString(KEY_VIDEO_QUEUE, tracksToJson(tracks).toString()).apply()
    }

    // ---- Вкус: дизлайки и статистика прослушивания ----------------------

    fun disliked(): Set<String> = prefs.getStringSet("disliked", emptySet()) ?: emptySet()

    fun dislikedTracks(): List<Track> =
        parseTracks(prefs.getString(KEY_DISLIKED_TRACKS, null))

    fun toggleDislike(track: Track): Set<String> {
        val sig = MusicFilter.signature(track.title, track.artist)
        val set = disliked().toMutableSet()
        val list = dislikedTracks().toMutableList()
        if (!set.add(sig)) {
            set.remove(sig)
            list.removeAll { MusicFilter.signature(it.title, it.artist) == sig }
        } else {
            list.removeAll { MusicFilter.signature(it.title, it.artist) == sig }
            list.add(0, track)
        }
        prefs.edit()
            .putStringSet("disliked", set)
            .putString(KEY_DISLIKED_TRACKS, tracksToJson(list).toString())
            .apply()
        return set
    }

    /** Добирает старые дизлайки из истории/избранного, когда метаданных ещё не было. */
    fun syncDislikedTracks(candidates: List<Track>): List<Track> {
        val set = disliked()
        if (set.isEmpty()) return emptyList()
        val list = dislikedTracks().toMutableList()
        val known = list.map { MusicFilter.signature(it.title, it.artist) }.toMutableSet()
        val missing = set - known
        if (missing.isEmpty()) return list
        for (track in candidates) {
            val sig = MusicFilter.signature(track.title, track.artist)
            if (sig in missing && known.add(sig)) list.add(track)
            if (missing.all { it in known }) break
        }
        prefs.edit()
            .putString(KEY_DISLIKED_TRACKS, tracksToJson(list).toString())
            .apply()
        return list
    }

    /**
     * stats: подпись -> [прослушивания, дослушал, скипнул, лайки, в плейлист].
     * Старые записи (3 поля) читаются как 0 в новых ячейках.
     */
    fun stats(): Map<String, IntArray> {
        val raw = prefs.getString("stats", null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val out = HashMap<String, IntArray>()
            for (key in obj.keys()) {
                val a = obj.getJSONArray(key)
                out[key] = intArrayOf(
                    a.optInt(0), a.optInt(1), a.optInt(2), a.optInt(3), a.optInt(4),
                )
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** field: 0 - play, 1 - complete, 2 - skip, 3 - like, 4 - added to playlist. */
    fun bump(sig: String, field: Int) {
        if (sig.isBlank() || field !in 0..4) return
        val map = stats().toMutableMap()
        val arr = map[sig] ?: IntArray(5)
        arr[field] = arr[field] + 1
        map[sig] = arr
        val obj = JSONObject()
        for ((k, v) in map) {
            obj.put(k, JSONArray().put(v[0]).put(v[1]).put(v[2]).put(v[3]).put(v[4]))
        }
        prefs.edit().putString("stats", obj.toString()).apply()
    }

    // ---- Локальные переходы: что обычно играет после чего ---------------

    fun recordTransition(from: String, to: String) {
        if (from.isBlank() || to.isBlank() || from == to) return
        val root = runCatching {
            JSONObject(prefs.getString(KEY_TRANS, "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        val targets = root.optJSONObject(from) ?: JSONObject()
        targets.put(to, targets.optInt(to, 0) + 1)
        while (targets.length() > 20) {
            val keys = targets.keys()
            if (!keys.hasNext()) break
            targets.remove(keys.next())
        }
        root.put(from, targets)
        if (root.length() > 500) {
            val keys = root.keys()
            while (root.length() > 400 && keys.hasNext()) root.remove(keys.next())
        }
        prefs.edit().putString(KEY_TRANS, root.toString()).apply()
    }

    fun nextAfter(id: String, limit: Int = 8): Map<String, Int> {
        val root = runCatching {
            JSONObject(prefs.getString(KEY_TRANS, "{}") ?: "{}")
        }.getOrNull() ?: return emptyMap()
        val targets = root.optJSONObject(id) ?: return emptyMap()
        val out = HashMap<String, Int>()
        for (key in targets.keys()) out[key] = targets.optInt(key)
        return out.entries
            .sortedByDescending { it.value }
            .take(limit)
            .associate { it.key to it.value }
    }

    // ---- JSON ------------------------------------------------------------

    private fun parseTracks(raw: String?): List<Track> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.let(::jsonToTrack)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun tracksToJson(list: List<Track>): JSONArray {
        val array = JSONArray()
        for (t in list) array.put(trackToJson(t))
        return array
    }

    private fun trackToJson(t: Track): JSONObject = JSONObject().apply {
        put("id", t.id)
        put("title", t.title)
        put("artist", t.artist)
        put("album", t.album)
        put("durationMs", t.durationMs)
        put("pageUrl", t.pageUrl ?: "")
        put("localUri", t.localUri ?: "")
        put("artworkUri", t.artworkUri ?: "")
        put("source", t.source.name)
        put("trimStartMs", t.trimStartMs)
        put("trimEndMs", t.trimEndMs)
    }

    private fun jsonToTrack(o: JSONObject): Track = Track(
        id = o.optString("id"),
        title = o.optString("title"),
        artist = o.optString("artist"),
        album = o.optString("album"),
        durationMs = o.optLong("durationMs"),
        pageUrl = o.optString("pageUrl").ifBlank { null },
        localUri = o.optString("localUri").ifBlank { null },
        artworkUri = o.optString("artworkUri").ifBlank { null },
        source = runCatching { TrackSource.valueOf(o.optString("source")) }
            .getOrDefault(TrackSource.OTHER),
        trimStartMs = o.optLong("trimStartMs"),
        trimEndMs = o.optLong("trimEndMs"),
    )

    companion object {
        private const val KEY_FAV = "favorites"
        private const val KEY_PL = "playlists"
        private const val KEY_HIST = "history"
        private const val KEY_SEARCHES = "recent_searches"
        private const val KEY_VIDEO_QUEUE = "video_queue"
        private const val KEY_TRANS = "local_transitions"
        private const val KEY_HIDDEN_LOCAL = "hidden_local"
        private const val KEY_LOCAL_EDITS = "local_edits"
        private const val KEY_DOWNLOADED = "downloaded"
        private const val KEY_DISLIKED_TRACKS = "disliked_tracks"

        fun sameTrack(a: Track, b: Track): Boolean =
            if (a.isLocal || b.isLocal) {
                a.localUri != null && a.localUri == b.localUri
            } else {
                (a.pageUrl ?: a.id) == (b.pageUrl ?: b.id)
            }
    }
}
