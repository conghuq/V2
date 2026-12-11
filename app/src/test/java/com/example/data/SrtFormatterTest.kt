package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SrtFormatterTest {

    private fun entry(
        id: Long,
        text: String,
        translation: String? = null,
        offsetMs: Long = 0L,
        durationMs: Long = 2000L,
        session: String = "s1"
    ) = CaptionEntryEntity(
        id = id,
        sessionId = session,
        originalText = text,
        translatedText = translation,
        sourceLanguage = "en",
        targetLanguage = translation?.let { "vi" },
        soundCueName = "SPEECH",
        timestampMs = 1_700_000_000_000L + offsetMs,
        durationMs = durationMs
    )

    @Test
    fun emptyInputProducesEmptyDocument() {
        assertEquals("", SrtFormatter.format(emptyList()))
    }

    @Test
    fun documentStartsAtSessionZeroAndNumbersCues() {
        val srt = SrtFormatter.format(
            listOf(
                entry(1, "Hello", "Xin chào", offsetMs = 0),
                entry(2, "World", null, offsetMs = 2500)
            )
        )
        val lines = srt.trim().split("\n")
        assertEquals("1", lines[0])
        assertEquals("00:00:00,000 --> 00:00:02,000", lines[1])
        assertEquals("Hello", lines[2])
        assertEquals("Xin chào", lines[3])
        assertTrue(srt.contains("2\n00:00:02,500 --> 00:00:04,500\nWorld"))
    }

    @Test
    fun entriesAreSortedChronologicallyRegardlessOfInputOrder() {
        val srt = SrtFormatter.format(
            listOf(
                entry(2, "second", offsetMs = 3000),
                entry(1, "first", offsetMs = 0)
            )
        )
        assertTrue(srt.indexOf("first") < srt.indexOf("second"))
    }

    @Test
    fun startTimestampMakesExportRelativeToSessionStart() {
        val srt = SrtFormatter.format(
            entries = listOf(entry(1, "late", offsetMs = 60_000)),
            startTimestampMs = 1_700_000_000_000L + 60_000
        )
        assertTrue(srt.contains("00:00:00,000 --> 00:00:02,000"))
    }

    @Test
    fun cuesNeverOverlapTheNextCue() {
        val srt = SrtFormatter.format(
            listOf(
                entry(1, "a", offsetMs = 0, durationMs = 6000),
                entry(2, "b", offsetMs = 1000, durationMs = 6000)
            )
        )
        // Second cue starts at 1s, so the first must be clamped to end there.
        assertTrue(srt.contains("00:00:00,000 --> 00:00:01,000"))
    }

    @Test
    fun blankEntriesAreSkipped() {
        val srt = SrtFormatter.format(listOf(entry(1, "  ", translation = null)))
        assertEquals("", srt)
    }

    @Test
    fun timestampsFormatHoursMinutesSecondsAndMillis() {
        assertEquals("01:02:03,004", SrtFormatter.formatTimestamp(3_723_004L))
        assertEquals("00:00:00,000", SrtFormatter.formatTimestamp(-5L))
    }
}
