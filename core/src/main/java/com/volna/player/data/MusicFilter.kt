package com.volna.player.data

/**
 * Фильтр музыки (порт логики сайта "Волна" из server.py):
 * отсекает сборники, миксы, обзоры, длинные ролики; оставляет песни.
 *
 * Здесь же — «факторы» для подбора: настроение/жанр, характер звука, язык,
 * эпоха. Подбор опирается на эти факторы, а не на конкретные песни.
 */
object MusicFilter {

    private val BAD = Regex(
        "(?iu)(" +
            "сборник\\w*|плейлист\\w*|playlist\\w*|compilation\\w*|megamix\\w*|" +
            "non-?stop\\w*|continuous\\s+mix|dj\\s+mix|hours?\\b|час(?:а|ов|ы)?\\b|" +
            "greatest\\b|хит(?:ы|ов)?\\b|" +
            "альбом\\w*|full\\s+(?:album|concert|movie|stream)|" +
            "концерт\\w*|" +
            "подборк\\w*|" +
            "podcast\\w*|подкаст\\w*|audiobook\\w*|аудиокниг\\w*|" +
            "trailer\\w*|трейлер\\w*|обзор\\w*|review\\w*|" +
            "сериал\\w*|дубл\\w*|" +
            "интервью|interview\\w*|реакц\\w*|реценз\\w*|разбор\\w*|новост\\w*|news\\b|" +
            "gameplay\\w*|летсплей\\w*|фрагмент\\w*|отрыв\\w*|эпизод\\w*|episode\\w*|" +
            "clone\\s*hero|leaderboards?\\w*|beat\\s*saber|beatmap\\w*|full\\s*combo|osu!|playthrough\\w*|" +
            "\\bfc\\s*\\d{2,}|" +
            "пранк\\w*|шоу\\b|пресс\\w*|shorts|тикток|tiktok|нарезк\\w*|компиляц\\w*|" +
            "season\\s*\\d+|сезон\\s*\\d+|ep\\.?\\s*\\d+|" +
            "live\\s*stream|прямой\\s*эфир|прямая\\s*трансляция|" +
            "прикол\\w*|смешн\\w*|ytpbr|60fps|hd/60|перезалив|reupload|" +
            // стендапы и прочий разговорный/не-музыкальный контент
            "стендап\\w*|стенд-?ап\\w*|stand-?up\\w*|comedy\\w*|комеди\\w*|комик\\w*|" +
            "импровизац\\w*|монолог\\w*|скетч\\w*|sketch\\w*|ток-?шоу|talk\\s*show|" +
            "передач\\w*|выпуск\\w*|лекц\\w*|вебинар\\w*|озвучк\\w*|репортаж\\w*|эфир\\w*|" +
            "телеканал\\w*|разговор\\w*|вечерн\\w*\\s+шоу|пусть\\s+говорят|" +
            "премьер\\w*|premiere\\w*|клип\\w*|официальн\\w*\\s+видео|official\\s+video|" +
            "music\\s+video|полный\\s+альбом|" +
            "radio\\s+(?:show|station|stream)|радиопередач\\w*|радиоэфир\\w*" +
            ")",
    )

    // "1 час", "1 hour", длительность вида 1:02:33 в заголовке
    private val BAD2 = Regex("(?iu)(\\d{1,2}\\s*(час|hour|h)\\b|1\\s*час|one hour|\\d{1,2}:\\d{2}:\\d{2})")

    private val STOP = setOf(
        "feat", "ft", "official", "video", "music", "audio", "the", "and", "with",
        "prod", "version", "lyrics", "lyric", "remix", "song", "track",
    )

    private val VIDEOISH = Regex("(?iu)(клип|official video|music video|\\bmv\\b|lyric|live)")

    // «Mix» внутри скобок — это версия песни (2013 Mix), а не сборник.
    // Сборником считаем только mix/микс вне скобок.
    private val MIX_WORD = Regex("(?iu)\\b(mix|микс)\\b")
    private val BRACKETS = Regex("\\([^)]*\\)|\\[[^\\]]*\\]")

