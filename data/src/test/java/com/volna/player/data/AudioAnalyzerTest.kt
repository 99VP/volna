package com.volna.player.data

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AudioAnalyzerTest {

    private fun sine(freq: Double, samples: Int, sampleRate: Int = 44100): FloatArray =
        FloatArray(samples) { i ->
            (0.5 * sin(2.0 * PI * freq * i / sampleRate)).toFloat()
        }

    @Test
    fun lowToneIsLouderInLowBand() {
        val acc = AudioAnalyzer.Accumulator()
        acc.addSamples(sine(100.0, 44100), 1, 44100)
        val profile = acc.profile()
        assertNotNull(profile)
        assertTrue(profile!!.low > profile.high)
    }

    @Test
    fun highToneIsLouderInHighBand() {
        val acc = AudioAnalyzer.Accumulator()
        acc.addSamples(sine(5000.0, 44100), 1, 44100)
        val profile = acc.profile()
        assertNotNull(profile)
        assertTrue(profile!!.high > profile.low)
    }

    @Test
    fun shortBuffersKeepRemainder() {
        val acc = AudioAnalyzer.Accumulator()
        acc.addSamples(sine(440.0, 960), 1, 44100)
        acc.addSamples(sine(440.0, 960), 1, 44100)
        assertNotNull(acc.profile())
    }

    @Test
    fun brightnessDoesNotDependOnSampleRate() {
        val first = AudioAnalyzer.Accumulator()
        first.addSamples(sine(1000.0, 44100, 44100), 1, 44100)
        val second = AudioAnalyzer.Accumulator()
        second.addSamples(sine(1000.0, 48000, 48000), 1, 48000)
        assertNotNull(first.profile())
        assertNotNull(second.profile())
        org.junit.Assert.assertEquals(
            first.profile()!!.brightness.toDouble(),
            second.profile()!!.brightness.toDouble(),
            0.05,
        )
    }

    @Test
    fun silenceIsRejected() {
        val acc = AudioAnalyzer.Accumulator()
        acc.addSamples(FloatArray(4096), 1, 44100)
        assertNull(acc.profile())
    }
}
