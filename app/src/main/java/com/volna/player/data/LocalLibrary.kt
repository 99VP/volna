package com.volna.player.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Локальная музыка телефона через MediaStore. */
object LocalLibrary {

    private val albumArtBase: Uri = Uri.parse("content://media/external/audio/albumart")

    suspend fun load(context: Context): List<Track> = withContext(Dispatchers.IO) {
        val out = ArrayList<Track>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.ALBUM_ARTIST,
            MediaStore.Audio.Media.IS_MUSIC,
            MediaStore.Audio.Media.IS_RINGTONE,
            MediaStore.Audio.Media.IS_ALARM,
            MediaStore.Audio.Media.IS_NOTIFICATION,
            MediaStore.Audio.Media.IS_PODCAST,
        )
        // новые (недавно добавленные) - сверху
        val sort = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        val seen = HashSet<String>()

        fun scan(volume: String?) {
            val collection = if (volume == null) {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Audio.Media.getContentUri(volume)
            }
            runCatching {
                context.contentResolver.query(
                    collection, projection, null, null, sort,
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                    val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val displayCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                    val pathCol = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                    val albumArtistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
                    val musicCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC)
                    val ringtoneCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_RINGTONE)
                    val alarmCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_ALARM)
                    val notificationCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_NOTIFICATION)
                    val podcastCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_PODCAST)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val duration = cursor.getLong(durationCol)
                        val isMusic = musicCol < 0 || cursor.getInt(musicCol) != 0
                        val isJunk = (ringtoneCol >= 0 && cursor.getInt(ringtoneCol) != 0) ||
                            (alarmCol >= 0 && cursor.getInt(alarmCol) != 0) ||
                            (notificationCol >= 0 && cursor.getInt(notificationCol) != 0) ||
                            (podcastCol >= 0 && cursor.getInt(podcastCol) != 0)
                        // IS_MUSIC иногда не выставлен у нормальных файлов. Берём
                        // всё длиннее 30 секунд, но не звонки/будильники/подкасты.
                        if (isJunk || (!isMusic && duration in 1L..29_999L)) continue

                        val rawArtist = cursor.getString(artistCol).orEmpty()
                        val albumArtist = if (albumArtistCol >= 0) {
                            cursor.getString(albumArtistCol).orEmpty()
                        } else {
                            ""
                        }
                        val displayName = if (displayCol >= 0) {
                            cursor.getString(displayCol).orEmpty()
                        } else {
                            ""
                        }
                        val relativePath = if (pathCol >= 0) {
                            cursor.getString(pathCol).orEmpty()
                        } else {
                            ""
                        }
                        val mediaTitle = cursor.getString(titleCol).orEmpty()
                        val album = cursor.getString(albumCol).orEmpty()
                        val parsed = parseFileMeta(displayName, relativePath)
                        var artist = rawArtist
                            .takeUnless { it.equals("<unknown>", true) || it.isBlank() }
                            ?: albumArtist.takeUnless { it.equals("<unknown>", true) || it.isBlank() }
                            ?: parsed.first
                        var title = mediaTitle
                            .takeUnless {
                                it.isBlank() ||
                                    it.equals("<unknown>", true) ||
                                    it.equals(displayName.substringBeforeLast('.'), true)
                            }
                            ?: parsed.second
                        if (title.isBlank()) title = "Без названия"
                        if (artist.isBlank()) artist = parsed.first
                        val albumId = cursor.getLong(albumIdCol)
                        val contentUri = ContentUris.withAppendedId(collection, id)
                        val artBase = if (volume == null) {
                            albumArtBase
                        } else {
                            Uri.parse("content://media/$volume/audio/albumart")
                        }
                        val artUri = ContentUris.withAppendedId(artBase, albumId).toString()
                        val key = contentUri.toString()
                        if (!seen.add(key)) continue
                        out.add(
                            Track(
                                id = if (volume == null) "local:$id" else "local:$volume:$id",
                                title = title,
                                artist = artist,
                                album = album.ifBlank { relativePath.trimEnd('/').substringAfterLast('/', "") },
                                durationMs = duration,
                                localUri = key,
                                artworkUri = artUri,
                                source = TrackSource.LOCAL,
                            ),
                        )
                    }
                }
            }
        }

        scan(null)
        runCatching { MediaStore.getExternalVolumeNames(context) }.getOrDefault(emptySet())
            .filter { it != MediaStore.VOLUME_EXTERNAL_PRIMARY }
            .forEach { scan(it) }
        out
    }

    /** Применяет пользовательские теги, обложку и границы обрезки. */
    fun applyEdit(track: Track, edit: LocalEdit): Track = track.copy(
        title = edit.title.ifBlank { track.title },
        artist = edit.artist.ifBlank { track.artist },
        artworkUri = edit.artworkUri ?: track.artworkUri,
        trimStartMs = edit.trimStartMs.coerceAtLeast(0L),
        trimEndMs = edit.trimEndMs.coerceAtLeast(0L),
        isCopy = edit.isCopy,
        pageUrl = track.pageUrl ?: edit.sourceUrl,
    )

    /**
     * Если теги пустые/битые, достаём исполнителя и название из имени файла
     * и папки: "01. Artist - Title.mp3", "Artist – Title.flac", "Music/Artist/...".
     */
    private fun parseFileMeta(displayName: String, relativePath: String): Pair<String, String> {
        var name = displayName.substringBeforeLast('.').trim()
        if (name.isBlank()) return "" to ""
        name = name.replace(Regex("^\\d{1,3}[\\s._-]+"), "").trim()
        val separators = listOf(" - ", " – ", " — ", " _ ", "_")
        for (separator in separators) {
            if (!name.contains(separator)) continue
            val left = name.substringBefore(separator).trim()
            val right = name.substringAfter(separator).trim()
            if (left.length >= 2 && right.length >= 2) {
                return left to right
            }
        }
        val folders = relativePath.split('/').map { it.trim() }.filter { it.isNotBlank() }
        val folderArtist = folders.lastOrNull { folder ->
            folder.lowercase() !in setOf(
                "music", "download", "downloads", "audio", "sounds", "музыка", "загрузки",
            ) && !folder.equals("Volna", true)
        }.orEmpty()
        return folderArtist to name
    }
}