    /** Песня ли это (без сборников/обзоров, нормальной длительности). */
    fun isSong(title: String, durationSec: Long, maxSec: Long = 600, minSec: Long = 45): Boolean {
        if (title.isBlank()) return false
        if (BAD.containsMatchIn(title) || BAD2.containsMatchIn(title)) return false
        if (KIDS.containsMatchIn(title)) return false
        val outsideBrackets = title.replace(BRACKETS, " ")
        if (MIX_WORD.containsMatchIn(outsideBrackets)) return false
        if (durationSec in 1 until minSec) return false
        if (durationSec > maxSec) return false
        return true
    }

    /** Служебный/нежелательный текст (сборники, обзоры, миксы и т.п.). */
    fun isJunkText(text: String): Boolean =
        text.isNotBlank() && (
            BAD.containsMatchIn(text) ||
                BAD2.containsMatchIn(text) ||
                MIX_WORD.containsMatchIn(text.replace(BRACKETS, " "))
            )

    /** Детский контент (мультики, колыбельные, «Маша и Медведь» и т.п.). */
    private val KIDS = Regex(
        "(?iu)(маша\\s*и\\s*медвед|детск|для\\s*детей|детям|мультик|мультфильм|мультсериал|" +
            "колыбельн|сказк\\w*\\s+для|аудиосказк|песенки\\s*для|развивающ|малыш|кроха|" +
            "синий\\s*трактор|кукутики|малышарики|фиксики|смешарики|барбоскины|лунтик|" +
            "kids|children|nursery|cartoon|lullaby|toddler|baby\\s*song)",
    )

    fun isKidText(text: String): Boolean = text.isNotBlank() && KIDS.containsMatchIn(text)

    /** Каналы, которые не берём ни в поиск, ни в очередь. */
    private val BLOCKED_CHANNELS = Regex(
        "(?iu)(internet\\s*jesus|internetjesus|the8bitdrummer|8bitdrummer|8-?bit\\s*drummer)",
    )

    fun isBlockedChannel(text: String): Boolean =
        text.isNotBlank() && BLOCKED_CHANNELS.containsMatchIn(text)

    // ---- Исполнитель и название из подписи -------------------------------

    data class ArtistTitle(val artist: String, val title: String)

    private val ANY_BRACKET = Regex("[\\[(（【]([^\\])）】]*)[\\])）】]")

    private val SERVICE_TAG = Regex(
        "(?iu)^\\s*(?:" +
            "official\\s*(?:music\\s*)?video|official\\s*audio|official|" +
            "lyrics?|lyric\\s*video|audio|visuali[sz]er|hd|4k|mv|m/v|music\\s*video|" +
            "remaster(?:ed)?(?:\\s*\\d{4})?|explicit|clean|" +
            "官方\\s*(?:mv|music\\s*video|视频|音源|版)?|官方版|高清|完整版|" +
            "动态歌词|歌词版|中文字幕|中字|高音质|无损|纯享|现场版|1080p|720p|" +
            "audio\\s*only" +
            ")\\s*(?:(?:hd|4k|1080p|720p|60fps)\\s*)?$",
    )

    private val SERVICE_TAIL = Regex(
        "(?iu)\\s+(?:official\\s*(?:music\\s*)?video|official\\s*audio|" +
            "lyric\\s*video|music\\s*video|visuali[sz]er|mv|m/v)\\s*$",
    )

    /** Убирает служебные пометки: "(Official Video)", "[MV]", "(官方MV)", "(HD)". */
    fun cleanSongTitle(raw: String): String {
        var s = raw.trim()
        if (s.isBlank()) return s
        s = ANY_BRACKET.replace(s) { m ->
            if (SERVICE_TAG.matches(m.groupValues[1].trim())) " " else m.value
        }
        s = SERVICE_TAIL.replace(s, " ")
        s = s.replace(Regex("\\s+"), " ").trim()
        s = s.trim(' ', '-', '–', '—', '|', '/', ':', '·', '•')
        return s.ifBlank { raw.trim() }
    }

    private val VERSION_ONLY = Regex(
        "(?iu)^\\s*(?:" +
            "official\\s*(?:music\\s*)?video|official\\s*audio|official|" +
            "lyrics?|lyric\\s*video|audio|visuali[sz]er|hd|4k|mv|m/v|music\\s*video|" +
            "live|remix|cover|acoustic|instrumental|karaoke|version|edit|" +
            "slowed|sped\\s*up|nightcore|demo|remaster(?:ed)?|bonus|" +
            "现场|翻唱|伴奏|纯音乐|完整版|高清|歌词|动态歌词|官方|音频|音源|" +
            "字幕|中字|无损|高音质|女声|男声|8d|dj" +
            ")\\s*$",
    )

