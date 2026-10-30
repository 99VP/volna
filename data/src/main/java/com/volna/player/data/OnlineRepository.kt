package com.volna.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.IOException
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.random.Random

/** Поиск, тренды и аудиопотоки: YouTube и SoundCloud через NewPipeExtractor. */
object OnlineRepository {

    private const val MAX_SONG_SEC = 600L
    private const val SEARCH_CACHE_TTL_MS = 10 * 60 * 1000L

    private data class SearchCacheEntry(val tracks: List<Track>, val at: Long)

    private val searchCache = ConcurrentHashMap<String, SearchCacheEntry>()

    /** Очистка поисковых кэшей из настроек. */
    fun clearCaches() {
        searchCache.clear()
    }

    private fun pruneSearchCache() {
        if (searchCache.size <= 200) return
        val remove = searchCache.entries
            .sortedBy { it.value.at }
            .take(searchCache.size - 180)
        for (entry in remove) searchCache.remove(entry.key)
    }

    /** Качества, которые показывает «Просмотр». Другие не добавляем. */
    val WATCH_QUALITIES = listOf(1080, 720, 480)

    // ---- Поиск -----------------------------------------------------------

    private val YOUTUBE_LINK = Regex(
        """(?i)(?:https?://)?(?:www\.|m\.|music\.)?(?:youtube\.com/(?:watch\?(?:[^\s]*&)?v=|shorts/|embed/|live/)|youtu\.be/)([A-Za-z0-9_-]{11})""",
    )

    /**
     * Достаёт ссылку из строки поиска. Понимает youtu.be, music.youtube.com,
     * watch?v=, shorts, embed и просто 11-символьный id.
     */
    fun linkFromInput(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val id = YOUTUBE_LINK.find(text)?.groupValues?.getOrNull(1)
        if (!id.isNullOrBlank()) return "https://www.youtube.com/watch?v=$id"
        if (text.startsWith("http://") || text.startsWith("https://")) return text
        if (text.matches(Regex("[A-Za-z0-9_-]{11}"))) {
            return "https://www.youtube.com/watch?v=$text"
        }
        return null
    }

    suspend fun search(
        service: StreamingService,
        query: String,
        limit: Int = 40,
    ): List<Track> = withContext(Dispatchers.IO) {
        val normalized = MusicFilter.normalizeSearch(query)
        if (normalized.isBlank()) return@withContext emptyList()
        val cacheKey = "${service.serviceId}:$normalized:$limit"
        searchCache[cacheKey]?.let { cached ->
            if (System.currentTimeMillis() - cached.at < SEARCH_CACHE_TTL_MS) {
                return@withContext cached.tracks
            }
            searchCache.remove(cacheKey)
        }
        val first = searchRaw(service, query, limit)
        val filtered = first.filter { looksLikeSearchResult(it) }
        // Для китайских/японских запросов музыкальный каталог часто беднее
        // обычного YouTube, поэтому второй источник нужен всегда.
        val wantBroad = service.serviceId == ServiceList.YouTube.serviceId &&
            (filtered.size < 5 || MusicFilter.hasCjk(query))
        val broad = if (wantBroad) {
            runCatching {
                searchRaw(service, query, limit, musicOnly = false)
            }.getOrDefault(emptyList())
                .filter { looksLikeSearchResult(it) }
        } else {
            emptyList()
        }
        val chosen = if (filtered.size >= 5 && broad.isEmpty()) {
            filtered
        } else {
            // "трек" помогает только кириллическим запросам; для латиницы и
            // китайского он, наоборот, уводит выдачу в сторону.
            val extra = if (MusicFilter.isCyrillic(query)) {
                searchRaw(service, "$query трек", limit)
            } else {
                emptyList()
            }
            (first + extra + broad)
                .filter { looksLikeSearchResult(it) }
                .ifEmpty { filtered }
        }
        // В поиске важен порядок релевантности, а не разнообразие исполнителей.
        // Сортируем до склейки точных повторов, чтобы сверху было самое точное,
        // а ниже оставались другие варианты (клип, аудио, live, кавер).
        val result = uniqueResults(
            chosen.sortedByDescending { songPriority(it, normalized) },
        ).take(limit)
        if (result.isNotEmpty()) {
            searchCache[cacheKey] = SearchCacheEntry(result, System.currentTimeMillis())
            pruneSearchCache()
        }
        result
    }

