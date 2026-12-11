package com.example.service

import com.example.model.AudioSourceMode
import com.example.model.CaptionSegment
import com.example.model.CaptureStatus
import com.example.model.SoundCueType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CaptionSessionBusTest {

    @Before
    fun setUp() = CaptionSessionBus.resetForTests()

    @After
    fun tearDown() = CaptionSessionBus.resetForTests()

    private fun segment(id: Long, text: String = "hello") = CaptionSegment(
        id = id,
        originalText = text,
        sourceLanguage = "en",
        soundCue = SoundCueType.SPEECH
    )

    @Test
    fun committingASegmentClearsThePartialLine() {
        CaptionSessionBus.updatePartial("partial", 100L)
        CaptionSessionBus.commitSegment(segment(1))
        assertEquals("", CaptionSessionBus.state.value.partialText)
        assertEquals(1, CaptionSessionBus.state.value.segments.size)
    }

    @Test
    fun segmentWindowIsBoundedToSixtyLines() {
        repeat(70) { index -> CaptionSessionBus.commitSegment(segment(index.toLong(), "line $index")) }
        val segments = CaptionSessionBus.state.value.segments
        assertEquals(60, segments.size)
        assertEquals("line 10", segments.first().originalText)
        assertEquals("line 69", segments.last().originalText)
    }

    @Test
    fun stoppingKeepsTheTranscriptSoNothingIsLost() {
        CaptionSessionBus.setStarting(AudioSourceMode.MICROPHONE, "Offline (EN)")
        CaptionSessionBus.setRunning("Offline (EN)")
        CaptionSessionBus.commitSegment(segment(1, "keep me"))
        CaptionSessionBus.setStopped()

        val state = CaptionSessionBus.state.value
        assertEquals(CaptureStatus.IDLE, state.status)
        assertEquals(1, state.segments.size)
        assertEquals("keep me", state.segments.first().originalText)
    }

    @Test
    fun startingANewSessionClearsThePreviousTranscript() {
        CaptionSessionBus.commitSegment(segment(1, "old"))
        CaptionSessionBus.setStarting(AudioSourceMode.SYSTEM_AUDIO, "AI Đa ngôn ngữ")
        assertTrue(CaptionSessionBus.state.value.segments.isEmpty())
        assertEquals(CaptureStatus.STARTING, CaptionSessionBus.state.value.status)
    }

    @Test
    fun aiVerificationUpdatesInPlace() {
        CaptionSessionBus.commitSegment(segment(5, "gibberish"))
        CaptionSessionBus.updateSegmentWithAiVerification(
            segmentId = 5,
            correctedOriginal = "correct words",
            translatedText = "bản dịch",
            detectedLangCode = "en",
            soundCue = SoundCueType.SPEECH
        )
        val updated = CaptionSessionBus.state.value.segments.first()
        assertEquals("correct words", updated.originalText)
        assertEquals("bản dịch", updated.translatedText)
        assertTrue(updated.isAiVerified)
    }

    @Test
    fun errorStateKeepsMessage() {
        CaptionSessionBus.setError("boom")
        assertEquals(CaptureStatus.ERROR, CaptionSessionBus.state.value.status)
        assertEquals("boom", CaptionSessionBus.state.value.errorMessage)
    }
}
