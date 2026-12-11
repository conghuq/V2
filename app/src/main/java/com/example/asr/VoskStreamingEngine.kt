package com.example.asr

import android.util.Log
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

private const val TAG = "VoskStreamingEngine"

data class VoskRecognitionOutput(
    val text: String,
    val isFinal: Boolean,
    val processingTimeMs: Long
)

/**
 * Low-latency streaming offline speech recognizer backed by Vosk native Kaldi engine.
 * Expects 16kHz, 16-bit signed PCM mono audio frames.
 */
class VoskStreamingEngine {
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var lastPartialText: String = ""
    private var activeModelPath: String? = null

    @Synchronized
    fun initialize(modelDir: File): Boolean {
        return try {
            if (activeModelPath == modelDir.absolutePath && model != null && recognizer != null) {
                return true
            }
            release()
            val loadedModel = Model(modelDir.absolutePath)
            val loadedRecognizer = Recognizer(loadedModel, 16000.0f)
            loadedRecognizer.setWords(false)
            model = loadedModel
            recognizer = loadedRecognizer
            activeModelPath = modelDir.absolutePath
            lastPartialText = ""
            true
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to initialize Vosk model at ${modelDir.absolutePath}", e)
            release()
            false
        }
    }

    @Synchronized
    fun processAudioFrame(pcmBytes: ByteArray, length: Int): VoskRecognitionOutput? {
        val rec = recognizer ?: return null
        if (length <= 0) return null

        val startNs = System.nanoTime()
        return try {
            val isUtteranceDone = rec.acceptWaveForm(pcmBytes, length)
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

            if (isUtteranceDone) {
                val finalText = parseJsonField(rec.result, "text")
                lastPartialText = ""
                if (finalText.isNotBlank()) {
                    VoskRecognitionOutput(
                        text = finalText,
                        isFinal = true,
                        processingTimeMs = elapsedMs
                    )
                } else {
                    null
                }
            } else {
                val partialText = parseJsonField(rec.partialResult, "partial")
                if (partialText.isNotBlank() && partialText != lastPartialText) {
                    lastPartialText = partialText
                    VoskRecognitionOutput(
                        text = partialText,
                        isFinal = false,
                        processingTimeMs = elapsedMs
                    )
                } else {
                    null
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Error during Vosk frame recognition", e)
            null
        }
    }

    @Synchronized
    fun flushFinal(): String {
        val rec = recognizer ?: return ""
        return try {
            lastPartialText = ""
            parseJsonField(rec.finalResult, "text")
        } catch (e: Throwable) {
            Log.e(TAG, "Error flushing Vosk final result", e)
            ""
        }
    }

    @Synchronized
    fun release() {
        try {
            recognizer?.close()
        } catch (e: Throwable) {
            Log.w(TAG, "Error closing Vosk recognizer", e)
        }
        try {
            model?.close()
        } catch (e: Throwable) {
            Log.w(TAG, "Error closing Vosk model", e)
        }
        recognizer = null
        model = null
        activeModelPath = null
        lastPartialText = ""
    }

    private fun parseJsonField(jsonString: String?, key: String): String {
        if (jsonString.isNullOrBlank()) return ""
        return try {
            JSONObject(jsonString).optString(key, "").trim()
        } catch (_: Exception) {
            ""
        }
    }
}