    /** Поиск видео для отдельного плеера «Просмотр». */
    suspend fun searchVideos(query: String, limit: Int = 24): List<Track> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            val cacheKey = "video:${query.trim().lowercase()}:$limit"
            searchCache[cacheKey]?.let { cached ->
                if (System.currentTimeMillis() - cached.at < SEARCH_CACHE_TTL_MS) {
                    return@withContext cached.tracks
                }
                searchCache.remove(cacheKey)
            }
            val service = ServiceList.YouTube
            val extractor = runCatching {
                service.getSearchExtractor(
                    query,
                    listOf(YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS),
                    "",
                )
            }.getOrElse { service.getSearchExtractor(query) }
            extractor.fetchPage()
            val info = SearchInfo.getInfo(extractor)
            val result = info.relatedItems
                .asSequence()
                .filterIsInstance<StreamInfoItem>()
                .filter { it.streamType == StreamType.VIDEO_STREAM || it.streamType == StreamType.AUDIO_STREAM }
                .take(limit)
                .map { it.toTrack(service, parseTitle = false) }
                .toList()
            if (result.isNotEmpty()) {
                searchCache[cacheKey] = SearchCacheEntry(result, System.currentTimeMillis())
                pruneSearchCache()
            }
            result
        }

    private fun searchRaw(
        service: StreamingService,
        query: String,
        limit: Int,
        musicOnly: Boolean = true,
    ): List<Track> {
        // Для YouTube ищем именно в разделе «Музыка» (music_songs): так в
        // выдачу не попадают подкасты, плейлисты и обычные видео.
        val extractor = if (service.serviceId == ServiceList.YouTube.serviceId && musicOnly) {
            runCatching {
                service.getSearchExtractor(
                    query,
                    listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
                    "",
                )
            }.getOrElse { service.getSearchExtractor(query) }
        } else {
            service.getSearchExtractor(query)
        }
        extractor.fetchPage()
        val info = SearchInfo.getInfo(extractor)
        return info.relatedItems
            .asSequence()
            .filterIsInstance<StreamInfoItem>()
            .filter {
                // Только обычные/аудио-треки, без прямых эфиров, Shorts и
                // постов, которые иногда приходят вместе с выдачей.
                (it.streamType == StreamType.VIDEO_STREAM ||
                    it.streamType == StreamType.AUDIO_STREAM) &&
                    !it.isShortFormContent
            }
            .take(limit)
            .map { it.toTrack(service) }
            .toList()
    }

    // ---- Тренды: kiosk YouTube/SoundCloud, Shazam, Apple Music, Deezer ----

    private fun currentYear(): String =
        Calendar.getInstance().get(Calendar.YEAR).toString()

    private data class MoodSpec(
        val queries: List<String>,
        val contextMoods: Set<String>,
        val matches: (Track) -> Boolean,
    )

    private fun moodSpec(mood: String): MoodSpec? {
        fun text(t: Track) = t.title + " " + t.artist
        return when (mood) {
            "calm" -> MoodSpec(
                queries = listOf(
                    "спокойная музыка",
                    "chill relaxing music",
                    "lofi study music",
                ),
                contextMoods = setOf("calm"),
                matches = { t ->
                    MusicFilter.moods(text(t)).contains("calm") ||
                        MusicFilter.soundTags(text(t)).any { it == "lofi" || it == "acoustic" } ||
                        listOf("calm", "chill", "relax", "спокой", "лофи", "акустик", "пиано", "piano")
                            .any { text(t).contains(it, true) }
                },
            )
            "energy" -> MoodSpec(
                queries = listOf(
                    "бодрая музыка",
                    "energetic songs",
                    "party music mix",
                ),
                contextMoods = setOf("party"),
                matches = { t ->
                    MusicFilter.moods(text(t)).contains("party") ||
                        MusicFilter.soundTags(text(t)).any { it == "bass" || it == "remix" } ||
                        MusicFilter.genreHints(text(t)).any { it == "electronic" } ||
                        listOf("бодр", "energy", "dance", "party", "кач", "club")
                            .any { text(t).contains(it, true) }
                },
            )
            "sad" -> MoodSpec(
                queries = listOf(
                    "грустная музыка",
                    "sad songs",
                    "sad music mix",
                ),
                contextMoods = setOf("sad"),
                matches = { t ->
                    MusicFilter.moods(text(t)).contains("sad") ||
                        listOf("груст", "sad", "плач", "слез", "одинок")
                            .any { text(t).contains(it, true) }
                },
            )
            "love" -> MoodSpec(
                queries = listOf(
                    "романтическая музыка",
                    "love songs",
                    "romantic music",
                ),
                contextMoods = setOf("love"),
                matches = { t ->
                    MusicFilter.moods(text(t)).contains("love") ||
                        listOf("love", "люб", "романт", "сердце")
                            .any { text(t).contains(it, true) }
                },
            )
            "instrumental" -> MoodSpec(
                queries = listOf(
                    "музыка без слов",
                    "instrumental music",
                    "piano instrumental",
                ),
                contextMoods = emptySet(),
                matches = { t ->
                    MusicFilter.soundTags(text(t)).contains("instrumental") ||
                        listOf("instrumental", "без слов", "минус", "piano", "пиано")
                            .any { text(t).contains(it, true) }
                },
            )
            "night" -> MoodSpec(
                queries = listOf(
                    "ночная музыка",
                    "night drive music",
                    "late night songs",
                ),
                contextMoods = setOf("calm", "nostalgia"),
                matches = { t ->
                    MusicFilter.moods(text(t)).any { it == "calm" || it == "nostalgia" } ||
                        listOf("night", "ноч", "дорога", "луна", "late night")
                            .any { text(t).contains(it, true) }
                },
            )
            else -> null
        }
    }

    /** Треки под настроение: поиск по настроению + вкус из избранного/истории/поиска. */
    suspend fun recommendMood(
        mood: String,
        taste: MyWaveTaste,
        limit: Int = 40,
    ): List<Track> = withContext(Dispatchers.IO) {
        val spec = moodSpec(mood) ?: return@withContext emptyList()
        val queries = LinkedHashSet<String>()
        queries += spec.queries
        taste.artists.take(2).forEach { artist ->
            queries += "$artist ${spec.queries.first()}"
        }
        val parts = coroutineScope {
            queries.take(6).map { query ->
                async {
                    runCatching { search(ServiceList.YouTube, query, 25) }
                        .getOrDefault(emptyList())
                }
            }.awaitAll()
        }
        val pool = LinkedHashMap<String, Track>()
        for (track in parts.flatten()) {
            if (looksLikeSong(track, maxSec = 20 * 60L)) {
                pool.putIfAbsent(track.id, track)
            }
        }
        val strict = pool.values.filter {
            signature(it) !in taste.disliked && spec.matches(it)
        }
        if (strict.isEmpty()) return@withContext emptyList()
        val scored = strict.mapNotNull { track ->
            var score = factorScore(
                track,
                taste.artists.toSet(),
                taste.moods,
                spec.contextMoods,
                taste.soundTags,
                taste.seedYears,
                taste.preferRu,
                taste.languageFilter,
                taste.heard,
                taste.scripts,
                taste.genres,
            )
            if (spec.matches(track)) score += 1.5
            if (score.isFinite()) track to score else null
        }.sortedByDescending { it.second }.map { it.first }
        spread(capPerArtist(dedupe(scored), 2)).take(limit)
    }


    /** Треки из живого чарта-«киоска» сервиса. */
    private fun kioskTracks(service: StreamingService, preferred: List<String>): List<Track> {
        val kioskList = service.kioskList
        val available = kioskList.availableKiosks
        val id = preferred.firstOrNull { available.contains(it) } ?: kioskList.defaultKioskId
        if (id.isNullOrBlank()) return emptyList()
        val extractor = kioskList.getExtractorById(id, null)
        extractor.fetchPage()
        val info = KioskInfo.getInfo(extractor)
        return info.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .map { it.toTrack(service) }
    }

    /** Чарт Shazam: region = "russia" или "world" (то, что сейчас в моде). */
    private fun shazamChart(region: String): List<Pair<String, String>> {
        val url = "https://www.shazam.com/services/charts/csv/top-200/$region"
        val body = runCatching { NewPipe.getDownloader().get(url).responseBody() }.getOrNull()
            ?: return emptyList()
        val out = ArrayList<Pair<String, String>>()
        val re = Regex("^\\d+,\"([^\"]*)\",\"([^\"]*)\"")
        for (line in body.lineSequence()) {
            val m = re.find(line.trim()) ?: continue
            val artist = m.groupValues[1].trim()
            val title = m.groupValues[2].trim()
            if (title.isNotBlank()) out.add(artist to title)
        }
        return out
    }

    /** Чарт самых популярных песен страны (Apple Music RSS). */
    private fun appleChart(country: String, limit: Int): List<Pair<String, String>> {
        val url = "https://rss.marketingtools.apple.com/api/v2/$country/music/most-played/$limit/songs.json"
        val body = runCatching { NewPipe.getDownloader().get(url).responseBody() }.getOrNull()
            ?: return emptyList()
        val results = runCatching {
            JSONObject(body).getJSONObject("feed").getJSONArray("results")
        }.getOrNull() ?: return emptyList()
        val out = ArrayList<Pair<String, String>>(results.length())
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val artist = item.optString("artistName")
            val title = item.optString("name")
            if (title.isNotBlank()) out.add(artist to title)
        }
        return out
    }

    /** Чарт Deezer (открытый REST, без ключа). */
    private fun deezerChart(limit: Int): List<Pair<String, String>> {
        val url = "https://api.deezer.com/chart/0/tracks?limit=$limit"
        val body = runCatching { NewPipe.getDownloader().get(url).responseBody() }.getOrNull()
            ?: return emptyList()
        val data = runCatching { JSONObject(body).getJSONArray("data") }.getOrNull()
            ?: return emptyList()
        val out = ArrayList<Pair<String, String>>(data.length())
        for (i in 0 until data.length()) {
            val o = data.optJSONObject(i) ?: continue
            val title = o.optString("title")
            val artist = o.optJSONObject("artist")?.optString("name").orEmpty()
            if (title.isNotBlank()) out.add(artist to title)
        }
        return out
    }

    /**
     * Тренды: "new" - русские, "hot" - зарубежные.
     * Собираем живые чарты и находим песни в YouTube/SoundCloud. Никаких
     * зашитых названий.
     */
    suspend fun trending(kind: String): List<Track> = withContext(Dispatchers.IO) {
        val wantRu = kind == "charts" || kind == "new"
        val foreignOnly = kind == "hot"
        val filterLanguage = wantRu || foreignOnly
        val out = LinkedHashMap<String, Track>()

        fun putAll(list: List<Track>) {
            for (t in list) if (looksLikeSong(t)) out.putIfAbsent(t.id, t)
        }

        // 1) живые чарты сервисов
        val kiosks = coroutineScope {
            listOf(
                async { runCatching { kioskTracks(ServiceList.YouTube, listOf("trending_music", "Trending")) }.getOrDefault(emptyList()) },
                async { runCatching { kioskTracks(ServiceList.SoundCloud, listOf("New & hot", "Charts")) }.getOrDefault(emptyList()) },
            ).awaitAll()
        }
        kiosks.forEach { putAll(it) }

        // 2) чарты «что ищут люди» -> находим песни в YouTube/SoundCloud
        val pairs = ArrayList<Pair<String, String>>()
        val region = if (wantRu) "russia" else "world"
        runCatching { shazamChart(region) }.getOrDefault(emptyList()).let { pairs += it }
        runCatching { appleChart(if (wantRu) "ru" else "us", 50) }.getOrDefault(emptyList()).let { pairs += it }
        runCatching { deezerChart(100) }.getOrDefault(emptyList()).let { pairs += it }
        val chart = pairs
            .filter { pair ->
                when {
                    !filterLanguage -> true
                    wantRu -> MusicFilter.isRussianText(pair.second)
                    else -> !MusicFilter.isRussianText(pair.second)
                }
            }
            .take(36)
        if (chart.isNotEmpty()) {
            val resolved = coroutineScope {
                chart.map { (artist, title) ->
                    async { runCatching { findSong(artist, title) }.getOrNull() }
                }.awaitAll().filterNotNull()
            }
            resolved.forEach { if (looksLikeSong(it)) out.putIfAbsent(it.id, it) }
        }

        if (out.isNotEmpty()) {
            // Один язык во вкладке: чарты региона содержат узбекские,
            // армянские и другие песни, поэтому фильтруем именно название.
            val list = out.values.toList()
            val langFiltered = list.filter {
                when {
                    !filterLanguage -> true
                    wantRu -> MusicFilter.isRussianText(it.title)
                    else -> !MusicFilter.isRussianText(it.title)
                }
            }
            if (langFiltered.isNotEmpty()) {
                return@withContext spread(
                    capPerArtist(
                        dedupe(langFiltered.sortedByDescending { songPriority(it) }),
                        2,
                    ),
                ).take(60)
            }
        }

        // 3) запасной вариант: общие запросы (год берём текущий, без зашитых песен)
        val year = currentYear()
        val queries = if (wantRu) {
            listOf("новинки музыки $year", "новые русские песни $year", "популярные песни $year")
        } else {
            listOf("new songs $year", "top hits $year", "popular music $year")
        }
        val parts = coroutineScope {
            queries.flatMap { q ->
                listOf(
                    async {
                        runCatching { searchRaw(ServiceList.YouTube, q, 12) }
                            .getOrDefault(emptyList())
                    },
                    async {
                        runCatching { searchRaw(ServiceList.SoundCloud, q, 12) }
                            .getOrDefault(emptyList())
                    },
                )
            }.awaitAll()
        }
        dedupe(parts.flatten())
            .filter { looksLikeSong(it, maxSec = 300) }
            .filter {
                when {
                    !filterLanguage -> true
                    wantRu -> MusicFilter.isRussianText(it.title)
                    else -> !MusicFilter.isRussianText(it.title)
                }
            }
            .let { spread(capPerArtist(it, 2)) }
            .take(60)
    }

    /** Находим конкретную песню (YouTube, при неудаче - SoundCloud). */
    private fun findSong(artist: String, title: String): Track? {
        val query = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" ")
        val yt = searchRaw(ServiceList.YouTube, query, 8)
            .filter { looksLikeSong(it, maxSec = 300) }
        if (yt.isNotEmpty()) {
            return yt.sortedByDescending { songScore(it, artist, title) }.first()
        }
        val sc = searchRaw(ServiceList.SoundCloud, query, 8)
            .filter { looksLikeSong(it, maxSec = 300) }
        if (sc.isNotEmpty()) {
            return sc.sortedByDescending { songScore(it, artist, title) }.first()
        }
        return null
    }

    private fun songScore(track: Track, artist: String, title: String): Double {
        var score = 0.0
        val t = track.title.lowercase()
        val haystack = (track.title + " " + track.artist).lowercase()
        for (word in MusicFilter.queryTokens(artist)) {
            if (haystack.contains(word)) score += 0.6
        }
        val titleKey = MusicFilter.titleKey(title)
        if (titleKey.isNotEmpty() && MusicFilter.titleKey(track.title).contains(titleKey)) score += 1.2
        if (track.artist.lowercase().contains("topic")) score += 1.2
        if (track.title.contains(" - ")) score += 0.4
        if (MusicFilter.videoish(track.title)) score -= 0.8
        // ближе к 3-4 минутам - вероятнее песня
        val sec = track.durationMs / 1000
        if (sec in 90..420) score += 0.3
        return score
    }

    // ---- Похожие (один стиль, разные песни) ------------------------------

    suspend fun related(track: Track): List<Track> = withContext(Dispatchers.IO) {
        val url = track.pageUrl
        if (url == null) {
            // Локальный трек: ищем его в сети и берём похожие на найденный.
            val q = listOf(track.artist, track.title).filter { it.isNotBlank() }.joinToString(" ")
            if (q.isBlank()) return@withContext emptyList()
            val yt = runCatching { searchRaw(ServiceList.YouTube, q, 12) }.getOrDefault(emptyList())
            val seed = yt.filter { isLikelySong(it) }
                .maxByOrNull { songScore(it, track.artist, track.title) }
                ?: runCatching { searchRaw(ServiceList.SoundCloud, q, 12) }.getOrDefault(emptyList())
                    .firstOrNull { looksLikeSong(it) }
                ?: return@withContext emptyList()
            return@withContext related(seed)
        }
        val service = runCatching { NewPipe.getServiceByUrl(url) }.getOrNull()
            ?: return@withContext emptyList()
        val info = runCatching { StreamInfo.getInfo(service, url) }.getOrNull()

        val artist = (info?.uploaderName ?: track.artist).orEmpty()
        val tags = info?.let {
            runCatching { it.tags }.getOrDefault(emptyList())
        }.orEmpty().map { it.lowercase() }
        val category = info?.let {
            runCatching { it.category }.getOrDefault("").orEmpty()
        }.orEmpty()
        val seedTitle = track.title.ifBlank { info?.name.orEmpty() }
        val text = seedTitle + " " + artist + " " + tags.joinToString(" ") + " " + category
        val moods = MusicFilter.moods(text)
        val sounds = MusicFilter.soundTags(text)
        val ru = MusicFilter.isCyrillic(seedTitle + " " + artist)
        val seedScript = MusicFilter.scriptOf(text)
        val seedGenres = MusicFilter.genreHints(text)
        val years = listOfNotNull(MusicFilter.yearIn(seedTitle))
        val artistKeys = HashSet<String>()
        artistKeys.add(artist.lowercase())
        for (w in Regex("[\\p{L}\\p{N}]+").findAll(artist.lowercase())) {
            if (w.value.length >= 3) artistKeys.add(w.value)
        }
        val seedSig = signature(track)

        val pool = LinkedHashMap<String, Track>()
        fun addAll(items: List<Track>, requireSignal: Boolean = false) {
            for (t in items) {
                if (t.id == track.id) continue
                if (signature(t) == seedSig) continue
                if (!looksLikeSong(t, maxSec = 20 * 60L, requireSongSignal = requireSignal)) continue
                if (MusicFilter.genreConflict(
                        seedGenres,
                        MusicFilter.genreHints(t.title + " " + t.artist),
                    )
                ) {
                    continue
                }
                pool.putIfAbsent(t.id, t)
            }
        }

        // 1) рекомендации YouTube (совместные прослушивания) - здесь могут
        //    попадаться обычные видео, поэтому нужен музыкальный признак.
        addAll(
            info?.relatedStreams
                .orEmpty()
                .filterIsInstance<StreamInfoItem>()
                .map { it.toTrack(service) },
            requireSignal = true,
        )
        // 2) треки этого исполнителя и совпадения по названию. Это тот же
        //    поиск и тот же factorScore ниже, просто расширяем источник данных
        //    для песен, открытых по ссылке.
        val queries = LinkedHashSet<String>()
        if (artist.isNotBlank()) {
            queries += artist
            if (seedTitle.isNotBlank()) queries += "$artist $seedTitle"
        }
        if (seedTitle.isNotBlank()) queries += seedTitle
        for (query in queries) {
            addAll(search(service, query, 25))
        }

        val scored = pool.values
            .mapNotNull { t ->
                val sc = factorScore(
                    t, artistKeys, moods, emptySet(), sounds, years, ru, -1, emptySet(),
                    setOf(seedScript), seedGenres,
                )
                if (sc.isFinite() && sc >= 0.0) t to sc else null
            }
            .sortedByDescending { it.second }
            .map { it.first }

        // разнообразие: по одному треку на исполнителя
        val out = ArrayList<Track>()
        val perArtist = HashMap<String, Int>()
        for (t in scored) {
            val key = MusicFilter.artistKey(t.artist).ifBlank { t.artist.lowercase() }
            if ((perArtist[key] ?: 0) < 1) {
                out.add(t)
                perArtist[key] = (perArtist[key] ?: 0) + 1
            }
            if (out.size >= 30) break
        }
        spread(out)
    }

    // ---- «Моя волна» -----------------------------------------------------

    data class MyWaveTaste(
        val seeds: List<Track>,
        val artists: List<String>,
        val disliked: Set<String>,
        val heard: Set<String>,
        val preferRu: Boolean,
        val moods: Set<String>,
        val contextMoods: Set<String>,
        /** Характер звука (slowed/lofi/acoustic/live/...). */
        val soundTags: Set<String> = emptySet(),
        /** Годы любимых песен (для фактора эпохи). */
        val seedYears: List<Int> = emptyList(),
        /** -1 любой, 0 русский, 1 зарубежный. */
        val languageFilter: Int = -1,
        /** 0 - до 3 песен артиста, 1 - до 2, 2 - строго разные. */
        val diversity: Int = 1,
        /** Письменности вкуса: не смешивать японское/индийское/русское. */
        val scripts: Set<String> = emptySet(),
        /** Жанровые маркеры вкуса: anime, indian, kpop, rock... */
        val genres: Set<String> = emptySet(),
        /** Что обычно играет после локальных треков (id -> вес). */
        val localNext: Map<String, Int> = emptyMap(),
    )

    private fun maxPerArtist(diversity: Int): Int = when (diversity) {
        0 -> 3
        2 -> 1
        else -> 2
    }

    /** Похожие по смыслу: поиск по ключевым словам из текста (MeaningExtractor). */
    suspend fun similarByMeaning(
        seed: Track,
        keywords: List<String>,
        limit: Int = 20,
    ): List<Track> = withContext(Dispatchers.IO) {
        if (keywords.isEmpty()) return@withContext emptyList()
        val queries = LinkedHashSet<String>()
        keywords.take(3).forEach { word ->
            if (word.isNotBlank()) queries += "$word ${seed.artist}".trim()
        }
        keywords.take(2).forEach { word -> queries += "$word music mix" }
        val pool = LinkedHashMap<String, Track>()
        for (query in queries) {
            runCatching { search(ServiceList.YouTube, query, limit) }
                .getOrDefault(emptyList())
                .forEach { pool.putIfAbsent(it.id, it) }
            if (pool.size >= limit * 2) break
        }
        val seedSig = signature(seed)
        val seedGenres = MusicFilter.genreHints(seed.title + " " + seed.artist)
        dedupe(pool.values.toList())
            .filter { signature(it) != seedSig }
            .filter {
                !MusicFilter.genreConflict(
                    seedGenres,
                    MusicFilter.genreHints(it.title + " " + it.artist),
                )
            }
            .take(limit)
    }

    suspend fun myWave(taste: MyWaveTaste, hits: List<Track>): List<Track> = withContext(Dispatchers.IO) {
        if (taste.seeds.isEmpty() && taste.artists.isEmpty()) {
            return@withContext runCatching { trending("charts") }.getOrDefault(emptyList())
        }

        val pool = LinkedHashMap<String, Track>()
        fun add(items: List<Track>) {
            for (t in items) {
                if (!looksLikeSong(t)) continue
                if (signature(t) in taste.disliked) continue
                pool.putIfAbsent(t.id, t)
            }
        }

        val parts = coroutineScope {
            val seedJobs = taste.seeds.take(6).map { s ->
                async { runCatching { related(s) }.getOrDefault(emptyList()) }
            }
            val artistJobs = taste.artists.take(6).map { a ->
                async { runCatching { searchRaw(ServiceList.YouTube, a, 12) }.getOrDefault(emptyList()) }
            }
            (seedJobs + artistJobs).awaitAll()
        }
        parts.forEach { add(it) }

        val artistKeys = taste.artists.map { it.lowercase() }.toHashSet()
        val scored = pool.values
            .mapNotNull { t ->
                val sc = factorScore(
                    t,
                    artistKeys,
                    taste.moods,
                    taste.contextMoods,
                    taste.soundTags,
                    taste.seedYears,
                    taste.preferRu,
                    taste.languageFilter,
                    taste.heard,
                    taste.scripts,
                    taste.genres,
                )
                if (sc.isFinite() && sc >= 0.0) t to sc else null
            }
            .sortedByDescending { it.second }
            .map { it.first }

        // ~60% нового / 40% знакомого (знакомое чуть ниже в рейтинге, не в топе)
        val fresh = scored.filter { signature(it) !in taste.heard }
        val familiar = scored.filter { signature(it) in taste.heard }
        val mixed = ArrayList<Track>()
        var fi = 0
        var hi = 0
        while (mixed.size < 80 && (fi < fresh.size || hi < familiar.size)) {
            repeat(4) { if (fi < fresh.size) mixed.add(fresh[fi++]) }
            repeat(1) { if (hi < familiar.size) mixed.add(familiar[hi++]) }
        }

        // хиты - только если попадают в стиль (иначе это и есть «солянка»)
        val coherentHits = hits.filter { h ->
            if (signature(h) in taste.disliked) return@filter false
            val sc = factorScore(
                h, artistKeys, taste.moods, taste.contextMoods, taste.soundTags,
                taste.seedYears, taste.preferRu, taste.languageFilter, taste.heard,
                taste.scripts, taste.genres,
            )
            sc.isFinite() && sc >= 0.6
        }.take(10)

        val withHits = ArrayList<Track>()
        var wi = 0
        var hh = 0
        while (wi < mixed.size || hh < coherentHits.size) {
            repeat(4) { if (wi < mixed.size) withHits.add(mixed[wi++]) }
            if (hh < coherentHits.size) withHits.add(coherentHits[hh++])
        }

        spread(capPerArtist(dedupe(withHits), maxPerArtist(taste.diversity))).take(60)
    }

    /**
     * Офлайн-«Моя волна»: та же факторная модель, но по музыке на телефоне.
     * Работает без сети, если онлайн-подбор ничего не вернул.
     */
    fun localWave(taste: MyWaveTaste, local: List<Track>): List<Track> {
        if (local.isEmpty()) return emptyList()
        val artistKeys = taste.artists.map { it.lowercase() }.toHashSet()
        val scored = local
            .filter { signature(it) !in taste.disliked }
            .mapNotNull { t ->
                var sc = factorScore(
                    t, artistKeys, taste.moods, taste.contextMoods, taste.soundTags,
                    taste.seedYears, taste.preferRu, taste.languageFilter, taste.heard,
                    taste.scripts, taste.genres,
                )
                sc += (taste.localNext[t.id] ?: 0).coerceAtMost(4) * 0.8
                if (sc.isFinite()) t to sc else null
            }
            .sortedByDescending { it.second }
            .map { it.first }
        // сначала то, что ещё не слышал; знакомое — в конец
        val fresh = scored.filter { signature(it) !in taste.heard }
        val familiar = scored.filter { signature(it) in taste.heard }
        return spread(capPerArtist(dedupe(fresh + familiar), maxPerArtist(taste.diversity))).take(60)
    }

    // ---- Потоки ----------------------------------------------------------

    suspend fun resolve(pageUrl: String, preferM4a: Boolean = false): Resolved = withContext(Dispatchers.IO) {
        val service = NewPipe.getServiceByUrl(pageUrl)
        val info = StreamInfo.getInfo(service, pageUrl)

        val audio = pickAudio(info.audioStreams, preferM4a)
            ?: throw IllegalStateException("Не удалось получить аудиопоток")

        val url = (audio.url ?: audio.content).orEmpty()
        if (url.isBlank()) throw IllegalStateException("Пустой адрес аудиопотока")

        Resolved(
            url = url,
            mimeType = audio.format?.mimeType,
            title = info.name.orEmpty(),
            artist = info.uploaderName.orEmpty(),
            durationMs = info.duration.coerceAtLeast(0L) * 1000L,
            thumbUrl = info.thumbnails?.lastOrNull()?.url,
            isHls = audio.deliveryMethod == DeliveryMethod.HLS ||
                url.contains(".m3u8", ignoreCase = true) ||
                audio.format?.mimeType?.contains("mpegurl", ignoreCase = true) == true,
        )
    }

    /**
     * Поток для скачивания: HLS-плейлист нельзя сохранить одним файлом,
     * поэтому при необходимости берём progressive-версию с YouTube.
     */
    suspend fun resolveForDownload(pageUrl: String, title: String, artist: String = ""): Resolved =
        withContext(Dispatchers.IO) {
            val primary = runCatching { resolveDownloadSource(pageUrl, title) }.getOrNull()
            if (primary != null) return@withContext primary

            val clean = title.substringBefore("(").substringBefore("[").trim()
                .ifBlank { title }
            val queries = LinkedHashSet<String>()
            if (clean.isNotBlank()) queries += clean
            if (artist.isNotBlank() && clean.isNotBlank()) queries += "$artist $clean"
            if (artist.isNotBlank()) queries += artist
            for (query in queries) {
                val results = runCatching {
                    search(ServiceList.YouTube, query, 10)
                }.getOrDefault(emptyList())
                for (track in results) {
                    val page = track.pageUrl ?: continue
                    val resolved = runCatching {
                        resolveDownloadSource(page, track.title)
                    }.getOrNull()
                    if (resolved != null) return@withContext resolved
                }
            }
            throw IOException("Источник отдаёт только HLS или аудиопоток недоступен")
        }

    /**
     * Пытается получить именно progressive-поток для скачивания.
     * Если аудио есть только в HLS, берём progressive-видео с дорожкой звука
     * и сохраняем его как аудиофайл — так скачивание работает и для ссылок.
     */
    private suspend fun resolveDownloadSource(pageUrl: String, fallbackTitle: String): Resolved? =
        withContext(Dispatchers.IO) {
            val service = runCatching { NewPipe.getServiceByUrl(pageUrl) }.getOrNull()
                ?: return@withContext null
            val info = runCatching { StreamInfo.getInfo(service, pageUrl) }.getOrNull()
                ?: return@withContext null
            val title = info.name.orEmpty().ifBlank { fallbackTitle }
            val artist = info.uploaderName.orEmpty()
            val duration = info.duration.coerceAtLeast(0L) * 1000L
            val thumb = info.thumbnails?.lastOrNull()?.url

            val audio = info.audioStreams
                .asSequence()
                .filter {
                    it.isUrl && !it.url.isNullOrBlank() &&
                        it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
                }
                .filter {
                    val mime = it.format?.mimeType.orEmpty()
                    mime.contains("mp4") || mime.contains("m4a") || mime.contains("mpeg")
                }
                .maxByOrNull { it.averageBitrate.coerceAtLeast(0) + it.bitrate.coerceAtLeast(0) }
            if (audio != null) {
                return@withContext Resolved(
                    url = audio.url.orEmpty(),
                    mimeType = audio.format?.mimeType ?: "audio/mp4",
                    title = title,
                    artist = artist,
                    durationMs = duration,
                    thumbUrl = thumb,
                )
            }

            val video = info.videoStreams
                .asSequence()
                .filter {
                    it.isUrl && !it.url.isNullOrBlank() && !it.isVideoOnly &&
                        it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
                }
                .filter { it.format?.mimeType.orEmpty().contains("mp4") }
                .maxByOrNull { it.height.toLong() * it.width }
            if (video != null) {
                return@withContext Resolved(
                    url = video.url.orEmpty(),
                    mimeType = "audio/mp4",
                    title = title,
                    artist = artist,
                    durationMs = duration,
                    thumbUrl = thumb,
                )
            }
            null
        }

    data class Resolved(
        val url: String,
        val mimeType: String?,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val thumbUrl: String?,
        val isHls: Boolean = false,
    )

    /**
     * Поток для отдельного видеоплеера «Просмотр». Сначала пытаемся взять
     * progressive-видео (в нём уже есть звук), иначе отдаём аудио и рисуем
     * обложку — так «Просмотр» работает даже для треков без видео.
     */
    suspend fun resolveVideo(pageUrl: String, maxHeight: Int? = null): ResolvedVideo =
        withContext(Dispatchers.IO) {
            val service = NewPipe.getServiceByUrl(pageUrl)
            val info = StreamInfo.getInfo(service, pageUrl)
            val all = (info.videoStreams + info.videoOnlyStreams)
                .filter { it.isUrl && !it.url.isNullOrBlank() }
            val dashUrl = info.dashMpdUrl?.takeIf { it.isNotBlank() }
            val progressive = all.filter {
                !it.isVideoOnly && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
            }
            val videoOnly = info.videoOnlyStreams
                .filter { it.isUrl && !it.url.isNullOrBlank() }
            // Формат берём из реальных размеров потока, а не из длительности:
            // вертикальный ролик может быть длиннее 90 секунд и наоборот.
            val sized = all.filter { it.width > 0 && it.height > 0 }
            val reference = sized.maxByOrNull { it.width.toLong() * it.height.toLong() }
            val videoWidth = reference?.width ?: 0
            val videoHeight = reference?.height ?: 0
            val isVertical = when {
                videoWidth > 0 && videoHeight > 0 -> videoHeight > videoWidth
                else -> info.isShortFormContent
            }
            val available = all
                .map { it.qualityLabel() }
                .filter { it > 0 }
                .distinct()
                .sortedDescending()
            val maxAvailable = available.firstOrNull()?.coerceAtMost(1080) ?: 1080
            val target = (maxHeight ?: maxAvailable).coerceIn(1, 1080)
            val qualities = WATCH_QUALITIES
            if (dashUrl != null) {
                return@withContext ResolvedVideo(
                    url = dashUrl,
                    mimeType = "application/dash+xml",
                    title = info.name.orEmpty(),
                    artist = info.uploaderName.orEmpty(),
                    durationMs = info.duration.coerceAtLeast(0L) * 1000L,
                    thumbUrl = info.thumbnails?.lastOrNull()?.url,
                    hasVideo = true,
                    qualities = qualities,
                    height = target,
                    isShort = info.isShortFormContent,
                    dashUrl = dashUrl,
                    videoWidth = videoWidth,
                    videoHeight = videoHeight,
                    isVertical = isVertical,
                )
            }
            val progressivePick = progressive
                .filter { it.qualityLabel() in 1..target }
                .maxByOrNull { it.qualityLabel() }
            val videoOnlyPick = videoOnly
                .filter { it.qualityLabel() in 1..target }
                .maxByOrNull { it.qualityLabel() }

            val video = when {
                progressivePick == null -> videoOnlyPick
                videoOnlyPick == null -> progressivePick
                videoOnlyPick.qualityLabel() > progressivePick.qualityLabel() -> videoOnlyPick
                else -> progressivePick
            }
            if (video != null) {
                val url = (video.url ?: video.content).orEmpty()
                if (url.isNotBlank()) {
                    val isVideoOnly = video.isVideoOnly
                    val audioUrl = if (isVideoOnly) {
                        pickAudio(info.audioStreams)?.let { (it.url ?: it.content).orEmpty() }
                            ?.takeIf { it.isNotBlank() }
                    } else null
                    val streamWidth = video.width
                    val streamHeight = video.height
                    return@withContext ResolvedVideo(
                        url = url,
                        mimeType = video.format?.mimeType,
                        title = info.name.orEmpty(),
                        artist = info.uploaderName.orEmpty(),
                        durationMs = info.duration.coerceAtLeast(0L) * 1000L,
                        thumbUrl = info.thumbnails?.lastOrNull()?.url,
                        hasVideo = true,
                        audioUrl = audioUrl,
                        videoOnly = isVideoOnly,
                        qualities = qualities,
                        height = video.qualityLabel(),
                        isShort = info.isShortFormContent,
                        videoWidth = streamWidth,
                        videoHeight = streamHeight,
                        isVertical = if (streamWidth > 0 && streamHeight > 0) {
                            streamHeight > streamWidth
                        } else {
                            isVertical
                        },
                    )
                }
            }

            val audio = pickAudio(info.audioStreams)
                ?: throw IllegalStateException("Не удалось получить видеопоток")
            val url = (audio.url ?: audio.content).orEmpty()
            if (url.isBlank()) throw IllegalStateException("Пустой адрес потока")
            ResolvedVideo(
                url = url,
                mimeType = audio.format?.mimeType,
                title = info.name.orEmpty(),
                artist = info.uploaderName.orEmpty(),
                durationMs = info.duration.coerceAtLeast(0L) * 1000L,
                thumbUrl = info.thumbnails?.lastOrNull()?.url,
                hasVideo = false,
                qualities = emptyList(),
                height = 0,
                isShort = info.isShortFormContent,
            )
        }

    /**
     * Стандартная «высота» качества: у вертикального 1080x1920 это 1080,
     * у горизонтального 1920x1080 — тоже 1080.
     */
    private fun VideoStream.qualityLabel(): Int {
        if (width > 0 && height > 0) return minOf(width, height)
        val parsed = getQuality()?.trim()?.takeWhile { it.isDigit() }?.toIntOrNull()
        return parsed ?: height.coerceAtLeast(0)
    }

    data class ResolvedVideo(
        val url: String,
        val mimeType: String?,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val thumbUrl: String?,
        val hasVideo: Boolean,
        val dashUrl: String? = null,
        val audioUrl: String? = null,
        val videoOnly: Boolean = false,
        val qualities: List<Int> = emptyList(),
        val height: Int = 0,
        val isShort: Boolean = false,
        val videoWidth: Int = 0,
        val videoHeight: Int = 0,
        val isVertical: Boolean = false,
    )

    /** Запасной источник: ищем тот же трек на SoundCloud и берём его поток. */
    suspend fun resolveFallback(title: String): String? = withContext(Dispatchers.IO) {
        val q = title.substringBefore("(").substringBefore("[").trim().ifBlank { title }
        val results = runCatching { search(ServiceList.SoundCloud, q, 12) }.getOrDefault(emptyList())
        for (t in results) {
            val page = t.pageUrl ?: continue
            val direct = runCatching { resolve(page).url }.getOrNull()
            if (!direct.isNullOrBlank()) return@withContext direct
        }
        null
    }

    private fun pickAudio(streams: List<AudioStream>, preferM4a: Boolean = false): AudioStream? {
        val usable = streams.filter { it.isUrl && !it.url.isNullOrBlank() }
        if (usable.isEmpty()) return null
        val progressive = usable.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val base = progressive.ifEmpty { usable }
        // MediaStore на части устройств не принимает audio/webm.
        // Для скачивания предпочитаем m4a/mp3, для прослушивания — лучшее качество.
        val compatible = base.filter {
            val m = it.format?.mimeType.orEmpty()
            m.contains("mp4") || m.contains("m4a") || m.contains("mpeg")
        }
        val pool = (if (preferM4a && compatible.isNotEmpty()) compatible else base).sortedWith(
            compareByDescending<AudioStream> {
                it.averageBitrate.coerceAtLeast(0) + it.bitrate.coerceAtLeast(0)
            },
        )
        return when (SettingsStore.quality.value) {
            0 -> pool.last()
            1 -> pool[pool.size / 2]
            else -> pool.first()
        }
    }

    // ---- Утилиты ---------------------------------------------------------

    private fun StreamInfoItem.toTrack(
        service: StreamingService,
        parseTitle: Boolean = true,
    ): Track {
        val rawTitle = name.orEmpty()
        val rawArtist = uploaderName.orEmpty()
        val split = if (parseTitle) {
            MusicFilter.splitArtistTitle(rawTitle, rawArtist)
        } else {
            null
        }
        return Track(
            id = url ?: rawTitle,
            title = split?.title?.ifBlank { rawTitle } ?: rawTitle,
            artist = split?.artist ?: rawArtist,
            durationMs = duration.coerceAtLeast(0L) * 1000L,
            pageUrl = url,
            artworkUri = thumbnails?.lastOrNull()?.url,
            source = if (service.serviceId == ServiceList.SoundCloud.serviceId) {
                TrackSource.SOUNDCLOUD
            } else {
                TrackSource.YOUTUBE
            },
        )
    }

    /** Только точные повторы (тот же ролик); версии одной песни остаются. */
    fun uniqueResults(tracks: List<Track>): List<Track> =
        tracks.distinctBy { it.pageUrl ?: it.id }

    /** Точное совпадение сверху, похожие варианты — ниже. */
    fun rankForQuery(tracks: List<Track>, query: String): List<Track> =
        tracks.sortedByDescending { songPriority(it, query) }

    fun dedupe(tracks: List<Track>): List<Track> {
        val out = ArrayList<Track>(tracks.size)
        for (t in tracks) {
            val duplicate = out.any { existing ->
                if (existing.id == t.id) {
                    true
                } else if (existing.pageUrl != null && existing.pageUrl == t.pageUrl) {
                    true
                } else {
                    MusicFilter.sameSongCautious(
                        existing.title, existing.artist, t.title, t.artist,
                    )
                }
            }
            if (!duplicate) out.add(t)
        }
        return out
    }

    /** Подпись песни (перезаливы/ремиксы/каверы = одна песня). */
    fun signature(t: Track): String = MusicFilter.signature(t.title, t.artist)

    /** Не более max треков одного исполнителя. */
    fun capPerArtist(tracks: List<Track>, max: Int): List<Track> {
        val counts = HashMap<String, Int>()
        return tracks.filter { t ->
            val k = MusicFilter.artistKey(t.artist).ifBlank { t.artist.lowercase() }
            val c = counts.getOrDefault(k, 0)
            if (c >= max) {
                false
            } else {
                counts[k] = c + 1
                true
            }
        }
    }

    /** Раскладка: один артист/одна песня не чаще, чем раз в cooldown треков. */
    fun spread(tracks: List<Track>): List<Track> {
        if (tracks.size < 3) return tracks
        val cooldown = 4
        val remaining = tracks.toMutableList()
        val out = ArrayList<Track>(tracks.size)
        val recentArtists = ArrayDeque<String>()
        val recentSigs = ArrayDeque<String>()
        while (remaining.isNotEmpty()) {
            var idx = remaining.indexOfFirst {
                MusicFilter.artistKey(it.artist) !in recentArtists &&
                    signature(it) !in recentSigs
            }
            if (idx < 0) idx = 0
            val t = remaining.removeAt(idx)
            out.add(t)
            recentArtists.addLast(MusicFilter.artistKey(t.artist))
            recentSigs.addLast(signature(t))
            while (recentArtists.size > cooldown) recentArtists.removeFirst()
            while (recentSigs.size > cooldown) recentSigs.removeFirst()
        }
        return out
    }

}
