package com.volna.player.data

/**
 * Простое извлечение смысла из текста песни.
 *
 * Не LLM: частотные слова без стоп-слов плюс небольшой словарь настроений.
 * Этого достаточно, чтобы искать похожие треки не только по исполнителю,
 * но и по темам: ночь, любовь, дорога, грусть, танец и т.п.
 */
object MeaningExtractor {

    private val stopWords = setOf(
        // русские
        "это", "как", "что", "чтобы", "все", "всё", "еще", "ещё", "уже", "или",
        "когда", "если", "так", "там", "тут", "где", "мне", "меня", "тебя",
        "тебе", "его", "она", "они", "оно", "мы", "вы", "ты", "я", "но", "да",
        "нет", "не", "ни", "же", "ли", "бы", "был", "была", "было", "быть",
        "есть", "для", "про", "под", "над", "без", "при", "через", "между",
        "только", "даже", "очень", "просто", "себя", "свой", "своя", "свои",
        "этот", "эта", "эти", "тот", "та", "те", "весь", "вся", "всё", "моя",
        "мой", "мои", "твой", "твоя", "твои", "нас", "вас", "них", "кто",
        "чем", "что-то", "кто-то", "здесь", "сейчас", "потом", "опять",
        // английские
        "the", "and", "you", "your", "yours", "that", "this", "these", "those",
        "with", "from", "have", "has", "had", "was", "were", "are", "been",
        "for", "not", "but", "all", "any", "can", "could", "would", "should",
        "will", "just", "like", "don't", "dont", "didn't", "didnt", "isn't",
        "aint", "ain't", "i'm", "im", "i've", "ive", "it's", "its", "we're",
        "they", "them", "their", "there", "here", "when", "what", "who",
        "how", "why", "where", "into", "over", "under", "about", "after",
        "before", "again", "still", "more", "most", "some", "such", "only",
        "own", "same", "than", "then", "too", "very", "get", "got", "let",
        "say", "said", "know", "knows", "want", "wanna", "gonna", "going",
        "make", "made", "take", "took", "see", "seen", "come", "came",
    )

    private val moods: Map<String, List<String>> = mapOf(
        "любовь" to listOf("love", "heart", "kiss", "люб", "сердц", "поцелу"),
        "ночь" to listOf("night", "midnight", "ноч", "полноч"),
        "танец" to listOf("dance", "dancing", "танц"),
        "вечеринка" to listOf("party", "club", "вечерин", "клуб"),
        "грусть" to listOf("sad", "tears", "cry", "груст", "слез", "плач"),
        "мечта" to listOf("dream", "dreams", "мечт", "мечта"),
        "огонь" to listOf("fire", "burn", "огон", "горя"),
        "дождь" to listOf("rain", "дожд"),
        "лето" to listOf("summer", "лето", "летним"),
        "зима" to listOf("winter", "снег", "зим"),
        "дорога" to listOf("road", "highway", "дорог", "шоссе"),
        "город" to listOf("city", "town", "город"),
        "свет" to listOf("light", "shine", "свет", "сия"),
        "тьма" to listOf("dark", "darkness", "темн", "тьма"),
        "свобода" to listOf("free", "freedom", "свобод"),
        "небо" to listOf("sky", "heaven", "неб", "рай"),
        "одиночество" to listOf("lonely", "alone", "одинок", "один"),
        "время" to listOf("time", "время", "час"),
    )

    fun keywords(text: String, limit: Int = 6): List<String> {
        val counts = HashMap<String, Int>()
        for (word in words(text)) {
            if (word.length < 4 || word in stopWords) continue
            counts[word] = (counts[word] ?: 0) + 1
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
                .thenByDescending { it.key.length })
            .take(limit)
            .map { it.key }
    }

    fun moods(text: String): List<String> {
        val lower = text.lowercase()
        return moods.entries
            .filter { (_, stems) -> stems.any { lower.contains(it) } }
            .map { it.key }
    }

    private fun words(text: String): List<String> =
        Regex("[A-Za-zА-Яа-яЁё]{4,}")
            .findAll(text.lowercase())
            .map { it.value }
            .toList()
}
