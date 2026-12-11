package com.example.model

/**
 * Single place where free-form language strings coming from a speech model, the AI response or
 * persisted preferences are turned into a code we actually support.
 *
 * Everything here is pure Kotlin on purpose: it is the cheapest possible thing to unit test and it
 * is the gate that stops a bogus code (for example `"auto"`, `"und"`, `"xx"`) from being used to
 * load a speech model for the wrong language.
 */
object LanguageCodes {

    /** Sentinel used to mean "let the engine decide the spoken language". */
    const val AUTO = AUTO_DETECT_LANGUAGE_CODE

    private val supported: Set<String> = SupportedLanguages.all.map { it.code }.toSet()

    /** ISO 639-1 codes we can recognise / translate to. */
    val supportedCodes: Set<String> get() = supported

    fun isSupported(code: String?): Boolean =
        code != null && code.trim().lowercase() in supported

    /**
     * Normalises a model-provided language label to a 2-letter ISO 639-1 code.
     *
     * Returns [fallback] (default `"en"`) only when the input cannot be resolved at all, and never
     * returns a code outside [supportedCodes]: callers rely on the result to pick a model.
     */
    fun normalize(raw: String?, fallback: String = "en"): String {
        val cleaned = raw?.trim()?.lowercase().orEmpty()
        if (cleaned.isEmpty()) return safeFallback(fallback)

        // Explicit "I could not tell" answers must not be coerced into a random 2-letter code.
        if (cleaned == AUTO || cleaned.startsWith("auto") || cleaned == "und" ||
            cleaned == "unknown" || cleaned == "n/a" || cleaned == "none"
        ) {
            return safeFallback(fallback)
        }

        val direct = cleaned.take(2)
        if (direct in supported) return direct

        return when {
            cleaned.contains("english") -> "en"
            cleaned.contains("viet") -> "vi"
            cleaned.contains("japan") -> "ja"
            cleaned.contains("korea") -> "ko"
            cleaned.contains("chin") || cleaned.contains("mandarin") || cleaned.contains("cantonese") -> "zh"
            cleaned.contains("french") -> "fr"
            cleaned.contains("span") -> "es"
            cleaned.contains("germ") -> "de"
            else -> safeFallback(fallback)
        }
    }

    private fun safeFallback(fallback: String): String {
        val normalized = fallback.trim().lowercase().take(2)
        return if (normalized in supported) normalized else "en"
    }
}
