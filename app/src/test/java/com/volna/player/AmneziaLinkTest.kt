package com.volna.player

import com.volna.player.net.AmneziaLink
import com.volna.player.net.XrayConfig
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater

class AmneziaLinkTest {

    private fun qCompress(json: String): String {
        val input = json.toByteArray(Charsets.UTF_8)
        val deflater = Deflater(8)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream()
        out.write((input.size ushr 24) and 0xFF)
        out.write((input.size ushr 16) and 0xFF)
        out.write((input.size ushr 8) and 0xFF)
        out.write(input.size and 0xFF)
        val buffer = ByteArray(8192)
        while (!deflater.finished()) {
            val n = deflater.deflate(buffer)
            out.write(buffer, 0, n)
        }
        deflater.end()
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(out.toByteArray())
        return "vpn://$encoded"
    }

    private fun xrayContainer(): String {
        val native = JSONObject().apply {
            put("outbounds", JSONArray().put(JSONObject().apply {
                put("protocol", "vless")
                put("settings", JSONObject().apply {
                    put("vnext", JSONArray().put(JSONObject().apply {
                        put("address", "vpn.example.com")
                        put("port", 443)
                        put("users", JSONArray().put(JSONObject().apply {
                            put("id", "11111111-2222-3333-4444-555555555555")
                            put("flow", "xtls-rprx-vision")
                        }))
                    }))
                })
                put("streamSettings", JSONObject().apply {
                    put("network", "tcp")
                    put("security", "reality")
                    put("realitySettings", JSONObject().apply {
                        put("serverName", "www.google.com")
                        put("publicKey", "0123456789abcdefghijklmnopqrstuvwxyzABCDEFG")
                        put("shortId", "abcd")
                        put("fingerprint", "chrome")
                        put("spiderX", "/")
                    })
                })
            }))
        }.toString()
        return JSONObject().apply {
            put("containers", JSONArray().put(JSONObject().apply {
                put("container", "amnezia-xray")
                put("xray", JSONObject().apply { put("last_config", native) })
            }))
        }.toString()
    }

    @Test
    fun parsesXrayContainer() {
        val link = qCompress(xrayContainer())
        val profile = XrayConfig.resolve(link).getOrThrow()
        assertEquals("vpn.example.com", profile.host)
        assertEquals(443, profile.port)
        assertEquals("reality", profile.security)
        assertEquals("www.google.com", profile.sni)
        assertEquals("abcd", profile.shortId)
    }

    @Test
    fun reportsUnsupportedWireGuard() {
        val link = qCompress(
            JSONObject().apply {
                put("containers", JSONArray().put(JSONObject().apply {
                    put("container", "amnezia-awg")
                }))
            }.toString(),
        )
        val result = AmneziaLink.parse(link)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("AmneziaWG"))
    }
}
