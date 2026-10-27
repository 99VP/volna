package com.volna.player.net

import java.net.URI
import java.net.URLDecoder

/**
 * Разбор ссылки vless:// и сборка конфигурации Xray.
 *
 * Поддерживаются VLESS + Reality, VLESS + TLS и VLESS без TLS,
 * транспорт tcp/ws/grpc. Ссылка содержит приватный ключ (UUID), поэтому
 * хранится только в приватных настройках приложения.
 */
data class VlessProfile(
    val host: String,
    val port: Int,
    val uuid: String,
    val security: String,
    val network: String,
    val sni: String,
    val fingerprint: String,
    val publicKey: String,
    val shortId: String,
    val spiderX: String,
    val flow: String,
    val path: String,
    val hostHeader: String,
    val serviceName: String,
    val alpn: List<String>,
)

object XrayConfig {

    const val SOCKS_PORT = 2080
    const val SOCKS_HOST = "127.0.0.1"

    /** vless:// или AmneziaVPN vpn:// (только Xray-контейнер). */
    fun resolve(link: String): Result<VlessProfile> {
        val text = link.trim()
        return when {
            text.startsWith("vless://", ignoreCase = true) -> parse(text)
            text.startsWith("vpn://", ignoreCase = true) -> AmneziaLink.parse(text)
            else -> Result.failure(
                IllegalArgumentException("Нужна ссылка vless:// или vpn://"),
            )
        }
    }

    fun parse(link: String): Result<VlessProfile> = runCatching {
        val text = link.trim()
        require(text.startsWith("vless://", ignoreCase = true)) {
            "Нужна ссылка vless://"
        }
        val uri = URI(text)
        val uuid = uri.userInfo?.substringBefore(':')?.trim().orEmpty()
        require(uuid.isNotBlank()) { "В ссылке нет UUID" }
        val host = uri.host?.trim().orEmpty()
        require(host.isNotBlank()) { "В ссылке нет сервера" }
        val port = if (uri.port in 1..65535) uri.port else 443
        val query = parseQuery(uri.rawQuery)
        val security = (query["security"] ?: "none").lowercase()
        val network = (query["type"] ?: "tcp").lowercase()
        require(network in setOf("tcp", "ws", "grpc")) {
            "Транспорт $network пока не поддерживается"
        }
        val reality = security == "reality"
        val publicKey = query["pbk"].orEmpty()
        if (reality) require(publicKey.isNotBlank()) { "Для Reality нужен pbk" }
        val sni = query["sni"] ?: query["host"] ?: host
        val profile = VlessProfile(
            host = host,
            port = port,
            uuid = uuid,
            security = security,
            network = network,
            sni = sni,
            fingerprint = query["fp"] ?: "chrome",
            publicKey = publicKey,
            shortId = query["sid"].orEmpty(),
            spiderX = query["spx"] ?: "/",
            flow = query["flow"].orEmpty(),
            path = query["path"] ?: "/",
            hostHeader = query["host"].orEmpty(),
            serviceName = query["serviceName"].orEmpty(),
            alpn = query["alpn"]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                .orEmpty(),
        )
        profile
    }

    fun build(profile: VlessProfile, socksPort: Int = SOCKS_PORT): String {
        val stream = buildString {
            append("\"network\":\"${escape(profile.network)}\"")
            if (profile.security != "none") {
                append(",\"security\":\"${escape(profile.security)}\"")
            }
            if (profile.security == "reality") {
                append(",\"realitySettings\":{")
                append("\"serverName\":\"${escape(profile.sni)}\",")
                append("\"fingerprint\":\"${escape(profile.fingerprint)}\",")
                append("\"publicKey\":\"${escape(profile.publicKey)}\",")
                append("\"shortId\":\"${escape(profile.shortId)}\",")
                append("\"spiderX\":\"${escape(profile.spiderX)}\"")
                if (profile.alpn.isNotEmpty()) {
                    append(",\"alpn\":[")
                    profile.alpn.forEachIndexed { index, value ->
                        if (index > 0) append(',')
                        append("\"${escape(value)}\"")
                    }
                    append("]")
                }
                append("}")
            } else if (profile.security == "tls") {
                append(",\"tlsSettings\":{")
                append("\"serverName\":\"${escape(profile.sni)}\",")
                append("\"fingerprint\":\"${escape(profile.fingerprint)}\"")
                if (profile.alpn.isNotEmpty()) {
                    append(",\"alpn\":[")
                    profile.alpn.forEachIndexed { index, value ->
                        if (index > 0) append(',')
                        append("\"${escape(value)}\"")
                    }
                    append("]")
                }
                append("}")
            }
            when (profile.network) {
                "ws" -> {
                    append(",\"wsSettings\":{\"path\":\"${escape(profile.path)}\"")
                    if (profile.hostHeader.isNotBlank()) {
                        append(",\"headers\":{\"Host\":\"${escape(profile.hostHeader)}\"}")
                    }
                    append("}")
                }
                "grpc" -> {
                    append(",\"grpcSettings\":{\"serviceName\":\"${escape(profile.serviceName)}\"}")
                }
            }
        }
        val user = buildString {
            append("\"id\":\"${escape(profile.uuid)}\",\"encryption\":\"none\"")
            if (profile.flow.isNotBlank()) {
                append(",\"flow\":\"${escape(profile.flow)}\"")
            }
        }
        return """
            {
              "log": { "loglevel": "warning" },
              "inbounds": [
                {
                  "tag": "socks",
                  "listen": "${SOCKS_HOST}",
                  "port": $socksPort,
                  "protocol": "socks",
                  "settings": { "auth": "noauth", "udp": true }
                }
              ],
              "outbounds": [
                {
                  "tag": "vless",
                  "protocol": "vless",
                  "settings": {
                    "vnext": [
                      {
                        "address": "${escape(profile.host)}",
                        "port": ${profile.port},
                        "users": [ { $user } ]
                      }
                    ]
                  },
                  "streamSettings": { $stream }
                }
              ],
              "routing": { "domainStrategy": "AsIs" }
            }
        """.trimIndent()
    }

    private fun parseQuery(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = HashMap<String, String>()
        for (pair in raw.split('&')) {
            if (pair.isBlank()) continue
            val key = pair.substringBefore('=').let(::decode).lowercase()
            val value = if (pair.contains('=')) pair.substringAfter('=').let(::decode) else ""
            if (key.isNotBlank()) out[key] = value
        }
        return out
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun escape(value: String): String = buildString(value.length + 8) {
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
        }
    }
}
