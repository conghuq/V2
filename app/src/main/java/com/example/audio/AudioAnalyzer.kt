package com.example.audio

import com.example.model.SoundCueType
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

data class AudioFrameMetrics(
    val levelDb: Float,
    val normalizedBars: List<Float>,
    val soundCue: SoundCueType,
    val isSuddenSpike: Boolean
)

/**
 * Lightweight real-time acoustic DSP analyzer for 16-bit PCM mono frames (16 kHz).
 * Provides live waveform bars and sound-event classification even when completely offline or muted.
 */
class AudioAnalyzer {
    private var smoothedEnergy = 0.0f
    private var quietFrameStreak = 0
    private var lastAlertTimestampMs = 0L

    fun analyze(pcmBytes: ByteArray, length: Int, nowMs: Long = System.currentTimeMillis()): AudioFrameMetrics {
        if (length < 4) {
            return AudioFrameMetrics(
                levelDb = -60f,
                normalizedBars = listOf(0.06f, 0.08f, 0.06f, 0.08f, 0.06f),
                soundCue = SoundCueType.SILENCE,
                isSuddenSpike = false
            )
        }

        val sampleCount = length / 2
        val bandSize = (sampleCount / 5).coerceAtLeast(1)
        val bandMeans = FloatArray(5)
        var sumSquares = 0.0
        var zeroCrossings = 0
        var prevSample = 0

        for (i in 0 until sampleCount) {
            val low = pcmBytes[i * 2].toInt() and 0xFF
            val high = pcmBytes[i * 2 + 1].toInt()
            val sample = (high shl 8) or low
            val normalized = sample / 32768.0f

            sumSquares += normalized * normalized
            if (i > 0 && ((sample >= 0 && prevSample < 0) || (sample < 0 && prevSample >= 0))) {
                zeroCrossings++
            }
            prevSample = sample

            val bandIdx = (i / bandSize).coerceIn(0, 4)
            bandMeans[bandIdx] += abs(normalized)
        }

        val rms = sqrt(sumSquares / sampleCount).toFloat().coerceIn(0.00001f, 1.0f)
        val db = (20f * log10(rms)).coerceIn(-60f, 0f)
        val normalizedLevel = ((db + 54f) / 50f).coerceIn(0f, 1f)

        val bars = List(5) { idx ->
            val bandAvg = (bandMeans[idx] / bandSize).coerceIn(0f, 1f)
            val shaped = ((bandAvg * 4.5f) * 0.6f + normalizedLevel * 0.4f).coerceIn(0.08f, 1.0f)
            shaped
        }

        val zcrRatio = zeroCrossings.toFloat() / sampleCount.toFloat()
        val isSuddenSpike = normalizedLevel > 0.78f &&
            quietFrameStreak >= 6 &&
            (nowMs - lastAlertTimestampMs) > 2500L

        if (isSuddenSpike) {
            lastAlertTimestampMs = nowMs
        }

        if (normalizedLevel < 0.14f) {
            quietFrameStreak++
        } else {
            quietFrameStreak = 0
        }

        smoothedEnergy = smoothedEnergy * 0.7f + normalizedLevel * 0.3f

        val cue = when {
            isSuddenSpike -> SoundCueType.LOUD_ALERT
            smoothedEnergy < 0.12f -> SoundCueType.SILENCE
            zcrRatio in 0.02f..0.18f && smoothedEnergy > 0.18f -> SoundCueType.SPEECH
            smoothedEnergy > 0.20f -> SoundCueType.MUSIC
            else -> SoundCueType.SPEECH
        }

        return AudioFrameMetrics(
            levelDb = db,
            normalizedBars = bars,
            soundCue = cue,
            isSuddenSpike = isSuddenSpike
        )
    }
}
