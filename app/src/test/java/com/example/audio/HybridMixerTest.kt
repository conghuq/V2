package com.example.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridMixerTest {

    private fun pcm16(vararg samples: Int): ByteArray {
        val out = ByteArray(samples.size * 2)
        samples.forEachIndexed { index, value ->
            out[index * 2] = (value and 0xFF).toByte()
            out[index * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun decode(bytes: ByteArray): IntArray =
        IntArray(bytes.size / 2) { i ->
            val low = bytes[i * 2].toInt() and 0xFF
            val high = bytes[i * 2 + 1].toInt()
            (high shl 8) or low
        }

    @Test
    fun pairingOneFrameFromEachStreamEmitsOneMixedFrame() {
        val mixer = HybridMixer()
        assertTrue(mixer.pushSystem(pcm16(1000, 2000)).isEmpty())
        val out = mixer.pushMic(pcm16(3000, 4000))
        assertEquals(1, out.size)
        // Averaged, not summed: summing clipped when both streams were loud.
        assertArrayEquals(intArrayOf(2000, 3000), decode(out.first()))
    }

    @Test
    fun framesAreNotBufferedBeyondThePair() {
        val mixer = HybridMixer()
        mixer.pushSystem(pcm16(100))
        mixer.pushMic(pcm16(200))
        assertTrue(mixer.pushSystem(pcm16(300)).isEmpty())
        assertEquals(1, mixer.pushMic(pcm16(400)).size)
    }

    @Test
    fun stalledStreamIsSkippedAfterMaxSkew() {
        val mixer = HybridMixer(maxPendingSkewFrames = 3)
        // Mic keeps delivering (1st, 2nd, 3rd push) while the system stream is silent.
        assertTrue(mixer.pushMic(pcm16(10)).isEmpty())
        assertTrue(mixer.pushMic(pcm16(20)).isEmpty())
        val third = mixer.pushMic(pcm16(30))
        assertEquals(1, third.size)
        assertArrayEquals(intArrayOf(30), decode(third.first()))
    }

    @Test
    fun flushReleasesPendingAudio() {
        val mixer = HybridMixer()
        mixer.pushSystem(pcm16(11, 22))
        mixer.pushMic(pcm16(33, 44))
        assertTrue(mixer.flush().isEmpty())
        mixer.pushSystem(pcm16(55))
        assertEquals(1, mixer.flush().size)
    }

    @Test
    fun emptyFramesAreIgnored() {
        val mixer = HybridMixer()
        assertTrue(mixer.pushSystem(ByteArray(0)).isEmpty())
        assertTrue(mixer.pushMic(ByteArray(0)).isEmpty())
        assertTrue(mixer.flush().isEmpty())
    }

    @Test
    fun mixPcm16AverageNeverClips() {
        val loud = pcm16(Short.MAX_VALUE.toInt(), Short.MIN_VALUE.toInt())
        val out = HybridMixer.mixPcm16Average(loud, loud)
        assertArrayEquals(intArrayOf(Short.MAX_VALUE.toInt(), Short.MIN_VALUE.toInt()), decode(out))
    }
}