    private val SEPARATORS = listOf(" - ", " – ", " — ", "－", "—", "–", "｜", " | ")

    /**
     * Разбирает "Исполнитель - Название" и отдаёт канал, если разделителя нет.
     * Понимает китайские тире, полноширинные скобки и пометки вроде "(官方MV)".
     * Служебные пометки в названии сохраняются — по ним видно варианты.
     */
    fun splitArtistTitle(rawTitle: String, channel: String = ""): ArtistTitle {
        val clean = rawTitle.replace(Regex("\\s+"), " ").trim()
        val channelName = cleanArtistName(channel)
        for (sep in SEPARATORS) {
            val idx = separatorIndex(clean, sep)
            if (idx <= 0 || idx + sep.length >= clean.length) continue
            val left = clean.substring(0, idx).trim()
            val right = clean.substring(idx + sep.length).trim()
            if (left.isBlank() || right.isBlank()) continue
            if (VERSION_ONLY.matches(left) || VERSION_ONLY.matches(right)) continue
            val ck = artistKey(channelName)
            val lk = artistKey(cleanSongTitle(left))
            val rk = artistKey(cleanSongTitle(right))
            val artist: String
            val song: String
            when {
                ck.isNotBlank() && namesMatch(ck, lk) -> {
                    artist = left
                    song = right
                }
                ck.isNotBlank() && namesMatch(ck, rk) -> {
                    artist = right
                    song = left
                }
                else -> {
                    artist = left
                    song = right
                }
            }
            if (artist.length in 1..60 && song.length in 1..160) {
                val cleanArtist = cleanSongTitle(artist).ifBlank { artist }
                return ArtistTitle(cleanArtistName(cleanArtist), song)
            }
        }
        return ArtistTitle(channelName, clean)
    }

    /** Разделитель только вне скобок: "Song (Live - 2024)" не разрезается. */
    private fun separatorIndex(text: String, sep: String): Int {
        var depth = 0
        var i = 0
        while (i <= text.length - sep.length) {
            when (text[i]) {
                '(', '[', '（', '【' -> depth++
                ')', ']', '）', '】' -> depth = (depth - 1).coerceAtLeast(0)
            }
            if (depth == 0 && text.startsWith(sep, i)) return i
            i++
        }
        return -1
    }

    /** "Artist - Topic", "ArtistVEVO", "周杰伦官方频道" -> чистое имя. */
    fun cleanArtistName(raw: String): String {
        var s = raw.trim()
        s = s.replace(Regex("(?iu)\\s*[-–—]?\\s*topic\\s*$"), "")
        s = s.replace(Regex("(?iu)\\s*[-–—]?\\s*vevo\\s*$"), "")
        s = s.replace(Regex("(?iu)\\s+(?:official|official\\s+channel)\\s*$"), "")
        s = s.replace(Regex("\\s*(?:官方频道|官方頻道|官方)\\s*$"), "")
        return s.trim().ifBlank { raw.trim() }
    }

    private fun namesMatch(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        if (a == b) return true
        val shortest = minOf(a.length, b.length)
        val cjk = (a + b).any { it.code >= 0x2E80 }
        val minLength = if (cjk) 2 else 4
        return shortest >= minLength && (a.contains(b) || b.contains(a))
    }

    /** Мягкий фильтр для поиска: официальные клипы и лирика — та же песня. */
    fun isSongForSearch(
        title: String,
        durationSec: Long,
        maxSec: Long = 20 * 60,
        minSec: Long = 20,
    ): Boolean {
        if (title.isBlank()) return false
        if (durationSec in 1 until minSec) return false
        if (durationSec > maxSec) return false
        val core = cleanSongTitle(title)
        if (core.isBlank()) return false
        if (KIDS.containsMatchIn(core)) return false
        val outside = core.replace(BRACKETS, " ")
        if (BAD.containsMatchIn(outside) || BAD2.containsMatchIn(outside)) return false
        if (MIX_WORD.containsMatchIn(outside)) return false
        return true
    }

