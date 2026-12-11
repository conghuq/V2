package com.example.data

import java.util.Locale

/**
 * Turns stored caption rows into a standard SubRip (`.srt`) document.
 *
 * Kept as a pure object (no Room, no Android, no Context) so export behaviour is unit-testable and
 * so callers cannot accidentally export a mixed, multi-session timeline: pass the rows of exactly
 * one session.
 */
object SrtFormatter {

    private const val MIN_CUE_MS = 800L
    private const val MAX_CUE_MS = 6_000L

    /**
     * @param entries rows of a single recording session (any order).
     * @param startTimestampMs timeline origin; defaults to the earliest entry so the file starts at
     *   `00:00:00,000` relative to the session instead of to the wall clock.
     */
    fun format(
        entries: List<CaptionEntryEntity>,
        startTimestampMs: Long? = null
    ): String {
        if (entries.isEmpty()) return ""

        val chronological = entries
            .filter { it.originalText.isNotBlank() || !it.translatedText.isNullOrBlank() }
            .sortedWith(compareBy({ it.timestampMs }, { it.id }))
        if (chronological.isEmpty()) return ""

        val baseTime = startTimestampMs ?: chronological.first().timestampMs
        val sb = StringBuilder()
        var cueIndex = 1

        chronological.forEachIndexed { index, item ->
            val startMs = (item.timestampMs - baseTime).coerceAtLeast(0L)
            val nextStartMs = chronological.getOrNull(index + 1)
                ?.let { (it.timestampMs - baseTime).coerceAtLeast(0L) }

            val requestedDuration = item.durationMs.coerceIn(MIN_CUE_MS, MAX_CUE_MS)
            var endMs = startMs + requestedDuration
            // Never let a cue overlap the next one; subtitle players render overlaps inconsistently.
            if (nextStartMs != null && endMs > nextStartMs) {
                endMs = maxOf(startMs + MIN_CUE_MS, nextStartMs)
            }

            sb.append(cueIndex++).append('\n')
            sb.append(formatTimestamp(startMs)).append(" --> ").append(formatTimestamp(endMs)).append('\n')
            sb.append(sanitizeText(item.originalText)).append('\n')
            val translation = item.translatedText?.trim().orEmpty()
            if (translation.isNotEmpty()) {
                sb.append(sanitizeText(translation)).append('\n')
            }
            sb.append('\n')
        }

        return sb.toString()
    }

    private fun sanitizeText(raw: String): String =
        raw.replace("\r\n", "\n").replace('\r', '\n').trim()

    fun formatTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSeconds = safe / 1000
        val millis = safe % 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }
}
