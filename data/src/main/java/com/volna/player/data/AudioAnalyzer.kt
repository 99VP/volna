package com.volna.player.data

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Лёгкий профиль звука: громкость, тембр, середина и пульс. */
data class AudioProfile(
    val loudness: Float,
    val brightness: Float,
    val zeroCrossing: Float,
    val low: Float,
    val mid: Float,
    val high: Float,
    val midShare: Float,
    val pulse: Float,
)

object AudioAnalyzer {

    private const val MAX_SECONDS = 12.0
    private const val FRAME = 1024

    suspend fun analyze(context: Context, uri: String): AudioProfile? =
        withContext(Dispatchers.IO) {
            try {
                decode(context, uri)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

    private suspend fun decode(context: Context, uri: String): AudioProfile? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, Uri.parse(uri), null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0) return null
            val audioFormat = format ?: return null
            extractor.selectTrack(trackIndex)
            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return null
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var outputFormat = audioFormat
            var loops = 0
            val deadline = System.currentTimeMillis() + 15_000L
            val acc = Accumulator()

            while (!outputDone && acc.seconds < MAX_SECONDS && loops < 8000 &&
                System.currentTimeMillis() < deadline
            ) {
                currentCoroutineContext().ensureActive()
                loops++
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val input = codec.getInputBuffer(inIndex)
                        if (input == null) {
                            inputDone = true
                        } else {
                            val size = extractor.readSampleData(input, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(
                                    inIndex, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(
                                    inIndex, 0, size, extractor.sampleTime, 0,
                                )
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    outputFormat = codec.outputFormat
                } else if (outIndex >= 0) {
                    if (info.size > 0) {
                        val buffer = codec.getOutputBuffer(outIndex)
                        if (buffer != null) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            acc.add(buffer, outputFormat)
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                    }
                }
            }
            return acc.profile()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    internal class Accumulator {
        private val pending = FloatArray(FRAME)
        private var pendingSize = 0
        private var lowState = 0.0
        private var midState = 0.0
        private var frames = 0L
        private var loudSum = 0.0
        private var brightSum = 0.0
        private var zeroSum = 0.0
        private var lowSum = 0.0
        private var midSum = 0.0
        private var highSum = 0.0
        private var midShareSum = 0.0
        private var pulseCount = 0L
        private var lastRms = 0.0
        var seconds = 0.0
            private set

        fun add(buffer: java.nio.ByteBuffer, format: MediaFormat) {
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else {
                1
            }
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                44100
            }
            val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                android.media.AudioFormat.ENCODING_PCM_16BIT
            }
            val samples = when (encoding) {
                android.media.AudioFormat.ENCODING_PCM_FLOAT -> {
                    val src = buffer.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                    val count = src.remaining()
                    FloatArray(count).also { src.get(it) }
                }
                android.media.AudioFormat.ENCODING_PCM_16BIT -> {
                    val src = buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val count = src.remaining()
                    FloatArray(count) { src.get() / 32768f }
                }
                else -> return
            }
            if (samples.isEmpty()) return
            addSamples(samples, channels, sampleRate)
        }

        internal fun addSamples(samples: FloatArray, channels: Int, sampleRate: Int) {
            if (samples.isEmpty() || channels < 1 || sampleRate < 24000) return
            val mono = if (channels <= 1) {
                samples
            } else {
                val out = FloatArray(samples.size / channels)
                var i = 0
                while (i + channels <= samples.size) {
                    var sum = 0f
                    for (c in 0 until channels) sum += samples[i + c]
                    out[i / channels] = sum / channels
                    i += channels
                }
                out
            }
            feed(mono, sampleRate)
        }

        private fun feed(mono: FloatArray, sampleRate: Int) {
            var index = 0
            while (index < mono.size) {
                val take = minOf(FRAME - pendingSize, mono.size - index)
                System.arraycopy(mono, index, pending, pendingSize, take)
                pendingSize += take
                index += take
                if (pendingSize == FRAME) {
                    process(pending, sampleRate)
                    pendingSize = 0
                }
            }
        }

        private fun process(data: FloatArray, sampleRate: Int) {
            var energy = 0.0
            var diff = 0.0
            var zero = 0
            var low = 0.0
            var mid = 0.0
            var high = 0.0
            var prev = data[0].toDouble()
            val alphaLow = (2.0 * Math.PI * 300.0 / sampleRate).coerceAtMost(1.0)
            val alphaHigh = (2.0 * Math.PI * 3500.0 / sampleRate).coerceAtMost(1.0)
            for (x0 in data) {
                val x = x0.toDouble()
                energy += x * x
                diff += (x - prev) * (x - prev)
                if ((x >= 0) != (prev >= 0)) zero++
                lowState += alphaLow * (x - lowState)
                midState += alphaHigh * (x - midState)
                low += lowState * lowState
                val midPart = midState - lowState
                mid += midPart * midPart
                val highPart = x - midState
                high += highPart * highPart
                prev = x
            }
            val rms = sqrt(energy / FRAME)
            loudSum += rms
            brightSum += (sqrt(diff / FRAME) / (rms + 1e-6)) * (sampleRate / 44100.0)
            zeroSum += zero.toDouble() / FRAME
            val total = low + mid + high + 1e-9
            lowSum += low / total
            midSum += mid / total
            highSum += high / total
            midShareSum += mid / (low + mid + 1e-9)
            if (frames > 0L && rms > 0.012 && rms > lastRms * 1.45) pulseCount++
            lastRms = rms
            frames++
            seconds += FRAME.toDouble() / sampleRate
        }

        fun profile(): AudioProfile? {
            if (frames == 0L) return null
            val n = frames.toDouble()
            val loud = (loudSum / n).coerceIn(0.0, 1.0)
            if (loud < 0.005) return null
            return AudioProfile(
                loudness = loud.toFloat(),
                brightness = (brightSum / n).coerceIn(0.0, 1.0).toFloat(),
                zeroCrossing = (zeroSum / n).coerceIn(0.0, 1.0).toFloat(),
                low = (lowSum / n).coerceIn(0.0, 1.0).toFloat(),
                mid = (midSum / n).coerceIn(0.0, 1.0).toFloat(),
                high = (highSum / n).coerceIn(0.0, 1.0).toFloat(),
                midShare = (midShareSum / n).coerceIn(0.0, 1.0).toFloat(),
                pulse = (pulseCount / seconds.coerceAtLeast(1.0) / 4.0)
                    .coerceIn(0.0, 1.0).toFloat(),
            )
        }
    }
}
