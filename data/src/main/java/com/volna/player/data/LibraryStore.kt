package com.volna.player.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

data class Playlist(
    val id: String,
    var name: String,
    val tracks: MutableList<Track> = mutableListOf(),
    var artworkUri: String? = null,
)

data class LibraryTransferOptions(
    val favorites: Boolean = true,
    val playlists: Boolean = true,
    val local: Boolean = false,
    val history: Boolean = true,
    val disliked: Boolean = true,
    val downloaded: Boolean = true,
)

data class LibraryImportResult(
    val favorites: Int,
    val playlists: Int,
    val local: Int,
    val history: Int,
    val disliked: Int,
    val downloaded: Int,
)

/** Последняя очередь и позиция: чтобы плеер не сбрасывался после смерти сервиса. */
data class PlaybackSnapshot(
    val tracks: List<Track>,
    val index: Int,
    val positionMs: Long,
    val anchorId: String? = null,
    val shuffle: Boolean = false,
    val repeatMode: Int = 0,
)

/** Пользовательские правки локального файла: теги, обложка и границы. */
data class LocalEdit(
    val title: String = "",
    val artist: String = "",
    val artworkUri: String? = null,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val isCopy: Boolean = false,
    /** Страница источника, если локальный файл скачан из интернета. */
    val sourceUrl: String? = null,
)

/** Локальное хранилище избранного и плейлистов (SharedPreferences + JSON). */
class LibraryStore(context: Context) {

    private val prefs = context.getSharedPreferences("volna_library", Context.MODE_PRIVATE)
    private val picks = PickCache(context)
    private val appContext = context.applicationContext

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

    fun playlists(): List<Playlist> =
        parsePlaylists(prefs.getString(KEY_PL, null))

