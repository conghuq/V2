package com.example.service

import com.example.model.AudioSourceMode
import com.example.model.CaptionSegment
import com.example.model.CaptionSessionState
import com.example.model.CaptureStatus
import com.example.model.SoundCueType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared single-source-of-truth live caption stream between the Foreground Service,
 * the system-wide Floating Caption Overlay, and the Studio UI.
 */
object CaptionSessionBus {
    private val segmentIdGenerator = AtomicLong(1L)

    private val _state = MutableStateFlow(CaptionSessionState())
    val state: StateFlow<CaptionSessionState> = _state.asStateFlow()

    fun nextSegmentId(): Long = segmentIdGenerator.getAndIncrement()

    /**
     * Enters STARTING for a *new* session, so the previous transcript is cleared here (and only
     * here). [setStopped] deliberately keeps the last transcript on screen.
     */
    fun setStarting(source: AudioSourceMode, engineLabel: String) {
        _state.update {
            it.copy(
                status = CaptureStatus.STARTING,
                activeSource = source,
                activeEngineLabel = engineLabel,
                detectedSourceLanguage = null,
                partialText = "",
                partialTranslation = null,
                segments = emptyList(),
                latencyMs = 0L,
                errorMessage = null,
                aiStatusNotice = null,
                isLoudAlertActive = false
            )
        }
    }

    fun setRunning(engineLabel: String, isDeviceMuted: Boolean = false) {
        _state.update {
            it.copy(
                status = CaptureStatus.RUNNING,
                activeEngineLabel = engineLabel,
                isDeviceMutedWarning = isDeviceMuted,
                errorMessage = null
            )
        }
    }

    fun updateEngineAndLanguage(engineLabel: String, detectedLangCode: String?) {
        _state.update {
            it.copy(
                activeEngineLabel = engineLabel,
                detectedSourceLanguage = detectedLangCode ?: it.detectedSourceLanguage
            )
        }
    }

    fun updateDetectedLanguage(langCode: String) {
        _state.update { it.copy(detectedSourceLanguage = langCode) }
    }

    fun setPaused(paused: Boolean) {
        _state.update {
            if (it.status == CaptureStatus.IDLE) it
            else it.copy(status = if (paused) CaptureStatus.PAUSED else CaptureStatus.RUNNING)
        }
    }

    /**
     * Ends the session but keeps [CaptionSessionState.segments] and the detected language.
     *
     * Stopping capture used to wipe the transcript; when history saving is disabled (a documented
     * privacy opt-out) that destroyed the user's only copy of what was just said. The transcript is
     * cleared by the next [setStarting] or by an explicit "clear session".
     */
    fun setStopped() {
        _state.update { current ->
            current.copy(
                status = CaptureStatus.IDLE,
                partialText = "",
                partialTranslation = null,
                isLoudAlertActive = false,
                errorMessage = null,
                aiStatusNotice = null
            )
        }
    }

    /** Test-only: restores the singleton to its initial state between test cases. */
    fun resetForTests() {
        _state.value = CaptionSessionState()
    }

    fun setError(message: String) {
        _state.update {
            it.copy(
                status = CaptureStatus.ERROR,
                errorMessage = message
            )
        }
    }

    fun setAiNotice(notice: String?) {
        _state.update { it.copy(aiStatusNotice = notice) }
    }

    fun setOverlayAttached(attached: Boolean) {
        _state.update { it.copy(isOverlayAttached = attached) }
    }

    fun toggleOverlayMinimized() {
        _state.update { it.copy(isOverlayMinimized = !it.isOverlayMinimized) }
    }

    fun updateAudioMetrics(
        levelDb: Float,
        bars: List<Float>,
        soundCue: SoundCueType,
        loudAlert: Boolean
    ) {
        _state.update {
            it.copy(
                levelDb = levelDb,
                spectrumBars = bars,
                soundCue = soundCue,
                isLoudAlertActive = loudAlert
            )
        }
    }

    fun updatePartial(text: String, latencyMs: Long) {
        _state.update {
            it.copy(
                partialText = text,
                latencyMs = latencyMs
            )
        }
    }

    fun clearPartial() {
        _state.update { it.copy(partialText = "", partialTranslation = null) }
    }

    fun commitSegment(segment: CaptionSegment) {
        _state.update { current ->
            val updated = (current.segments + segment).takeLast(60)
            current.copy(
                partialText = "",
                partialTranslation = null,
                segments = updated,
                detectedSourceLanguage = segment.sourceLanguage.takeIf { it.isNotBlank() && it != "auto" }
                    ?: current.detectedSourceLanguage,
                latencyMs = if (segment.latencyMs > 0L) segment.latencyMs else current.latencyMs
            )
        }
    }

    fun updateSegmentTranslation(segmentId: Long, translatedText: String) {
        _state.update { current ->
            val updated = current.segments.map { seg ->
                if (seg.id == segmentId) seg.copy(translatedText = translatedText) else seg
            }
            current.copy(segments = updated)
        }
    }

    fun updateSegmentWithAiVerification(
        segmentId: Long,
        correctedOriginal: String,
        translatedText: String?,
        detectedLangCode: String,
        soundCue: SoundCueType
    ) {
        _state.update { current ->
            val updated = current.segments.map { seg ->
                if (seg.id == segmentId) {
                    seg.copy(
                        originalText = correctedOriginal,
                        translatedText = translatedText,
                        sourceLanguage = detectedLangCode,
                        soundCue = soundCue,
                        isAiVerified = true
                    )
                } else {
                    seg
                }
            }
            current.copy(
                segments = updated,
                detectedSourceLanguage = detectedLangCode
            )
        }
    }

    fun clearSessionTranscripts() {
        _state.update {
            it.copy(partialText = "", partialTranslation = null, segments = emptyList())
        }
    }
}
