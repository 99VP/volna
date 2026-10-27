package com.volna.player.data

import com.volna.player.util.DoH
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Текст песни по исполнителю и названию (LRCLIB, бесплатный открытый API).
 *
 * Для студийных треков текст точнее и появляется мгновенно. Если текста
 * нет — честно возвращаем null, а не выдумываем.
 */
object LyricsRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .dns(DoH.dns)
        .build()

    private val cache = ConcurrentHashMap<String, String>()

    suspend fun load(title: String, artist: String): String? = withContext(Dispatchers.IO) {
        val clean = cleanTitle(title)
        if (clean.isBlank() && artist.isBlank()) return@withContext null
        val key = "${artist.lowercase()}|${clean.lowercase()}"
        cache[key]?.let { return@withContext it }

        val exact = get(
            "https://lrclib.net/api/get" +
                "?artist_name=${encode(artist)}&track_name=${encode(clean)}",
        )
        val text = parseObject(exact)
            ?: parseSearch(
                get("https://lrclib.net/api/search?q=${encode("$artist $clean")}"),
            )
        if (!text.isNullOrBlank()) cache[key] = text
        text
    }

    private fun cleanTitle(title: String): String {
        var value = title
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("\\[[^]]*]"), " ")
        val noise = listOf(
            "official video", "official audio", "official music video", "lyrics",
            "lyric video", "audio", "video", "remastered", "remaster", "hd", "hq",
            "m/v", "mv", "prod.", "prod by",
        )
        for (word in noise) {
            value = value.replace(Regex("(?i)\\b${Regex.escape(word)}\\b"), " ")
        }
        return value.replace(Regex("\\s+"), " ").trim()
    }

    private fun get(url: String): String? = runCatching {
        client.newCall(
            Request.Builder()
                .url(url)
                .header("User-Agent", "Volna/1.3 (https://github.com/99VP/volna)")
                .header("Accept", "application/json")
                .build(),
        ).execute().use { response ->
            if (!response.isSuccessful) return@use null
            response.body?.string()
        }
    }.getOrNull()

    private fun parseObject(body: String?): String? {
        if (body.isNullOrBlank()) return null
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return json.optString("plainLyrics").takeIf { it.isNotBlank() }
            ?: json.optString("syncedLyrics").takeIf { it.isNotBlank() }?.stripTimestamps()
    }

    private fun parseSearch(body: String?): String? {
        if (body.isNullOrBlank()) return null
        val array = runCatching { JSONArray(body) }.getOrNull() ?: return null
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val plain = item.optString("plainLyrics")
            if (plain.isNotBlank()) return plain
            val synced = item.optString("syncedLyrics")
            if (synced.isNotBlank()) return synced.stripTimestamps()
        }
        return null
    }

    private fun String.stripTimestamps(): String = lineSequence()
        .map { it.replace(Regex("^\\[\\d{1,2}:\\d{2}(\\.\\d+)?]\\s*"), "") }
        .filter { it.isNotBlank() }
        .joinToString("\n")

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
