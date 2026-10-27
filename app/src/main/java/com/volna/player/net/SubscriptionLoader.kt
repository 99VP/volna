package com.volna.player.net

import android.content.Context
import com.volna.player.util.DoH
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.yaml.snakeyaml.Yaml
import java.io.IOException
import java.net.Proxy
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Загрузка подписки по https:// (формат Clash/mihomo YAML, JSON или
 * base64-список vless://). Ищет первый VLESS-узел и превращает его
 * в профиль для встроенного Xray.
 *
 * Подписки, привязанные к конкретному приложению (по User-Agent/токену),
 * могут не отдаться — тогда покажем ошибку сервера.
 */
object SubscriptionLoader {

    suspend fun resolve(context: Context, url: String): Result<VlessProfile> =
        withContext(Dispatchers.IO) {
            val body = fetch(url)
                ?: return@withContext Result.failure(
                    IOException("Не удалось скачать подписку"),
                )
            parse(body)
        }

    private fun fetch(url: String): String? {
        val direct = client(null)
        val proxy = ProxyRuntime.currentProxy()
        val attempts = if (proxy != null) listOf(client(proxy), direct) else listOf(direct)
        for (http in attempts) {
            val body = runCatching {
                http.newCall(
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", "ClashMeta/1.19.0")
                        .header("Accept", "*/*")
                        .build(),
                ).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    response.body?.string().orEmpty()
                }
            }.getOrNull()
            if (!body.isNullOrBlank()) return body
        }
        return null
    }

    private fun client(proxy: Proxy?): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .dns(DoH.dns)
        if (proxy != null) builder.proxy(proxy)
        return builder.build()
    }

    fun parse(body: String): Result<VlessProfile> = runCatching {
        val text = body.trim()
        val content = decodeIfBase64(text) ?: text

        Regex("vless://[^\\s\"'<>]+").find(content)?.let { match ->
            return@runCatching XrayConfig.parse(match.value).getOrThrow()
        }

        val yaml = runCatching { Yaml().load<Any>(content) }.getOrNull()
        val proxies = (yaml as? Map<*, *>)?.get("proxies") as? List<*>
        if (proxies != null) {
            val types = proxies.mapNotNull {
                (it as? Map<*, *>)?.get("type")?.toString()
            }.distinct()
            for (item in proxies) {
                val node = item as? Map<*, *> ?: continue
                if (!node["type"]?.toString().equals("vless", ignoreCase = true)) continue
                return@runCatching toProfile(node)
            }
            throw IllegalArgumentException(
                "В подписке нет VLESS (есть: ${types.joinToString().ifBlank { "неизвестно" }})",
            )
        }
        throw IllegalArgumentException("Не удалось разобрать подписку")
    }

    private fun toProfile(node: Map<*, *>): VlessProfile {
        val server = node["server"]?.toString().orEmpty()
        val port = (node["port"] as? Number)?.toInt() ?: 443
        val uuid = node["uuid"]?.toString().orEmpty()
        require(server.isNotBlank()) { "В узле нет server" }
        require(uuid.isNotBlank()) { "В узле нет uuid" }
        val reality = node["reality-opts"] as? Map<*, *>
        val tls = node["tls"] == true || node["tls"]?.toString().equals("true", true)
        val security = when {
            reality != null -> "reality"
            tls -> "tls"
            else -> "none"
        }
        val ws = node["ws-opts"] as? Map<*, *>
        val headers = ws?.get("headers") as? Map<*, *>
        val grpc = node["grpc-opts"] as? Map<*, *>
        val alpn = (node["alpn"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
        return VlessProfile(
            host = server,
            port = port,
            uuid = uuid,
            security = security,
            network = node["network"]?.toString() ?: "tcp",
            sni = node["servername"]?.toString()
                ?: node["sni"]?.toString()
                ?: server,
            fingerprint = node["client-fingerprint"]?.toString()
                ?: node["fingerprint"]?.toString()
                ?: "chrome",
            publicKey = reality?.get("public-key")?.toString().orEmpty(),
            shortId = reality?.get("short-id")?.toString().orEmpty(),
            spiderX = "/",
            flow = node["flow"]?.toString().orEmpty(),
            path = ws?.get("path")?.toString() ?: "/",
            hostHeader = headers?.get("Host")?.toString().orEmpty(),
            serviceName = grpc?.get("grpc-service-name")?.toString().orEmpty(),
            alpn = alpn,
        )
    }

    private fun decodeIfBase64(text: String): String? {
        val compact = text.replace(Regex("\\s+"), "")
        if (compact.length < 16 || compact.contains("://")) return null
        if (!compact.matches(Regex("[A-Za-z0-9+/=_-]+"))) return null
        val bytes = runCatching { Base64.getDecoder().decode(compact) }
            .getOrElse {
                runCatching { Base64.getUrlDecoder().decode(compact) }.getOrNull()
            } ?: return null
        val decoded = String(bytes, Charsets.UTF_8)
        return decoded.takeIf {
            it.contains("://") || it.contains("proxies:")
        }
    }
}