    private fun parsePlaylists(raw: String?): List<Playlist> {
        if (raw.isNullOrBlank()) return emptyList()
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

    fun localEdits(): Map<String, LocalEdit> =
        parseLocalEdits(prefs.getString(KEY_LOCAL_EDITS, null))

    private fun parseLocalEdits(raw: String?): Map<String, LocalEdit> {
        if (raw.isNullOrBlank()) return emptyMap()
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
                    isCopy = o.optBoolean("isCopy"),
                    sourceUrl = o.optString("sourceUrl").ifBlank { null },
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
                put("isCopy", edit.isCopy)
                put("sourceUrl", edit.sourceUrl ?: "")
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

    // ---- Перенос библиотеки ----------------------------------------------

    fun exportData(options: LibraryTransferOptions): String {
        val root = JSONObject()
        root.put("app", "volna")
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())
        if (options.favorites) {
            root.put("favorites", prefs.getString(KEY_FAV, "[]") ?: "[]")
        }
        if (options.playlists) {
            root.put("playlists", prefs.getString(KEY_PL, "[]") ?: "[]")
        }
        if (options.history) {
            root.put("history", prefs.getString(KEY_HIST, "[]") ?: "[]")
        }
        if (options.disliked) {
            root.put("disliked", prefs.getStringSet("disliked", emptySet())?.joinToString(",") ?: "")
            root.put("dislikedTracks", prefs.getString(KEY_DISLIKED_TRACKS, "[]") ?: "[]")
        }
        if (options.downloaded) {
            root.put("downloaded", prefs.getString(KEY_DOWNLOADED, "{}") ?: "{}")
        }
        if (options.local) {
            root.put("localEdits", prefs.getString(KEY_LOCAL_EDITS, "{}") ?: "{}")
            root.put("hiddenLocal", prefs.getString(KEY_HIDDEN_LOCAL, "[]") ?: "[]")
            val covers = JSONObject()
            var total = 0
            for (edit in localEdits().values) {
                val name = edit.artworkUri?.let(::coverName) ?: continue
                if (covers.has(name)) continue
                val encoded = coverBase64(File(coversDir(), name)) ?: continue
                if (total + encoded.length > 8_000_000) break
                covers.put(name, encoded)
                total += encoded.length
            }
            if (covers.length() > 0) root.put("covers", covers)
        }
        return root.toString(2)
    }

    fun importData(text: String, options: LibraryTransferOptions): LibraryImportResult {
        if (text.length > MAX_IMPORT_CHARS) {
            throw IllegalArgumentException("Файл слишком большой для импорта")
        }
        val root = runCatching { JSONObject(text) }.getOrElse {
            throw IllegalArgumentException("Файл повреждён или это не резервная копия")
        }
        val app = root.optString("app").ifBlank { "volna" }
        if (!app.equals("volna", ignoreCase = true)) {
            throw IllegalArgumentException("Файл создан другим приложением")
        }
        var favoritesAdded = 0
        var playlistsAdded = 0
        var localAdded = 0
        var historyAdded = 0
        var dislikedAdded = 0
        var downloadedAdded = 0

        if (options.favorites) {
            val incoming = parseTracks(root.optString("favorites"))
            val current = favorites().toMutableList()
            for (track in incoming) {
                if (current.none { sameTrack(it, track) }) {
                    current.add(track)
                    favoritesAdded++
                }
            }
            prefs.edit().putString(KEY_FAV, tracksToJson(current).toString()).apply()
        }

        if (options.playlists) {
            val incoming = parsePlaylists(root.optString("playlists"))
            val current = playlists().toMutableList()
            for (playlist in incoming) {
                if (playlist.name.isBlank()) continue
                val existing = current.firstOrNull { it.id == playlist.id }
                    ?: current.firstOrNull { it.name.equals(playlist.name, true) }
                if (existing == null) {
                    current.add(
                        Playlist(
                            id = playlist.id.ifBlank {
                                java.util.UUID.randomUUID().toString()
                            },
                            name = playlist.name,
                            tracks = playlist.tracks.toMutableList(),
                            artworkUri = playlist.artworkUri,
                        ),
                    )
                    playlistsAdded++
                } else {
                    for (track in playlist.tracks) {
                        if (existing.tracks.none { sameTrack(it, track) }) {
                            existing.tracks.add(track)
                            playlistsAdded++
                        }
                    }
                    if (existing.artworkUri.isNullOrBlank() &&
                        !playlist.artworkUri.isNullOrBlank()
                    ) {
                        existing.artworkUri = playlist.artworkUri
                    }
                }
            }
            savePlaylists(current)
        }

        if (options.history) {
            val incoming = parseTracks(root.optString("history"))
            val current = history().toMutableList()
            for (track in incoming) {
                if (current.none { sameTrack(it, track) }) {
                    current.add(track)
                    historyAdded++
                }
            }
            val trimmed = current.take(1000)
            prefs.edit().putString(KEY_HIST, tracksToJson(trimmed).toString()).apply()
        }

        if (options.disliked) {
            val incomingDisliked = root.optString("disliked", "").orEmpty()
            val incomingDislikedSet = if (incomingDisliked.isNotBlank()) {
                incomingDisliked.split(",").filter { it.isNotBlank() }.toSet()
            } else {
                emptySet()
            }
            val incomingDislikedTracks = parseTracks(root.optString("dislikedTracks"))
            val currentSet = disliked().toMutableSet()
            val currentTracks = dislikedTracks().toMutableList()
            for (sig in incomingDislikedSet) {
                if (sig.isNotBlank() && sig !in currentSet) {
                    currentSet.add(sig)
                    dislikedAdded++
                }
            }
            for (track in incomingDislikedTracks) {
                val sig = MusicFilter.signature(track.title, track.artist)
                if (sig.isNotBlank() && sig !in currentSet) {
                    currentSet.add(sig)
                    currentTracks.add(0, track)
                    dislikedAdded++
                }
            }
            prefs.edit()
                .putStringSet("disliked", currentSet)
                .putString(KEY_DISLIKED_TRACKS, tracksToJson(currentTracks).toString())
                .apply()
        }

        if (options.downloaded) {
            val incoming = runCatching {
                JSONObject(root.optString("downloaded", "{}"))
            }.getOrDefault(JSONObject())
            val current = downloaded().toMutableMap()
            val localUris = current.values.toMutableSet()
            for (key in incoming.keys()) {
                val uri = incoming.optString(key).ifBlank { null }
                if (uri != null && uri !in localUris && key !in current.keys) {
                    current[key] = uri
                    localUris.add(uri)
                    downloadedAdded++
                }
            }
            val obj = JSONObject()
            for ((k, v) in current) obj.put(k, v)
            prefs.edit().putString(KEY_DOWNLOADED, obj.toString()).apply()
        }

        if (options.local) {
            val restoredCovers = restoreCovers(root.optJSONObject("covers"))
            val incoming = parseLocalEdits(root.optString("localEdits"))
            val current = localEdits().toMutableMap()
            // Если файл обложки уже есть на телефоне, возвращаем ссылку на него.
            for ((uri, old) in current.entries.toList()) {
                val name = old.artworkUri?.let(::coverName)
                if (name == null) {
                    val restored = old.artworkUri?.let { uriStr ->
                        val fileName = runCatching { File(Uri.parse(uriStr).path ?: "").name }.getOrNull()
                        fileName?.let { restoredCovers[it] }
                    }
                    if (restored != null) {
                        current[uri] = old.copy(artworkUri = Uri.fromFile(restored).toString())
                    }
                }
            }
            for ((uri, rawEdit) in incoming) {
                val edit = rewriteCover(rawEdit, restoredCovers)
                current[uri] = edit
                localAdded++
            }
            saveLocalEdits(current)

            val incomingHidden = parseTracks(root.optString("hiddenLocal"))
            val currentHidden = hiddenLocal().toMutableList()
            for (track in incomingHidden) {
                if (currentHidden.none { it.localUri == track.localUri }) {
                    currentHidden.add(track)
                    localAdded++
                }
            }
            prefs.edit()
                .putString(KEY_HIDDEN_LOCAL, tracksToJson(currentHidden).toString())
                .apply()
        }

        return LibraryImportResult(
            favoritesAdded, playlistsAdded, localAdded,
            historyAdded, dislikedAdded, downloadedAdded,
        )
    }

    private fun coversDir(): File = File(appContext.filesDir, "covers")

    private fun coverName(uri: String): String? {
        val path = runCatching { Uri.parse(uri).path }.getOrNull() ?: return null
        val name = File(path).name
        if (name.isBlank()) return null
        val file = File(coversDir(), name)
        return if (file.exists() && file.isFile) name else null
    }

    private fun coverBase64(file: File): String? = runCatching {
        if (!file.exists() || file.length() <= 0L) return@runCatching null
        val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return@runCatching null
        val maxSide = maxOf(bmp.width, bmp.height)
        val scaled = if (maxSide > 320) {
            val ratio = 320f / maxSide
            Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * ratio).toInt().coerceAtLeast(1),
                (bmp.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bmp
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    private fun restoreCovers(covers: JSONObject?): Map<String, File> {
        if (covers == null) return emptyMap()
        val dir = coversDir()
        val out = HashMap<String, File>()
        runCatching { dir.mkdirs() }
        for (name in covers.keys()) {
            val safe = File(name).name
            if (safe.isBlank() || !safe.matches(Regex("[A-Za-z0-9._-]+"))) continue
            val data = runCatching { Base64.decode(covers.optString(name), Base64.DEFAULT) }
                .getOrNull() ?: continue
            if (data.isEmpty() || data.size > 2_000_000) continue
            val file = File(dir, safe)
            if (runCatching { file.writeBytes(data) }.isSuccess) out[safe] = file
        }
        return out
    }

    private fun rewriteCover(edit: LocalEdit, restored: Map<String, File>): LocalEdit {
        val uri = edit.artworkUri ?: return edit
        val name = runCatching { File(Uri.parse(uri).path ?: "").name }.getOrNull() ?: return edit
        val file = restored[name] ?: return edit
        return edit.copy(artworkUri = Uri.fromFile(file).toString())
    }

    // ---- Кэш трендов -----------------------------------------------------

    fun saveTrend(kind: String, tracks: List<Track>) {
        picks.save("trend", kind, tracksToJson(tracks).toString())
    }

    fun loadTrend(kind: String): List<Track> =
        parseTracks(picks.load("trend", kind))

    /** Сколько миллисекунд назад обновлялся кэш трендов. */
    fun trendAgeMs(kind: String): Long = picks.ageMs("trend", kind)

    /** Удалить только кэш трендов (не трогая избранное/историю/плейлисты). */
    fun clearTrends() {
        picks.clear("trend")
    }

    // ---- Кэш подборок по настроению -------------------------------------

    fun saveMood(id: String, tracks: List<Track>) {
        picks.save("mood", id, tracksToJson(tracks).toString())
    }

    fun loadMood(id: String): List<Track> =
        parseTracks(picks.load("mood", id))

    fun moodAgeMs(id: String): Long = picks.ageMs("mood", id)

    fun clearMoods() {
        picks.clear("mood")
    }

    // ---- Последнее состояние плеера --------------------------------------

    fun savePlayback(
        tracks: List<Track>,
        index: Int,
        positionMs: Long,
        anchorId: String? = null,
        shuffle: Boolean = false,
        repeatMode: Int = 0,
    ) {
        if (tracks.isEmpty()) return
        val from = (index - 100).coerceAtLeast(0)
        val slice = tracks.drop(from).take(300)
        val rel = (index - from).coerceIn(0, slice.lastIndex)
        picks.save(
            "playback",
            "state",
            JSONObject().apply {
                put("tracks", tracksToJson(slice))
                put("index", rel)
                put("position", positionMs.coerceAtLeast(0L))
                put("shuffle", shuffle)
                put("repeat", repeatMode)
                if (!anchorId.isNullOrBlank()) put("anchor", anchorId)
            }.toString(),
        )
    }

    fun loadPlayback(): PlaybackSnapshot? {
        val raw = picks.load("playback", "state") ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val tracks = parseTracks(o.optJSONArray("tracks")?.toString())
            if (tracks.isEmpty()) return@runCatching null
            PlaybackSnapshot(
                tracks = tracks,
                index = o.optInt("index", 0).coerceIn(0, tracks.lastIndex),
                positionMs = o.optLong("position", 0L).coerceAtLeast(0L),
                anchorId = o.optString("anchor", "").takeIf { it.isNotBlank() },
                shuffle = o.optBoolean("shuffle", false),
                repeatMode = o.optInt("repeat", 0),
            )
        }.getOrNull()
    }

    fun clearPlayback() {
        picks.delete("playback", "state")
    }

    /** После переезда кэшей в файлы переносим старые данные и чистим prefs. */
    fun dropLegacyPicks() {
        val all = prefs.all
        for ((key, value) in all) {
            val json = value as? String ?: continue
            when {
                key == "playback_state" -> picks.save("playback", "state", json)
                key.startsWith("trend_") && !key.endsWith("_at") ->
                    picks.save("trend", key.removePrefix("trend_"), json)
                key.startsWith("mood_") && !key.endsWith("_at") ->
                    picks.save("mood", key.removePrefix("mood_"), json)
            }
        }
        val keys = all.keys.filter {
            it.startsWith("trend_") || it.startsWith("mood_") || it == "playback_state"
        }
        if (keys.isEmpty()) return
        val editor = prefs.edit()
        for (key in keys) editor.remove(key)
        editor.apply()
    }

    // ---- История прослушиваний ------------------------------------------

    fun history(): List<Track> = parseTracks(prefs.getString(KEY_HIST, null))

    fun addHistory(track: Track): List<Track> {
        val list = history().toMutableList()
        list.removeAll { sameTrack(it, track) }
        list.add(0, track)
        val trimmed = list.take(1000)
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

    fun clearSearches() {
        prefs.edit().remove(KEY_SEARCHES).apply()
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
        put("streamUrl", t.streamUrl ?: "")
        put("artworkUri", t.artworkUri ?: "")
        put("source", t.source.name)
        put("trimStartMs", t.trimStartMs)
        put("trimEndMs", t.trimEndMs)
        put("isCopy", t.isCopy)
    }

    private fun jsonToTrack(o: JSONObject): Track = Track(
        id = o.optString("id"),
        title = o.optString("title"),
        artist = o.optString("artist"),
        album = o.optString("album"),
        durationMs = o.optLong("durationMs"),
        pageUrl = o.optString("pageUrl").ifBlank { null },
        localUri = o.optString("localUri").ifBlank { null },
        streamUrl = o.optString("streamUrl").ifBlank { null },
        artworkUri = o.optString("artworkUri").ifBlank { null },
        source = runCatching { TrackSource.valueOf(o.optString("source")) }
            .getOrDefault(TrackSource.OTHER),
        trimStartMs = o.optLong("trimStartMs"),
        trimEndMs = o.optLong("trimEndMs"),
        isCopy = o.optBoolean("isCopy"),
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
        private const val MAX_IMPORT_CHARS = 12 * 1024 * 1024

        fun sameTrack(a: Track, b: Track): Boolean =
            if (a.isLocal || b.isLocal) {
                a.localUri != null && a.localUri == b.localUri
            } else {
                (a.pageUrl ?: a.id) == (b.pageUrl ?: b.id)
            }
    }
}
