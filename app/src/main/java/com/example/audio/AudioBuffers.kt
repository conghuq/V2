package com.example.audio

/**
 * Thread-safe circular buffer storing recent 16kHz 16-bit mono PCM audio frames
 * so AI verification can hear the exact real audio behind an utterance.
 */
class PcmRollingBuffer(private val capacityBytes: Int = 16000 * 2 * 4) {
    private val buffer = ByteArray(capacityBytes)
    private var writePos = 0
    private var totalWritten = 0

    @Synchronized
    fun append(data: ByteArray, length: Int) {
        if (length <= 0) return
        val offset = if (length > capacityBytes) length - capacityBytes else 0
        val count = length - offset
        val firstPart = minOf(count, capacityBytes - writePos)
        System.arraycopy(data, offset, buffer, writePos, firstPart)
        val remaining = count - firstPart
        if (remaining > 0) {
            System.arraycopy(data, offset + firstPart, buffer, 0, remaining)
        }
        writePos = (writePos + count) % capacityBytes
        totalWritten = (totalWritten + count).coerceAtMost(capacityBytes)
    }

    @Synchronized
    fun snapshotLastMs(durationMs: Int): ByteArray {
        val requestedBytes = ((durationMs.toLong() * 16000L * 2L) / 1000L).toInt()
        val available = minOf(requestedBytes, totalWritten)
        if (available <= 0) return ByteArray(0)

        val out = ByteArray(available)
        val start = (writePos - available + capacityBytes) % capacityBytes
        val firstPart = minOf(available, capacityBytes - start)
        System.arraycopy(buffer, start, out, 0, firstPart)
        val remaining = available - firstPart
        if (remaining > 0) {
            System.arraycopy(buffer, 0, out, firstPart, remaining)
        }
        return out
    }

    @Synchronized
    fun clear() {
        writePos = 0
        totalWritten = 0
    }
}

/**
 * Stateful converter from device-native PCM 16-bit audio (typically 48 kHz stereo, but OEMs also
 * hand out 44.1 kHz or mono) to 16 kHz mono little-endian, the only format Vosk and the Gemini WAV
 * payload accept.
 *
 * Two things this fixes compared with a naive per-chunk converter:
 *
 * 1. **Anti-aliasing.** Downsampling by ~3x without a prefilter folds everything above 8 kHz back
 *    into the speech band, which is audible as hiss and measurably hurts recognition. A box
 *    (moving-average) prefilter of the decimation factor is applied before interpolation.
 * 2. **Phase continuity.** The resampling position and the unconsumed tail of the previous chunk
 *    are carried over, so processing N chunks yields the same samples as processing one big buffer.
 *    Without this every 60 ms chunk restarts the interpolation, adding periodic timing jitter.
 *
 * Not thread-safe: one instance per audio stream, used from that stream's producer coroutine.
 */
class AudioResampler(private val outputSampleRate: Int = 16_000) {

    private var carry: FloatArray = FloatArray(0)
    private var offset = 0.0

    fun reset() {
        carry = FloatArray(0)
        offset = 0.0
    }

    fun process(
        input: ByteArray,
        bytesRead: Int,
        inputSampleRate: Int,
        channelCount: Int
    ): ByteArray {
        if (bytesRead <= 0) return ByteArray(0)
        val channels = channelCount.coerceAtLeast(1)
        val bytesPerFrame = 2 * channels
        val frames = bytesRead / bytesPerFrame
        if (frames <= 0) return ByteArray(0)

        val mono = FloatArray(frames)
        for (f in 0 until frames) {
            var sum = 0
            val base = f * bytesPerFrame
            for (c in 0 until channels) {
                val i = base + c * 2
                val low = input[i].toInt() and 0xFF
                val high = input[i + 1].toInt()
                sum += (high shl 8) or low
            }
            mono[f] = sum.toFloat() / channels
        }

        // No rate change and no leftover state: emit verbatim (zero latency, zero allocation churn).
        if (inputSampleRate == outputSampleRate && carry.isEmpty() && offset == 0.0) {
            return encode(mono, 0, mono.size)
        }

        val combined = FloatArray(carry.size + mono.size)
        System.arraycopy(carry, 0, combined, 0, carry.size)
        System.arraycopy(mono, 0, combined, carry.size, mono.size)

        val step = inputSampleRate.toDouble() / outputSampleRate.toDouble()
        val window = if (step >= 1.5) step.toInt().coerceAtLeast(2) else 1
        val signal = if (window > 1) boxFilter(combined, window) else combined

        val maxOut = ((combined.size - offset) / step).toInt().coerceAtLeast(0) + 2
        val outSamples = FloatArray(maxOut)
        var produced = 0
        var pos = offset
        val lastInterpolable = combined.size - 2
        while (pos <= lastInterpolable && produced < maxOut) {
            val idx0 = pos.toInt()
            val frac = (pos - idx0).toFloat()
            val sample = if (frac == 0f) {
                signal[idx0]
            } else {
                signal[idx0] * (1f - frac) + signal[idx0 + 1] * frac
            }
            outSamples[produced++] = sample
            pos += step
        }

        // Carry the unconsumed tail plus the fractional position into the next chunk.
        val keepFrom = pos.toInt().coerceIn(0, combined.size)
        carry = combined.copyOfRange(keepFrom, combined.size)
        offset = pos - keepFrom

        return encode(outSamples, 0, produced)
    }

    /** Centred (zero-phase) moving average implemented with prefix sums: O(n), no group delay. */
    private fun boxFilter(input: FloatArray, window: Int): FloatArray {
        val n = input.size
        if (n < window) return input.copyOf()
        val prefix = DoubleArray(n + 1)
        for (i in 0 until n) prefix[i + 1] = prefix[i] + input[i]
        val half = window / 2
        val out = FloatArray(n)
        for (i in 0 until n) {
            val lo = (i - half).coerceAtLeast(0)
            val hi = (i + half + 1).coerceAtMost(n)
            out[i] = ((prefix[hi] - prefix[lo]) / (hi - lo)).toFloat()
        }
        return out
    }

    private fun encode(samples: FloatArray, from: Int, count: Int): ByteArray {
        if (count <= 0) return ByteArray(0)
        val out = ByteArray(count * 2)
        for (i in 0 until count) {
            val value = samples[from + i]
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i * 2] = (value and 0xFF).toByte()
            out[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        return out
    }
}
