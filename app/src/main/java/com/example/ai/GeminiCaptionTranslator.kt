package com.example.ai

import android.util.Log
import com.example.model.AUTO_DETECT_LANGUAGE_CODE
import com.example.model.LanguageCodes
import com.example.model.SoundCueType
import com.example.model.SupportedLanguages
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.ByteArrayOutputStream

private const val TAG = "GeminiCaptionTranslator"
private const val PRIMARY_TIMEOUT_MS = 10_000L
private const val FALLBACK_TIMEOUT_MS = 18_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class CloudAudioCaptionResult(
    val originalText: String,
    val translatedText: String?,
    val detectedLanguageCode: String,
    val soundCue: SoundCueType
)

/**
 * Audio-grounded multilingual verifier, language auto-detector, and bilingual translator
 * powered by Firebase AI Logic (gemini-3.5-flash-lite primary + gemini-4-hydrogen fallback).
 */
class GeminiCaptionTranslator {

    private fun createTextTranslationModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 512
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val audioSchema = Schema.obj(
        properties = mapOf(
            "detectedLanguage" to Schema.string(
                description = "ISO 639-1 lowercase 2-letter code of the spoken language in the audio, e.g. en, vi, ja, ko, zh, fr, es, de"
            ),
            "correctedOriginal" to Schema.string(
                description = "Exact spoken words transcribed verbatim from the audio with proper punctuation; empty string if only music or silence"
            ),
            "translation" to Schema.string(
                description = "Concise, natural translation into the requested target language; empty string if detectedLanguage matches target language or if silence"
            ),
            "soundCue" to Schema.enumeration(
                values = listOf("SPEECH", "MUSIC", "LOUD_ALERT", "SILENCE"),
                description = "Primary sound event in the clip"
            )
        ),
        optionalProperties = listOf("translation")
    )

