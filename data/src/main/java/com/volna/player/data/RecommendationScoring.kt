package com.volna.player.data

import kotlin.math.abs
import kotlin.random.Random

internal const val MAX_SONG_SEC = 600L

/** Совпадение с запросом важнее «красивого» названия канала. */
internal fun songPriority(t: Track, query: String? = null): Int {
    var p = 0
    if (!query.isNullOrBlank()) {
        val q = MusicFilter.normalizeSearch(query)
        val parts = MusicFilter.splitArtistTitle(query)
        val title = MusicFilter.normalizeSearch(MusicFilter.cleanSongTitle(t.title))
        val artist = MusicFilter.normalizeSearch(t.artist)
        val qTitle = MusicFilter.normalizeSearch(MusicFilter.cleanSongTitle(parts.title))
        val qArtist = MusicFilter.normalizeSearch(parts.artist)

        if (qArtist.isNotBlank() && qTitle.isNotBlank() && qArtist != qTitle) {
            // Запрос вида "исполнитель - песня": обе половины важны.
            p += when {
                artist == qArtist -> 10
                namesOverlap(artist, qArtist) -> 6
                else -> MusicFilter.queryTokens(qArtist).count { artist.contains(it) } * 3
            }
            p += when {
                title == qTitle -> 12
                title.startsWith(qTitle) -> 7
                title.contains(qTitle) -> 5
                else -> MusicFilter.queryTokens(qTitle).count { title.contains(it) } * 2
            }
        } else {
            // Запрос без разделителя: это может быть и автор, и название.
            p += when {
                title == qTitle -> 12
                title.startsWith(qTitle) -> 7
                title.contains(qTitle) -> 5
                else -> 0
            }
            p += when {
                artist == qTitle -> 10
                namesOverlap(artist, qTitle) -> 6
                else -> 0
            }
            for (token in MusicFilter.queryTokens(q)) {
                if (artist.contains(token)) p += 4
                if (title.contains(token)) p += 3
            }
            // Китайский/японский часто пишут без пробелов: "周杰伦晴天".
            if (!q.contains(" ") && MusicFilter.hasCjk(q) &&
                q.contains(artist) && q.contains(title)
            ) {
                p += 8
            }
        }

        val compactQ = q.replace(" ", "")
        if (compactQ.isNotEmpty() &&
            (artist + " " + title).replace(" ", "").contains(compactQ)
        ) {
            p += 3
        }
    }

    if (t.artist.lowercase().contains("topic")) p += 1

    // Если вариант не просили, оригинал важнее кавера/ремикса/минуса.
    val wantsVariant = VARIANT_QUERY.containsMatchIn(MusicFilter.normalizeSearch(query.orEmpty()))
    if (!wantsVariant) {
        if (COVER_WORD.containsMatchIn(t.title) || COVER_WORD.containsMatchIn(t.artist)) p -= 3
        if (REMIX_WORD.containsMatchIn(t.title)) p -= 2
        if (LIVE_WORD.containsMatchIn(t.title)) p -= 2
        if (INSTRUMENTAL_WORD.containsMatchIn(t.title) ||
            INSTRUMENTAL_WORD.containsMatchIn(t.artist)
        ) {
            p -= 4
        }
    }

    val sec = t.durationMs / 1000
    if (sec in 60..600) p += 1
    return p
}

private val VARIANT_QUERY = Regex(
    "(?iu)\\b(?:cover|remix|live|instrumental|karaoke|acoustic|slowed|sped\\s*up|nightcore)\\b|" +
        "кавер|ремикс|концерт|живьем|翻唱|伴奏|现场|纯音乐",
)
private val COVER_WORD = Regex("(?iu)\\bcover\\b|кавер|翻唱")
private val REMIX_WORD = Regex("(?iu)\\bremix\\b|ремикс|混音")
private val LIVE_WORD = Regex("(?iu)\\blive\\b|现场")
private val INSTRUMENTAL_WORD = Regex("(?iu)\\binstrumental\\b|минус|минусовк|karaoke|караоке|伴奏|纯音乐")

private fun namesOverlap(a: String, b: String): Boolean =
    minOf(a.length, b.length) >= 3 && (a.contains(b) || b.contains(a))

private val VIDEO_WORDS = listOf(
    "vlog", "влог", "unboxing", "распаковка", "челлендж", "challenge", "prank",
    "обзор", "review", "reaction", "реакция", "interview", "интервью",
    "podcast", "подкаст", "episode", "эпизод", "trailer", "трейлер",
    "shorts", "тикток", "tiktok", "gameplay", "let's play", "летсплей",
    "recap", "новости", "news",
    "clone hero", "leaderboard", "leaderboards", "beat saber", "beatmap",
    "full combo", "osu!", "playthrough",
    "клип", "премьера", "premiere", "official video", "music video",
    "video", "видео", "футаж", "врек",
    // стендапы и разговорные форматы
    "стендап", "стенд-ап", "стенд ап", "stand-up", "standup", "comedy",
    "комеди", "комик", "импровизац", "монолог", "скетч", "sketch",
    "ток-шоу", "talk show", "ток шоу", "передач", "выпуск", "лекц", "вебинар",
    "озвучк", "репортаж", "эфир", "телеканал", "разговор",
    "аудиокниг", "audiobook", "радиопередач", "радиоэфир",
)

internal fun isVideoLike(text: String): Boolean {
    val t = text.lowercase()
    return VIDEO_WORDS.any { t.contains(it) }
}

