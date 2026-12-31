package com.volna.player.playback

import java.util.concurrent.ConcurrentHashMap

object StreamUrlCache {

    private data class Entry(val url: String, val at: Long)

    private const val TTL_MS = 10 * 60_000L

    private val cache = ConcurrentHashMap<String, Entry>()

    fun get(pageUrl: String): String? {
        val entry = cache[pageUrl] ?: return null
        if (System.currentTimeMillis() - entry.at > TTL_MS) {
            cache.remove(pageUrl)
            return null
        }
        return entry.url
    }

    fun put(pageUrl: String, url: String) {
        if (pageUrl.isNotBlank() && url.isNotBlank()) {
            cache[pageUrl] = Entry(url, System.currentTimeMillis())
        }
    }

    fun invalidate(pageUrl: String) {
        cache.remove(pageUrl)
        cache.remove("fallback:$pageUrl")
    }

    fun getFallback(pageUrl: String): String? = get("fallback:$pageUrl")

    fun putFallback(pageUrl: String, url: String) {
        put("fallback:$pageUrl", url)
    }
}
