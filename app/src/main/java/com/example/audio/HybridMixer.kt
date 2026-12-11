package com.example.audio

/**
 * Sample-aligned mixer for "system audio + microphone" mode.
 *
 * Background: reading two `AudioRecord`s sequentially on one thread makes each loop iteration take
 * twice the audio period, which pushes both hardware ring buffers past their capacity and produces
 * a permanently growing latency. Instead each stream gets its own producer and this mixer pairs
 * their frames.
 *
 * Each stream produces one frame per audio period, so a pair of pushes (one per stream) represents
 * the same slice of wall-clock audio and yields exactly one mixed frame. If one stream goes quiet
 * for longer than [maxPendingSkewFrames] pushes, its counterpart is emitted alone so captions never
 * stall waiting for a stream that may never deliver again.
 *
 * Pure Kotlin (no Android types) so the pairing logic is unit-testable.
 */
class HybridMixer(private val maxPendingSkewFrames: Int = 3) {

    private var pendingSystem: ByteArray? = null
    private var pendingMic: ByteArray? = null
    private var pendingSkew = 0

    fun pushSystem(frame: ByteArray): List<ByteArray> = push(isSystem = true, frame = frame)

    fun pushMic(frame: ByteArray): List<ByteArray> = push(isSystem = false, frame = frame)

    /** Releases anything still pending (call when capture stops). */
    fun flush(): List<ByteArray> {
        val out = listOfNotNull(pendingSystem, pendingMic)
        pendingSystem = null
        pendingMic = null
        pendingSkew = 0
        return if (out.size == 2) listOf(mixPcm16Average(out[0], out[1])) else out
    }

    private fun push(isSystem: Boolean, frame: ByteArray): List<ByteArray> {
        if (frame.isEmpty()) return emptyList()
        if (isSystem) pendingSystem = frame else pendingMic = frame

        val system = pendingSystem
        val mic = pendingMic
        if (system != null && mic != null) {
            pendingSystem = null
            pendingMic = null
            pendingSkew = 0
            return listOf(mixPcm16Average(system, mic))
        }

        pendingSkew++
        if (pendingSkew >= maxPendingSkewFrames) {
            val lonely = system ?: mic ?: return emptyList()
            pendingSystem = null
            pendingMic = null
            pendingSkew = 0
            return listOf(lonely)
        }
        return emptyList()
    }

    companion object {
        /**
         * Averages two little-endian PCM16 buffers.
         *
         * Averaging (instead of summing and clipping) keeps the level of both sources intact and
         * avoids the hard clipping distortion a plain sum produces when both streams are loud.
         */
        fun mixPcm16Average(a: ByteArray, b: ByteArray): ByteArray {
            val len = minOf(a.size, b.size)
            val out = ByteArray(len)
            var i = 0
            while (i + 1 < len) {
                val s1 = ((a[i + 1].toInt() shl 8) or (a[i].toInt() and 0xFF))
                val s2 = ((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xFF))
                val mixed = ((s1 + s2) / 2).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                out[i] = (mixed and 0xFF).toByte()
                out[i + 1] = ((mixed shr 8) and 0xFF).toByte()
                i += 2
            }
            return out
        }
    }
}
