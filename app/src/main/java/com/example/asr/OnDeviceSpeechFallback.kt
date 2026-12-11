package com.example.asr

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

private const val TAG = "OnDeviceSpeechFallback"

/** Restarting forever without telling the user is worse than stopping with a message. */
private const val MAX_CONSECUTIVE_ERRORS = 5

/**
 * Fallback continuous on-device speech recognizer for Microphone mode when no Vosk language
 * pack has been downloaded yet. Must run on the Main Looper.
 */
class OnDeviceSpeechFallback(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onRmsDb: (Float) -> Unit = {},
    private val onStatusError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null

    /** Written from the service thread, read on the main looper. */
    @Volatile
    private var isActive = false
    private var activeBcp47 = "vi-VN"
    private var consecutiveErrors = 0

    fun start(languageBcp47: String) {
        activeBcp47 = languageBcp47
        isActive = true
        mainHandler.post {
            startInternal()
        }
    }

    fun stop() {
        isActive = false
        mainHandler.post {
            runCatching {
                speechRecognizer?.stopListening()
                speechRecognizer?.destroy()
            }
            speechRecognizer = null
        }
    }

    private fun startInternal() {
        if (!isActive) return
        runCatching {
            speechRecognizer?.destroy()
            val recognizer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else if (SpeechRecognizer.isRecognitionAvailable(context)) {
                SpeechRecognizer.createSpeechRecognizer(context)
            } else {
                onStatusError("Thiết bị chưa hỗ trợ SpeechRecognizer, vui lòng tải gói Vosk offline.")
                return
            }

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
                    onRmsDb(rmsdB)
                }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    if (!isActive) return
                    consecutiveErrors++
                    if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
                        Log.w(TAG, "SpeechRecognizer failed $consecutiveErrors times (last=$error); stopping")
                        isActive = false
                        onStatusError(
                            "Thiết bị không nhận diện được giọng nói (mã lỗi $error). Vui lòng tải gói Vosk offline."
                        )
                        return
                    }
                    val delayMs = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 500L else 250L
                    mainHandler.postDelayed({ listenNext() }, delayMs)
                }

                override fun onResults(results: Bundle?) {
                    consecutiveErrors = 0
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (text.isNotBlank()) {
                        onFinal(text)
                    }
                    if (isActive) {
                        mainHandler.postDelayed({ listenNext() }, 120L)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (text.isNotBlank()) {
                        onPartial(text)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            speechRecognizer = recognizer
            listenNext()
        }.onFailure { e ->
            Log.e(TAG, "Failed to start SpeechRecognizer fallback", e)
            onStatusError(e.localizedMessage ?: "Không thể khởi chạy nhận diện giọng nói thiết bị")
        }
    }

    private fun listenNext() {
        if (!isActive) return
        val recognizer = speechRecognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeBcp47)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching {
            recognizer.startListening(intent)
        }.onFailure { e ->
            Log.w(TAG, "listenNext retry failed", e)
        }
    }
}
