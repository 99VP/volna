package com.volna.player

import com.volna.player.net.XrayConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class XrayConfigTest {

    private val link = "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
        "?encryption=none&security=reality&sni=www.google.com&fp=chrome" +
        "&pbk=0123456789abcdefghijklmnopqrstuvwxyzABCDEFG&sid=abcd&spx=%2F" +
        "&type=tcp&flow=xtls-rprx-vision#Test"

    @Test
    fun parsesRealityLink() {
        val profile = XrayConfig.parse(link).getOrThrow()
        assertEquals("example.com", profile.host)
        assertEquals(443, profile.port)
        assertEquals("reality", profile.security)
        assertEquals("www.google.com", profile.sni)
        assertEquals("xtls-rprx-vision", profile.flow)
        assertEquals("abcd", profile.shortId)
    }

    @Test
    fun buildsValidLookingRealityConfig() {
        val profile = XrayConfig.parse(link).getOrThrow()
        val json = XrayConfig.build(profile, 2080)
        assertTrue(json.contains("\"protocol\": \"vless\""))
        assertTrue(json.contains("\"security\":\"reality\""))
        assertTrue(json.contains("\"publicKey\":\"0123456789abcdefghijklmnopqrstuvwxyzABCDEFG\""))
        assertTrue(json.contains("\"flow\":\"xtls-rprx-vision\""))
        assertTrue(json.contains("\"port\": 2080"))
        // Сохраняем конфиг для проверки настоящим xray на CI/локально.
        runCatching {
            File("/tmp/volna-xray-reality.json").writeText(json)
        }
    }

    @Test
    fun buildsPlainConfigForLocalTunnelTest() {
        val plain = "vless://11111111-2222-3333-4444-555555555555@127.0.0.1:18447" +
            "?encryption=none&security=none&type=tcp"
        val json = XrayConfig.build(XrayConfig.parse(plain).getOrThrow(), 2080)
        runCatching { File("/tmp/volna-xray-plain.json").writeText(json) }
        assertTrue(json.contains("\"security\":\"none\"") || !json.contains("\"security\""))
    }

    @Test
    fun rejectsPlainLink() {
        assertTrue(XrayConfig.parse("https://example.com").isFailure)
    }
}
