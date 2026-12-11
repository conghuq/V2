package com.example.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageCodesTest {

    @Test
    fun autoIsNeverTurnedIntoATwoLetterCode() {
        // Regression: "auto".take(2) used to produce "au", which selected the Vietnamese model.
        assertEquals("en", LanguageCodes.normalize("auto", fallback = "en"))
        assertFalse(LanguageCodes.normalize("auto") == "au")
    }

    @Test
    fun unsupportedCodesFallBackInsteadOfLeakingThrough() {
        assertEquals("en", LanguageCodes.normalize("xx"))
        assertEquals("vi", LanguageCodes.normalize("zz", fallback = "vi"))
        assertEquals("en", LanguageCodes.normalize("und"))
        assertEquals("en", LanguageCodes.normalize(null))
        assertEquals("en", LanguageCodes.normalize(""))
    }

    @Test
    fun regionAndNameVariantsAreNormalised() {
        assertEquals("en", LanguageCodes.normalize("en-US"))
        assertEquals("vi", LanguageCodes.normalize("vi-VN"))
        assertEquals("zh", LanguageCodes.normalize("zh-CN"))
        assertEquals("ja", LanguageCodes.normalize("Japanese"))
        assertEquals("ko", LanguageCodes.normalize("korean"))
        assertEquals("es", LanguageCodes.normalize("Spanish (Mexico)"))
        assertEquals("de", LanguageCodes.normalize("German"))
        assertEquals("fr", LanguageCodes.normalize("FR"))
    }

    @Test
    fun allSupportedCodesRoundTrip() {
        SupportedLanguages.all.forEach { language ->
            assertEquals(language.code, LanguageCodes.normalize(language.code))
            assertTrue(LanguageCodes.isSupported(language.code))
        }
    }

    @Test
    fun byCodeOrNullRejectsUnknownLanguages() {
        assertEquals(null, SupportedLanguages.byCodeOrNull("au"))
        assertEquals("vi", SupportedLanguages.byCodeOrNull("vi")?.code)
        // Display fallback still works for the UI layer.
        assertEquals("vi", SupportedLanguages.byCode("au").code)
    }
}
