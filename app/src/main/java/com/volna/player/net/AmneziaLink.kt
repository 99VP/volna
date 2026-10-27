package com.volna.player.net

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Inflater

/**
 * Разбор ссылки AmneziaVPN `vpn://...`.
 *
 * Формат: `vpn://` + base64url(qCompress(JSON)). Внутри — конфигурация
 * сервера с контейнерами. Встроенный Xray умеет только контейнер
 * `amnezia-xray` (VLESS/Reality). AmneziaWG, OpenVPN и WireGuard требуют
 * отдельных ядер, поэтому для них возвращаем понятную ошибку.
 */
object AmneziaLink {

    fun parse(link: String): Result<VlessProfile> = runCatching {
        val text = link.trim()
        require(text.startsWith("vpn://", ignoreCase = true)) {
            "Нужна ссылка vpn://"
        }
        val payload = text.substringAfter("vpn://")
        val unpacked = uncompress(payload)
        val root = JSONObject(unpacked)
        val containers = root.optJSONArray("containers")
            ?: throw IllegalArgumentException("В ссылке нет контейнеров")
        val types = ArrayList<String>()
        for (i in 0 until containers.length()) {
            val container = containers.optJSONObject(i) ?: continue
            val type = container.optString("container")
            types += type
            if (!type.contains("xray", ignoreCase = true)) continue
            val xray = container.optJSONObject("xray")
                ?: container.optJSONObject("ssxray")
                ?: continue
            val lastConfig = xray.optString("last_config").ifBlank {
                xray.optString("lastConfig")
            }
            if (lastConfig.isBlank()) continue
            parseNativeConfig(lastConfig)?.let { return@runCatching it }
        }
        val readable = types.filter { it.isNotBlank() }.joinToString(", ")
        throw IllegalArgumentException(
            if (types.any { it.contains("awg") || it.contains("wireguard") }) {
                "Это AmneziaWG/WireGuard ($readable). Встроенный Xray их не " +
                    "поддерживает — нужен VLESS-контейнер или AmneziaVPN."
            } else if (types.any { it.contains("openvpn") }) {
                "Это OpenVPN ($readable). Встроенный Xray его не поддерживает."
            } else {
                "В ссылке нет готового Xray/VLESS-контейнера ($readable)"
            },
        )
    }

    private fun parseNativeConfig(text: String): VlessProfile? {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (root.has("config")) {
            val nested = root.opt("config")
            val fromString = (nested as? String)?.let {
                runCatching { JSONObject(it) }.getOrNull()
            }
            val fromObject = nested as? JSONObject
            (fromString ?: fromObject)?.let { nestedRoot ->
                parseNativeConfig(nestedRoot.toString())?.let { return it }
            }
        }
        val outbounds = root.optJSONArray("outbounds") ?: return null
        for (i in 0 until outbounds.length()) {
            val outbound = outbounds.optJSONObject(i) ?: continue
            if (!outbound.optString("protocol").equals("vless", ignoreCase = true)) continue
            val settings = outbound.optJSONObject("settings") ?: continue
            val vnext = settings.optJSONArray("vnext")?.optJSONObject(0) ?: continue
            val user = vnext.optJSONArray("users")?.optJSONObject(0) ?: continue
            val stream = outbound.optJSONObject("streamSettings") ?: JSONObject()
            val security = stream.optString("security", "none")
            val reality = stream.optJSONObject("realitySettings")
            val tls = stream.optJSONObject("tlsSettings")
            val ws = stream.optJSONObject("wsSettings")
            val grpc = stream.optJSONObject("grpcSettings")
            val host = vnext.optString("address")
            val port = vnext.optInt("port", 443)
            if (host.isBlank()) continue
            val alpn = ArrayList<String>()
            val alpnArray = reality?.optJSONArray("alpn") ?: tls?.optJSONArray("alpn")
            if (alpnArray != null) {
                for (a in 0 until alpnArray.length()) {
                    val value = alpnArray.optString(a)
                    if (value.isNotBlank()) alpn += value
                }
            }
            return VlessProfile(
                host = host,
                port = port,
                uuid = user.optString("id"),
                security = security,
                network = stream.optString("network", "tcp"),
                sni = reality?.optString("serverName").orEmpty()
                    .ifBlank { tls?.optString("serverName").orEmpty() }
                    .ifBlank { host },
                fingerprint = reality?.optString("fingerprint").orEmpty()
                    .ifBlank { tls?.optString("fingerprint").orEmpty() }
                    .ifBlank { "chrome" },
                publicKey = reality?.optString("publicKey").orEmpty(),
                shortId = reality?.optString("shortId").orEmpty(),
                spiderX = reality?.optString("spiderX").orEmpty().ifBlank { "/" },
                flow = user.optString("flow").orEmpty(),
                path = ws?.optString("path").orEmpty().ifBlank { "/" },
                hostHeader = ws?.optJSONObject("headers")?.optString("Host").orEmpty(),
                serviceName = grpc?.optString("serviceName").orEmpty(),
                alpn = alpn,
            )
        }
        return null
    }

    private fun uncompress(payload: String): String {
        val raw = runCatching { Base64.getUrlDecoder().decode(payload) }
            .getOrElse { Base64.getDecoder().decode(payload) }
        require(raw.size > 4) { "Ссылка vpn:// слишком короткая" }
        val expected = ((raw[0].toInt() and 0xFF) shl 24) or
            ((raw[1].toInt() and 0xFF) shl 16) or
            ((raw[2].toInt() and 0xFF) shl 8) or
            (raw[3].toInt() and 0xFF)
        require(expected in 1..16 * 1024 * 1024) { "Некорректный размер конфига" }
        val inflater = Inflater()
        inflater.setInput(raw, 4, raw.size - 4)
        val out = ByteArrayOutputStream(expected)
        val buffer = ByteArray(8192)
        try {
            while (!inflater.finished() && out.size() < expected) {
                val n = inflater.inflate(buffer)
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                    continue
                }
                out.write(buffer, 0, n)
            }
        } finally {
            inflater.end()
        }
        val bytes = out.toByteArray()
        require(bytes.isNotEmpty()) { "Не удалось распаковать vpn://" }
        return String(bytes, Charsets.UTF_8)
    }
}