    /** Нормализация для сравнения запроса с результатами. */
    fun normalizeSearch(text: String): String =
        text.lowercase()
            .replace('ё', 'е')
            .replace('\u3000', ' ')
            .replace(Regex("[\\u200B-\\u200D\\uFEFF]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    /** Слова запроса: латиница/кириллица от 3 букв, иероглифы — от 2. */
    fun queryTokens(text: String): List<String> =
        normalizeSearch(text)
            .split(Regex("[\\s\\-–—|｜/]+"))
            .map { it.trim() }
            .filter { token ->
                token.isNotBlank() && !isStopWord(token) &&
                    (token.length >= 3 ||
                        (token.length >= 2 && token.any { it.code >= 0x2E80 }))
            }
            .distinct()

    /**
     * Настроение/жанр по словам названия/тегов/категории.
     * Это факторы стиля, а не привязка к конкретным песням.
     */
    private val MOODS: Map<String, List<String>> = mapOf(
        "sad" to listOf(
            "sad", "груст", "плач", "слез", "лирик", "прощ", "одинок", "печаль",
            "tears", "lonely", "broken", "pain", "скучаю", "потерял", "боль", "разлук",
        ),
        "funny" to listOf(
            "мем", "прикол", "смешн", "мемн", "funny", "meme", "пароди", "joke",
            "шутк", "баян", "rofl", "lol", "ржач",
        ),
        "love" to listOf(
            "love", "любов", "люблю", "сердце", "heart", "романт", "romantic",
            "ты моя", "любимая", "любимый", "поцел", "нежность",
        ),
        "party" to listOf(
            "party", "dance", "танц", "клуб", "энерг", "bang", "кач", "пляс",
            "громко", "фиест", "celebrat",
        ),
        "calm" to listOf(
            "lofi", "лофи", "chill", "чилл", "calm", "спокой", "relax", "sleep",
            "сон", "акустик", "acoustic", "piano", "пиан", "ambient", "эмбиент",
            "meditation", "медитац", "природа", "rain", "дожд",
        ),
        "rap" to listOf(
            "rap", "рэп", "hip", "hop", "хип", "trap", "трэп", "баттл", "бары", "flow",
            "drill", "дрилл", "underground", "андеграунд", "phonk", "фонк",
        ),
        "rock" to listOf(
            "rock", "рок", "metal", "метал", "punk", "панк", "guitar", "гитар",
            "nirvana", "indie", "инди", "альтернатив", "alternative",
        ),
        "electronic" to listOf(
            "electronic", "electro", "house", "techno", "edm", "synth", "синт",
            "dj", "remix", "dance", "dubstep", "hardstyle", "hyperpop", "хиперпоп",
            "trance", "транс",
        ),
        "epic" to listOf(
            "epic", "эпик", "саундтрек", "soundtrack", "ost", "orchestr", "оркестр",
            "choir", "хор", "cinematic", "кино",
        ),
        "medieval" to listOf(
            "medieval", "средневеков", "средневековье", "gregorian", "григориан",
            "chanting", "gregorian chant", "хорал", "celtic", "кельт",
            "ancient music", "древн", "atmospheric", "атмосфер", "ethereal",
            "фэнтези", "fantasy", "tavern", "таверн", "bardcore", "бард",
        ),
        "nostalgia" to listOf(
            "retro", "ретро", "nostalgi", "ностальг", "80s", "90s", "2000s", "old",
            "классик", "classic", "хиты прошлых",
        ),
    )

    fun moods(text: String): Set<String> {
        if (text.isBlank()) return emptySet()
        val t = text.lowercase()
        val out = HashSet<String>()
        for ((mood, words) in MOODS) {
            if (words.any { t.contains(it) }) out.add(mood)
        }
        return out
    }

    /** «Звуковой профиль»: темп/формат по словам (slowed, remix, 8d, acoustic, live, bass...). */
    private val SOUND_TAGS: Map<String, List<String>> = mapOf(
        "slowed" to listOf("slowed", "sped up", "spedup", "speed up", "speed-up", "замедл", "ускорен"),
        "remix" to listOf("remix", "ремикс", "edit", "flip", "bootleg", "mashup"),
        "8d" to listOf("8d", "8-d"),
        "bass" to listOf("bass boosted", "bassboost", " bass ", "phonk", "фонк", "808"),
        "lofi" to listOf("lofi", "лофи", "chill"),
        "acoustic" to listOf("acoustic", "акустик", "piano", "unplugged"),
        "live" to listOf(" live ", "concert", "концерт"),
        "instrumental" to listOf(
            "instrumental", "no vocals", "no vocal", "без вокала", "без слов",
            "инструментал", "минус", "минусовк", "backing track", "karaoke",
            "караоке", "bgm", "纯音乐", "伴奏", "轻音乐",
        ),
    )

    private val INSTRUMENTAL_HINTS = listOf(
        "instrumental", "no vocals", "no vocal", "без вокала", "без слов",
        "инструментал", "минус", "минусовк", "backing track", "karaoke",
        "караоке", "bgm", "background music", "soundtrack", "piano", "пиано",
        "guitar", "гитар", "saxophone", "sax", "violin", "скрипк", "cello",
        "orchestra", "оркестр", "symphony", "ambient", "эмбиент", "lofi",
        "lo-fi", "chillhop", "jazz", "джаз", "classical", "классик",
        "acoustic", "акустик", "meditation", "медитац", "nature sounds",
        "rain sounds", "шум дожд", "纯音乐", "轻音乐", "伴奏",
    )

    private val INSTRUMENTAL_WORD = Regex("(?iu)\\b(?:ost|original score|theme|score)\\b")

    /** Похоже на музыку без слов, даже если в названии нет слова «instrumental». */
    fun isInstrumentalText(text: String): Boolean {
        if (text.isBlank()) return false
        val t = text.lowercase()
        return INSTRUMENTAL_HINTS.any { t.contains(it) } ||
            INSTRUMENTAL_WORD.containsMatchIn(t)
    }

    fun soundTags(text: String): Set<String> {
        if (text.isBlank()) return emptySet()
        val t = text.lowercase()
        val out = HashSet<String>()
        for ((tag, words) in SOUND_TAGS) {
            if (words.any { t.contains(it) }) out.add(tag)
        }
        return out
    }

    /** Формат "Исполнитель - Название". */
    fun songLike(title: String): Boolean =
        title.contains(" - ") || title.contains(" – ") || title.contains(" — ")

    fun videoish(title: String): Boolean = VIDEOISH.containsMatchIn(title)

    fun tokens(text: String): Set<String> {
        val words = Regex("[\\p{L}\\p{N}]+").findAll(text.lowercase()).map { it.value }
        return words.filter { it.length >= 4 && it !in STOP }.toSet()
    }

    fun isCyrillic(text: String): Boolean =
        Regex("[а-яё]").findAll(text.lowercase()).count() >= 3

    /**
     * Похоже ли название на русский текст. Отсекает узбекскую/казахскую/
     * украинскую кириллицу, латиницу и имена с характерными нерусскими
     * окончаниями. Нужно для вкладки «Русские хиты», где чарты региона
     * содержат песни на разных языках.
     */
    fun isRussianText(text: String): Boolean {
        val t = text.lowercase().trim()
        if (t.isEmpty()) return false
        val foreignLetters =
            "ғқўҳңәөұүһҷӣӯіїєґђћљњџѓќѕ"
        if (t.any { it in foreignLetters }) return false
        val cyr = t.count { it in 'а'..'я' || it == 'ё' }
        if (cyr < 2) return false
        val lat = t.count { it in 'a'..'z' }
        val letters = cyr + lat
        if (letters == 0 || cyr.toFloat() / letters < 0.6f) return false
        val foreignEnding = Regex(
            "(?iu)(?:джан|жон|чон|бек|заде|оглы|кызы|швили|дзе)$",
        )
        for (word in Regex("[\\p{L}]+").findAll(t)) {
            if (foreignEnding.containsMatchIn(word.value)) return false
        }
        return true
    }

    /** Иероглифы, кана, хангыль — для китайских/японских/корейских запросов. */
    fun hasCjk(text: String): Boolean = text.any {
        it.code in 0x3040..0x30FF || it.code in 0x3400..0x9FFF ||
            it.code in 0xAC00..0xD7AF || it.code in 0xF900..0xFAFF
    }

    /** Основная письменность: помогает не смешивать японское с индийским. */
    fun scriptOf(text: String): String {
        val t = text.lowercase()
        return when {
            Regex("[ぁ-んァ-ン]").containsMatchIn(t) -> "japanese"
            Regex("[一-龯]").containsMatchIn(t) -> "japanese"
            Regex("[가-힣]").containsMatchIn(t) -> "korean"
            Regex("[ऀ-ॿ]").containsMatchIn(t) -> "devanagari"
            Regex("[а-яё]").containsMatchIn(t) -> "cyrillic"
            Regex("[a-z]").containsMatchIn(t) -> "latin"
            else -> "other"
        }
    }

    private val GENRES: Map<String, List<String>> = mapOf(
        "anime" to listOf(
            "anime", "аниме", "j-pop", "jpop", "vocaloid", "вокалоид",
            "opening", "ending", "опенинг", "эндинг", "ost", "саундтрек",
        ),
        "indian" to listOf(
            "indian", "india", "bollywood", "hindi", "punjabi", "bhangra",
            "индий", "болливуд", "хинди", "панджаб",
        ),
        "kpop" to listOf("k-pop", "kpop", "корейск"),
        "rock" to listOf("rock", "metal", "punk", "рок", "метал", "панк"),
        "rap" to listOf("rap", "hip-hop", "trap", "рэп", "хип-хоп", "трэп"),
        "electronic" to listOf("edm", "house", "techno", "trance", "dubstep", "электрон", "техно", "транс"),
        "jazz" to listOf("jazz", "джаз"),
        "classical" to listOf("classical", "classic", "классик", "оркестр", "symphony"),
        "folk" to listOf("folk", "фолк", "народн"),
    )

    fun genreHints(text: String): Set<String> {
        if (text.isBlank()) return emptySet()
        val t = text.lowercase()
        val out = HashSet<String>()
        for ((genre, words) in GENRES) {
            if (words.any { t.contains(it) }) out.add(genre)
        }
        return out
    }

    /** Жёсткие конфликты: индийское не мешаем с остальным, J-pop с K-pop. */
    fun genreConflict(a: Set<String>, b: Set<String>): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        if (a.contains("indian") != b.contains("indian")) return true
        if (a.contains("anime") && b.contains("kpop")) return true
        if (a.contains("kpop") && b.contains("anime")) return true
        return false
    }

    fun languageRu(text: String): Boolean = isCyrillic(text)

    fun sharesTokens(a: String, b: String): Boolean =
        tokens(a).any { it in tokens(b) }

    fun isStopWord(word: String): Boolean = word in STOP

    /** Год из названия: "(2019)", "[2004]", "2019 -". Нужен для фактора «эпоха». */
    fun yearIn(text: String): Int? {
        val m = Regex("(?<![\\d])(19\\d{2}|20[0-2]\\d)(?![\\d])").find(text) ?: return null
        val y = m.value.toIntOrNull() ?: return null
        return if (y in 1950..2035) y else null
    }

    /** Нормализованное название для поиска дублей ("Numb (Official Video)" -> "numb"). */
    fun titleKey(title: String): String {
        var s = title.lowercase()
        s = s.replace(Regex("(?iu)\\s(feat|ft|prod)\\.?\\s.*$"), " ")
        s = s.replace(Regex("\\([^)]*\\)"), " ")
        s = s.replace(Regex("\\[[^\\]]*\\]"), " ")
        s = s.replace(
            Regex("(?iu)(official|video|lyrics?|audio|remix|feat\\.?|ft\\.?|\\bhd\\b|\\b4k\\b|\\bmv\\b|visualizer|clip)"),
            " ",
        )
        s = s.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        return s
    }

    // ---- Осторожная склейка дублей -------------------------------------
    // Для поиска/очереди: убираем только сервисные пометки, но НЕ трогаем
    // live/remix/cover, чтобы не склеить разные версии одной песни.

    private val SERVICE_PAREN = Regex(
        "(?iu)\\(\\s*(official\\s*(music\\s*)?video|official\\s*audio|official|" +
            "lyrics?|lyric\\s*video|audio|visualizer|hd|4k|mv|m/v|music\\s*video|" +
            "remaster(ed)?(\\s*\\d{4})?|explicit|clean)\\s*\\)",
    )
    private val SERVICE_BRACKET = Regex(
        "(?iu)\\[\\s*(official\\s*(music\\s*)?video|official\\s*audio|official|" +
            "lyrics?|lyric\\s*video|audio|visualizer|hd|4k|mv|m/v|music\\s*video|" +
            "remaster(ed)?(\\s*\\d{4})?|explicit|clean)\\s*\\]",
    )
    private val SERVICE_WORD = Regex(
        "(?iu)\\b(official\\s*(music\\s*)?video|official\\s*audio|" +
            "lyric\\s*video|music\\s*video|visualizer)\\b",
    )
    private val FEAT_TAIL = Regex("(?iu)\\s(feat|ft|prod)\\.?\\s.*$")

    /** Исполнитель без служебных пометок: "Artist - Topic" -> "artist". */
    fun artistKey(artist: String): String {
        var s = artist.lowercase()
        s = s.replace(Regex("(?iu)\\s*[-–—]\\s*topic\\b"), " ")
        s = s.replace(Regex("(?iu)(vevo|topic|official)$"), " ")
        s = s.replace(Regex("(?iu)\\b(vevo|official|topic|music|channel|records|feat|ft|prod)\\b"), " ")
        s = s.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        return s
    }

    /**
     * Ключ осторожной склейки: исполнитель + ядро названия. Сервисные
     * пометки (Official Video, Lyrics, HD, Remastered) убираются, а
     * Live/Remix/Cover/Slowed остаются разными версиями.
     */
    fun dedupeKey(title: String, artist: String): String {
        var s = title.lowercase()
        s = s.replace(SERVICE_PAREN, " ")
        s = s.replace(SERVICE_BRACKET, " ")
        s = s.replace(FEAT_TAIL, " ")
        s = s.replace(SERVICE_WORD, " ")
        val a = artistKey(artist)
        if (a.isNotBlank()) {
            s = s.replace(Regex("^\\s*${Regex.escape(a)}\\s*[-–—:]\\s*"), " ")
        }
        s = s.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        return (if (a.isBlank()) "" else "$a|") + s
    }

    /** Совпадает ли название/исполнитель настолько, чтобы считать это дублем. */
    fun sameSongCautious(
        aTitle: String,
        aArtist: String,
        bTitle: String,
        bArtist: String,
    ): Boolean {
        val ka = dedupeKey(aTitle, aArtist)
        val kb = dedupeKey(bTitle, bArtist)
        if (ka.isBlank() || kb.isBlank()) return false
        if (ka == kb) return true
        val ta = ka.substringAfter('|')
        val tb = kb.substringAfter('|')
        val aa = ka.substringBefore('|')
        val ab = kb.substringBefore('|')
        if (ta.length >= 3 && ta == tb) {
            // Один и тот же текст названия; исполнители либо совпали,
            // либо один из них пустой/является префиксом другого.
            return aa.isBlank() || ab.isBlank() || aa == ab ||
                (aa.length >= 4 && ab.length >= 4 && (aa.contains(ab) || ab.contains(aa)))
        }
        return false
    }

    /** «Ядро» песни: первые значимые слова подписи (для склейки вариантов одной песни). */
    fun coreKey(title: String, artist: String): String =
        signature(title, artist).split(" ").filter { it.isNotEmpty() }.take(3).joinToString(" ")

    private val VARIANT_WORDS = setOf(
        "slowed", "reverb", "sped", "nightcore", "speed", "remix", "mashup",
        "version", "extended", "edit", "cover", "instrumental", "karaoke", "acoustic",
        "live", "ремикс", "кавер", "версия", "минус", "минусовка", "реп",
        "tik", "spedup", "8d",
    )

    /**
     * «Подпись» песни: ядро названия без исполнителя, служебных и вариантных слов.
     * Помогает считать перезаливы/каверы/ремиксы одной песней и не повторять её.
     */
    fun signature(title: String, artist: String): String {
        val base = titleKey(title)
        val artistTokens = tokens(artist)
        val words = base.split(" ").filter {
            it.isNotEmpty() && it !in artistTokens && !isStopWord(it) && it !in VARIANT_WORDS
        }
        val core = words.take(6).joinToString(" ")
        return core.ifBlank { base }
    }

    fun titleFamily(title: String): String {
        val core = signature(title, "").trim()
        if (core.isEmpty()) return ""
        val words = core.split(' ').filter { it.isNotBlank() }
        val first = words.firstOrNull { it.length >= 3 } ?: words.firstOrNull() ?: return ""
        return if (hasCjk(first) && first.length > 2) first.take(2) else first
    }
}
