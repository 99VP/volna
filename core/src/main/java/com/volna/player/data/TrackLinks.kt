package com.volna.player.data

/**
 * Ссылки на один и тот же ролик. Нужны как запасные адреса, когда основной
 * адрес не отдал поток: другой домен YouTube, но тот же videoId. Другой трек
 * подставлять нельзя.
 */
object TrackLinks {

    private val YOUTUBE_ID = Regex(
        """(?i)(?:youtube\.com/(?:watch\?(?:[^\s]*&)?v=|shorts/|embed/|live/)|youtu\.be/)([A-Za-z0-9_-]{11})""",
    )

    fun youtubeId(pageUrl: String?): String? {
        val text = pageUrl?.trim().orEmpty()
        if (text.isEmpty()) return null
        return YOUTUBE_ID.find(text)?.groupValues?.getOrNull(1)
    }

    /** Варианты страницы того же ролика. Первый адрес не повторяется. */
    fun variants(pageUrl: String): List<String> {
        val id = youtubeId(pageUrl) ?: return listOf(pageUrl)
        val out = LinkedHashSet<String>()
        out.add(pageUrl)
        out.add("https://www.youtube.com/watch?v=$id")
        out.add("https://m.youtube.com/watch?v=$id")
        out.add("https://music.youtube.com/watch?v=$id")
        return out.toList()
    }
}