/** Годится ли как песня: и название, и канал должны быть «музыкальными». */
internal fun looksLikeSong(
    t: Track,
    maxSec: Long = MAX_SONG_SEC,
    requireSongSignal: Boolean = false,
): Boolean {
    if (!MusicFilter.isSong(t.title, t.durationMs / 1000, maxSec)) return false
    if (isVideoLike(t.title) || isVideoLike(t.artist)) return false
    if (MusicFilter.isJunkText(t.artist)) return false
    if (MusicFilter.isKidText(t.artist)) return false
    if (MusicFilter.isBlockedChannel(t.artist)) return false
    // Для «сырых» рекомендаций YouTube требуем явный музыкальный признак.
    // Для поиска music_songs и чартов это не нужно: там уже только музыка.
    if (requireSongSignal && t.source == TrackSource.YOUTUBE && !isSongSignal(t)) {
        return false
    }
    return true
}

/** Для поиска: клипы и лирика не отбрасываются, если это та же песня. */
internal fun looksLikeSearchResult(t: Track, maxSec: Long = 20 * 60L): Boolean {
    if (!MusicFilter.isSongForSearch(t.title, t.durationMs / 1000, maxSec)) return false
    if (MusicFilter.isJunkText(t.artist)) return false
    if (MusicFilter.isKidText(t.artist)) return false
    if (MusicFilter.isBlockedChannel(t.artist)) return false
    return true
}

/** Совпадают ли имена исполнителей (грубо, по вхождению). */
internal fun matchArtist(a: String, b: String): Boolean {
    if (a.isBlank() || b.isBlank()) return false
    if (a.length < 3 || b.length < 3) return a == b
    return a.contains(b) || b.contains(a)
}

/** Признак «это песня», а не видео: официальный topic-канал или формат «Исполнитель - Название». */
internal fun isSongSignal(t: Track): Boolean =
    t.artist.lowercase().contains("topic") || MusicFilter.songLike(t.title)

internal fun isLikelySong(t: Track): Boolean = looksLikeSong(t)

internal data class FactorResult(val score: Double, val shared: Boolean)

/**
 * Оценка трека по факторам стиля. Совпадения слов в названии НЕ используются:
 * только исполнитель, язык, настроение/жанр, характер звука, эпоха, длина.
 * Если с профилем нет ни одного общего фактора — это «солянка», сильный минус.
 */
internal fun factorScore(
    track: Track,
    artistKeys: Set<String>,
    moods: Set<String>,
    contextMoods: Set<String>,
    sounds: Set<String>,
    years: List<Int>,
    preferRu: Boolean,
    languageFilter: Int,
    heard: Set<String>,
    scripts: Set<String> = emptySet(),
    genres: Set<String> = emptySet(),
    /** Для «Волны»: без общего стиля трек не берём, даже если совпал язык. */
    requireShared: Boolean = false,
): Double = factorScoreResult(
    track, artistKeys, moods, contextMoods, sounds, years, preferRu,
    languageFilter, heard, scripts, genres, requireShared,
).score

internal fun factorScoreResult(
    track: Track,
    artistKeys: Set<String>,
    moods: Set<String>,
    contextMoods: Set<String>,
    sounds: Set<String>,
    years: List<Int>,
    preferRu: Boolean,
    languageFilter: Int,
    heard: Set<String>,
    scripts: Set<String> = emptySet(),
    genres: Set<String> = emptySet(),
    requireShared: Boolean = false,
): FactorResult {
    var s = 0.0
    val artist = track.artist.lowercase()
    val sameArtist = artistKeys.any { matchArtist(it, artist) }
    if (sameArtist) s += 2.4
    if (artist.contains("topic")) s += 0.5

    val ru = MusicFilter.isCyrillic(track.title + " " + track.artist)
    when (languageFilter) {
        0 -> if (ru) s += 1.6 else s -= 2.0
        1 -> if (!ru) s += 1.6 else s -= 2.0
        else -> if (ru == preferRu) s += 1.2 else s -= 0.8
    }

    val text = track.title + " " + track.artist
    val candScript = MusicFilter.scriptOf(text)
    val candGenres = MusicFilter.genreHints(text)
    val genreOverlap = candGenres.intersect(genres)
    if (scripts.isNotEmpty() && candScript != "other" && candScript !in scripts) {
        s -= 2.0
    }
    if (MusicFilter.genreConflict(genres, candGenres)) {
        s -= 4.0
    } else if (genres.isNotEmpty() && candGenres.isNotEmpty() && genreOverlap.isEmpty()) {
        s -= 1.5
    }
    val candMoods = MusicFilter.moods(text)
    val moodOverlap = candMoods.intersect(moods)
    s += moodOverlap.size.coerceAtMost(3) * 1.5
    s += candMoods.intersect(contextMoods).size.coerceAtMost(2) * 0.7

    val candSounds = MusicFilter.soundTags(text)
    val soundOverlap = candSounds.intersect(sounds)
    s += soundOverlap.size.coerceAtMost(2) * 0.9

    val y = MusicFilter.yearIn(track.title)
    if (y != null && years.isNotEmpty() && years.any { abs(it - y) <= 3 }) s += 0.8

    // связность стиля: хотя бы один общий фактор, иначе резко вниз
    val shared = sameArtist || moodOverlap.isNotEmpty() || soundOverlap.isNotEmpty() ||
        genreOverlap.isNotEmpty()
    if (requireShared && !shared) return FactorResult(-100.0, false)
    if (!shared && (moods.isNotEmpty() || sounds.isNotEmpty() || genres.isNotEmpty())) s -= 3.0

    if (OnlineRepository.signature(track) in heard) s -= 0.8
    val sec = track.durationMs / 1000
    if (sec in 100..420) s += 0.4
    if (sec > 480) s -= 1.0
    s += Random.nextDouble() * 0.35
    return FactorResult(s, shared)
}
