package com.example.audio

import com.example.model.SoundCueType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure JVM tests for the audio path that feeds Vosk and the AI verifier.
 * These used to be three "Example" tests; they are the cheapest guard we have against regressions
 * that only show up as "captions are wrong" on a real device.
 */
class AudioPipelineTest {

    // ---------------------------------------------------------------- AudioAnalyzer

    @Test
    fun audioAnalyzer_detectsSilenceAndSuddenSpike() {
        val analyzer = AudioAnalyzer()
        val silentFrame = ByteArray(3200)

        var lastMetrics = analyzer.analyze(silentFrame, silentFrame.size, nowMs = 1000L)
        repeat(8) { idx ->
            lastMetrics = analyzer.analyze(silentFrame, silentFrame.size, nowMs = 1100L + idx * 100L)
        }
        assertEquals(SoundCueType.SILENCE, lastMetrics.soundCue)

        val loudFrame = sineFrame(frequencyHz = 440.0, sampleRate = 16000, frames = 1600, amplitude = 30000.0)
        val spikeMetrics = analyzer.analyze(loudFrame, loudFrame.size, nowMs = 3000L)
        assertTrue(spikeMetrics.isSuddenSpike)
        assertEquals(SoundCueType.LOUD_ALERT, spikeMetrics.soundCue)
    }

    // ---------------------------------------------------------------- AudioResampler

    @Test
    fun resampler_16kMonoInputIsCopiedVerbatim() {
        val resampler = AudioResampler()
        val input = sineFrame(440.0, 16000, 960, 12000.0)
        val out = resampler.process(input, input.size, inputSampleRate = 16000, channelCount = 1)
        assertArrayEquals(input, out)
    }

    @Test
    fun resampler_48kStereoDownsamplesToOneTenthOfTheChunk() {
        val resampler = AudioResampler()
        val input = sineStereoFrame(440.0, 48000, 480, 12000.0) // 10 ms
        val out = resampler.process(input, input.size, inputSampleRate = 48000, channelCount = 2)
        // 10 ms at 16 kHz mono, 16-bit -> 160 frames -> 320 bytes
        assertEquals(320, out.size)
    }

    /**
     * Streaming 1 s of audio must yield the same *duration* of 16 kHz audio as one call. A converter
     * that restarts at every chunk boundary drifts and slowly desynchronises captions from the
     * video, which is exactly the bug this locks down.
     */
    @Test
    fun resampler_chunkedProcessingKeepsTotalDuration() {
        val resampler = AudioResampler()
        val sampleRate = 48000
        val chunkFrames = 2880 // 60 ms
        val chunks = 16
        var producedBytes = 0
        repeat(chunks) { chunk ->
            val input = sineStereoFrame(
                frequencyHz = 440.0,
                sampleRate = sampleRate,
                frames = chunkFrames,
                amplitude = 12000.0,
                startOffset = chunk * chunkFrames
            )
            producedBytes += resampler.process(input, input.size, sampleRate, 2).size
        }
        // 16 * 60 ms * 16000 Hz * 2 bytes = 30720 bytes (+-2 % for filter edges)
        val expected = 30_720
        assertTrue(
            "produced $producedBytes bytes, expected about $expected",
            abs(producedBytes - expected) <= expected / 50
        )
    }

    @Test
    fun resampler_preservesToneAndAmplitude() {
        val resampler = AudioResampler()
        val sampleRate = 48000
        val frequency = 440.0
        val chunkFrames = 2880
        val resampled = java.io.ByteArrayOutputStream()
        repeat(16) { chunk ->
            val input = sineStereoFrame(frequency, sampleRate, chunkFrames, 12000.0, chunk * chunkFrames)
            resampled.write(resampler.process(input, input.size, sampleRate, 2))
        }
        val samples = decodeMono(resampled.toByteArray())
        assertTrue("no output produced", samples.isNotEmpty())

        // Frequency: 440 Hz at 16 kHz -> ~880 zero crossings per second.
        val seconds = samples.size / 16000.0
        val crossings = countZeroCrossings(samples) / seconds
        assertTrue("zero crossing rate $crossings", abs(crossings - 880.0) < 880.0 * 0.08)

        // Amplitude: a 12000-amplitude input must stay within a few percent of that after filtering.
        val rms = sqrt(samples.map { it * it }.average())
        val peakExpected = 12000.0 / sqrt(2.0)
        assertTrue("rms=$rms expected≈$peakExpected", abs(rms - peakExpected) < peakExpected * 0.15)
    }

    // ---------------------------------------------------------------- PcmRollingBuffer

    @Test
    fun pcmRollingBuffer_handlesWraparoundSnapshot() {
        val ring = PcmRollingBuffer(capacityBytes = 100)
        val first = ByteArray(70) { (it + 1).toByte() }
        val second = ByteArray(50) { (it + 71).toByte() }
        ring.append(first, first.size)
        ring.append(second, second.size)

        val snap = ring.snapshotLastMs(2) // 2 ms at 16 kHz mono -> 64 bytes
        assertEquals(64, snap.size)
        val expected = (57..120).map { it.toByte() }.toByteArray()
        assertArrayEquals(expected, snap)
    }

    @Test
    fun pcmRollingBuffer_returnsWholeBufferWhenRequestExceedsContent() {
        val ring = PcmRollingBuffer(capacityBytes = 64)
        val data = ByteArray(20) { it.toByte() }
        ring.append(data, data.size)
        assertArrayEquals(data, ring.snapshotLastMs(5000))
    }

    // ---------------------------------------------------------------- helpers

    private fun sineFrame(
        frequencyHz: Double,
        sampleRate: Int,
        frames: Int,
        amplitude: Double,
        startOffset: Int = 0
    ): ByteArray {
        val out = ByteArray(frames * 2)
        for (i in 0 until frames) {
            val t = (startOffset + i).toDouble()
            val value = (sin(2.0 * Math.PI * frequencyHz * t / sampleRate) * amplitude).toInt()
            out[i * 2] = (value and 0xFF).toByte()
            out[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun sineStereoFrame(
        frequencyHz: Double,
        sampleRate: Int,
        frames: Int,
        amplitude: Double,
        startOffset: Int = 0
    ): ByteArray {
        val mono = sineFrame(frequencyHz, sampleRate, frames, amplitude, startOffset)
        val stereo = ByteArray(frames * 4)
        for (i in 0 until frames) {
            stereo[i * 4] = mono[i * 2]
            stereo[i * 4 + 1] = mono[i * 2 + 1]
            stereo[i * 4 + 2] = mono[i * 2]
            stereo[i * 4 + 3] = mono[i * 2 + 1]
        }
        return stereo
    }

    private fun decodeMono(bytes: ByteArray): DoubleArray {
        val out = DoubleArray(bytes.size / 2)
        for (i in out.indices) {
            val low = bytes[i * 2].toInt() and 0xFF
            val high = bytes[i * 2 + 1].toInt()
            out[i] = ((high shl 8) or low).toDouble()
        }
        return out
    }

    private fun countZeroCrossings(samples: DoubleArray): Double {
        var crossings = 0
        for (i in 1 until samples.size) {
            if ((samples[i] >= 0 && samples[i - 1] < 0) || (samples[i] < 0 && samples[i - 1] >= 0)) {
                crossings++
            }
        }
        return crossings.toDouble()
    }
}
