package com.volna.player.util

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** DNS с DoH для проблемных доменов; провайдеры опрашиваются параллельно. */
object DoH {

    private val dohHosts = listOf(
        "youtube.com", "youtu.be", "youtube-nocookie.com", "yt.be",
        "googlevideo.com", "ytimg.com", "ggpht.com", "googleusercontent.com",
        "googleapis.com", "gstatic.com", "google.com",
        "soundcloud.com", "sndcdn.com", "bandcamp.com",
    )

    /**
     * Провайдеры, поддерживающие JSON-ответ (`application/dns-json`).
     * Список намеренно широкий: в России часть адресов недоступна, и
     * параллельный опрос выбирает тот, который сейчас работает.
     */
    private val dohEndpoints = listOf(
        "https://1.1.1.1/dns-query",
        "https://1.0.0.1/dns-query",
        "https://cloudflare-dns.com/dns-query",
        "https://dns.google/resolve",
        "https://8.8.8.8/resolve",
        "https://dns.adguard-dns.com/dns-query",
        "https://94.140.14.14/dns-query",
        "https://dns.quad9.net/dns-query",
    )

    private const val POSITIVE_TTL_MS = 10 * 60_000L
    private const val NEGATIVE_TTL_MS = 60_000L

    private data class Entry(val addrs: List<InetAddress>, val ts: Long, val ttl: Long) {
        fun fresh(now: Long) = now - ts < ttl
    }

    private val cache = ConcurrentHashMap<String, Entry>()

    private val dohClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .callTimeout(3500, TimeUnit.MILLISECONDS)
        .build()

    private val pool = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "volna-doh").apply { isDaemon = true }
    }

    val dns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val now = System.currentTimeMillis()
            cache[hostname]?.let { entry ->
                if (entry.fresh(now)) {
                    if (entry.addrs.isNotEmpty()) return entry.addrs
                    return Dns.SYSTEM.lookup(hostname)
                }
            }
            if (cache.size > 512) {
                cache.entries.removeIf { !it.value.fresh(now) }
            }

            val useDoh = dohHosts.any { hostname == it || hostname.endsWith(".$it") }
            if (useDoh) {
                val addrs = runCatching { resolveDoh(hostname) }.getOrDefault(emptyList())
                cache[hostname] = if (addrs.isNotEmpty()) {
                    Entry(addrs, now, POSITIVE_TTL_MS)
                } else {
                    Entry(emptyList(), now, NEGATIVE_TTL_MS)
                }
                if (addrs.isNotEmpty()) return addrs
            }
            return Dns.SYSTEM.lookup(hostname)
        }
    }

    /** Заранее прогреваем DNS, чтобы первый поиск не ждал резолв. */
    fun prewarm() {
        val hosts = listOf(
            "www.youtube.com", "youtubei.googleapis.com", "redirector.googlevideo.com",
            "api.soundcloud.com",
        )
        thread(name = "volna-doh-prewarm", isDaemon = true) {
            for (host in hosts) {
                runCatching { dns.lookup(host) }
            }
        }
    }

    /** Опрашивает провайдеров параллельно и возвращает первый непустой ответ. */
    private fun resolveDoh(host: String): List<InetAddress> {
        val completion = ExecutorCompletionService<List<InetAddress>>(pool)
        val futures = ArrayList<Future<List<InetAddress>>>(dohEndpoints.size)
        for (base in dohEndpoints) {
            futures += completion.submit(Callable {
                runCatching { resolveDohFrom(base, host) }.getOrDefault(emptyList())
            })
        }
        try {
            val deadline = System.currentTimeMillis() + 3_000L
            while (true) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0L) break
                val future = completion.poll(left, TimeUnit.MILLISECONDS) ?: break
                val result = runCatching { future.get() }.getOrDefault(emptyList())
                if (result.isNotEmpty()) return result
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            futures.forEach { runCatching { it.cancel(true) } }
        }
        return emptyList()
    }

    private fun resolveDohFrom(base: String, host: String): List<InetAddress> {
        val separator = if (base.contains('?')) '&' else '?'
        val request = Request.Builder()
            .url("$base${separator}name=$host&type=A")
            .header("accept", "application/dns-json")
            .header("user-agent", "Volna/1.3")
            .build()
        dohClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful || body.isBlank()) return emptyList()
            val answers = JSONObject(body).optJSONArray("Answer") ?: return emptyList()
            val out = ArrayList<InetAddress>(answers.length())
            for (i in 0 until answers.length()) {
                val answer = answers.optJSONObject(i) ?: continue
                if (answer.optInt("type") != 1) continue
                runCatching { out.add(InetAddress.getByName(answer.optString("data"))) }
            }
            return out
        }
    }
}