    private fun createAudioModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = audioSchema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryTranslationModel by lazy {
        createTextTranslationModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val fallbackTranslationModel by lazy {
        createTextTranslationModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    // Use gemini-3.5-flash-lite (MINIMAL) as primary for lowest latency live caption verification
    private val primaryAudioModel by lazy {
        createAudioModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val fallbackAudioModel by lazy {
        createAudioModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun translateLineStreaming(
        text: String,
        sourceLangCode: String,
        targetLangCode: String,
        onPartialTranslation: (String) -> Unit
    ): Result<String> {
        if (text.isBlank() || (sourceLangCode != AUTO_DETECT_LANGUAGE_CODE && sourceLangCode == targetLangCode)) {
            return Result.success("")
        }
        val sourceHint = if (sourceLangCode == AUTO_DETECT_LANGUAGE_CODE) {
            "ngôn ngữ gốc tự nhận diện"
        } else {
            SupportedLanguages.byCode(sourceLangCode).displayNameVi
        }
        val targetLang = SupportedLanguages.byCode(targetLangCode).displayNameVi

        val prompt = """
            Dịch câu phụ đề trực tiếp sau từ $sourceHint sang $targetLang thật tự nhiên, súc tích để đọc nhanh trên màn hình.
            Nếu câu đầu vào đã là $targetLang thì giữ nguyên câu đó.
            Chỉ trả về đúng câu đã dịch, không giải thích hay thêm ngoặc kép.
            Nội dung: $text
        """.trimIndent()

        return try {
            val translated = runWithFallback(primaryTranslationModel, fallbackTranslationModel) { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        onPartialTranslation(sb.toString().trim())
                    }
                }
                sb.toString().trim()
            }
            Result.success(translated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Translation failed", e)
            Result.failure(e)
        }
    }

    /**
     * Listens directly to the captured 16kHz PCM audio clip (and optional offline draft)
     * to detect the true spoken language, correct misheard words, and translate concisely.
     */
    suspend fun verifyAndTranslateAudioClip(
        pcmBytes: ByteArray,
        voskDraft: String?,
        sourceLangHint: String,
        targetLangCode: String,
        bilingualEnabled: Boolean
    ): Result<CloudAudioCaptionResult> {
        if (pcmBytes.isEmpty()) {
            return Result.success(
                CloudAudioCaptionResult("", null, targetLangCode, SoundCueType.SILENCE)
            )
        }

        val wavBytes = wrapPcm16kMonoAsWav(pcmBytes)
        val targetLangName = SupportedLanguages.byCode(targetLangCode).displayNameVi
        val hintNote = if (sourceLangHint == AUTO_DETECT_LANGUAGE_CODE) {
            "Auto-detect the actual spoken language directly from the audio."
        } else {
            val expected = SupportedLanguages.byCode(sourceLangHint).displayNameVi
            "Expected spoken language is $expected, but trust the audio if a different language is actually being spoken."
        }

        val draftNote = if (!voskDraft.isNullOrBlank()) {
            "An offline speech model produced this rough draft (WARNING: it may be complete gibberish if the wrong language pack was loaded — ignore the draft whenever it contradicts the audio): \"$voskDraft\"."
        } else {
            ""
        }

        val instruction = buildString {
            append("You are an ultra-accurate live captioning engine for deaf and hard-of-hearing users. ")
            append(hintNote).append(' ')
            append(draftNote).append(' ')
            append("1. Set `detectedLanguage` to the 2-letter ISO 639-1 code of the language spoken in the audio (e.g. en, vi, ja, ko, zh, fr, es, de). ")
            append("2. Set `correctedOriginal` to the exact verbatim words spoken in the audio with clean punctuation. Never invent words or output gibberish. ")
            if (bilingualEnabled) {
                append("3. If `detectedLanguage` differs from `$targetLangCode`, translate `correctedOriginal` naturally and concisely into $targetLangName (`$targetLangCode`) in `translation`. If `detectedLanguage` IS `$targetLangCode`, set `translation` to empty string. ")
            } else {
                append("3. Set `translation` to empty string. ")
            }
            append("4. Classify `soundCue` as SPEECH, MUSIC, LOUD_ALERT, or SILENCE.")
        }

        val prompt = content {
            inlineData(wavBytes, "audio/wav")
            text(instruction)
        }

        return try {
            val rawJson = runWithFallback(primaryAudioModel, fallbackAudioModel) { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Mô hình AI trả về dữ liệu rỗng"))
            }
            val json = JSONObject(stripCodeFence(rawJson))
            val detected = LanguageCodes.normalize(
                raw = json.optString("detectedLanguage", sourceLangHint),
                fallback = sourceLangHint.takeIf { LanguageCodes.isSupported(it) } ?: "en"
            )
            val transcript = json.optString("correctedOriginal", "").trim()
            val translation = json.optString("translation", "").trim()
                .takeIf { it.isNotBlank() && detected != targetLangCode }
            val cue = runCatching {
                SoundCueType.valueOf(json.optString("soundCue", "SPEECH"))
            }.getOrDefault(SoundCueType.SPEECH)

            Result.success(
                CloudAudioCaptionResult(
                    originalText = transcript,
                    translatedText = translation,
                    detectedLanguageCode = detected,
                    soundCue = cue
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Audio verification & translation failed", e)
            Result.failure(e)
        }
    }

    /**
     * Models occasionally wrap JSON in a markdown fence even when `responseMimeType` is set; without
     * this a single ``` prefix failed the whole segment.
     */
    private fun stripCodeFence(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```")
            // Drop an optional language tag on the opening fence line.
            text = text.removePrefix("json").removePrefix("JSON")
            text = text.trimStart()
            if (text.endsWith("```")) text = text.removeSuffix("```")
        }
        return text.trim()
    }

    private fun wrapPcm16kMonoAsWav(pcmData: ByteArray): ByteArray {
        val sampleRate = 16000
        val channels = 1
        val bitsPerSample = 16
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val dataSize = pcmData.size
        val chunkSize = 36 + dataSize

        val out = ByteArrayOutputStream(44 + dataSize)
        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun writeIntLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }
        fun writeShortLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }

        writeAscii("RIFF")
        writeIntLE(chunkSize)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLE(16)
        writeShortLE(1)
        writeShortLE(channels)
        writeIntLE(sampleRate)
        writeIntLE(byteRate)
        writeShortLE(channels * bitsPerSample / 8)
        writeShortLE(bitsPerSample)
        writeAscii("data")
        writeIntLE(dataSize)
        out.write(pcmData)
        return out.toByteArray()
    }
}
