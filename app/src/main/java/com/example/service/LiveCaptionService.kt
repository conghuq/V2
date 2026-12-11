package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ai.GeminiCaptionTranslator
import com.example.asr.OnDeviceSpeechFallback
import com.example.asr.VoskModelManager
import com.example.asr.VoskStreamingEngine
import com.example.audio.AudioAnalyzer
import com.example.audio.AudioResampler
import com.example.audio.HybridMixer
import com.example.audio.PcmRollingBuffer
import com.example.data.CaptionEntryEntity
import com.example.data.CaptionHistoryDatabase
import com.example.data.CaptionHistoryRepository
import com.example.data.PreferencesRepository
import com.example.model.AUTO_DETECT_LANGUAGE_CODE
import com.example.model.AudioSourceMode
import com.example.model.LanguageCodes
import com.example.model.CaptionPreferences
import com.example.model.CaptionSegment
import com.example.model.RecognitionEngineMode
import com.example.model.SoundCueType
import com.example.model.SupportedLanguages
import com.example.overlay.FloatingCaptionOverlay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

private const val TAG = "LiveCaptionService"
private const val CHANNEL_ID = "echocap_live_caption_channel"
private const val NOTIFICATION_ID = 4041
private const val TARGET_SAMPLE_RATE = 16000
private const val CHUNK_MS = 60
private const val ROLLING_BUFFER_SECONDS = 5

/** AudioRecord.read() error codes (AudioRecord.ERROR_*), which are returned instead of thrown. */
private const val AUDIO_ERROR_DEAD_OBJECT = -6
private const val AUDIO_ERROR_INVALID_OPERATION = -3
private const val MAX_CONSECUTIVE_READ_ERRORS = 10

/** At most this many Gemini verification requests may be queued; beyond that clips are dropped. */
private const val MAX_PENDING_AI_REQUESTS = 3

private data class AudioRecordHolder(
    val record: AudioRecord,
    val sampleRate: Int,
    val channelCount: Int
) {
    val chunkBytes: Int
        get() = ((sampleRate.toLong() * CHUNK_MS) / 1000L).toInt() * 2 * channelCount
}

private data class TaggedPcmFrame(
    val isSystemStream: Boolean,
    val bytes: ByteArray
)

class LiveCaptionService : Service() {

    companion object {
        const val ACTION_START = "com.example.action.START_CAPTION"
        const val ACTION_STOP = "com.example.action.STOP_CAPTION"
        const val ACTION_TOGGLE_PAUSE = "com.example.action.TOGGLE_PAUSE"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_SOURCE_MODE = "extra_source_mode"

        fun createStartIntent(
            context: Context,
            sourceMode: AudioSourceMode,
            resultCode: Int = Activity.RESULT_CANCELED,
            resultData: Intent? = null
        ): Intent = Intent(context, LiveCaptionService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_SOURCE_MODE, sourceMode.name)
            putExtra(EXTRA_RESULT_CODE, resultCode)
            if (resultData != null) {
                putExtra(EXTRA_RESULT_DATA, resultData)
            }
        }

        fun createStopIntent(context: Context): Intent =
            Intent(context, LiveCaptionService::class.java).apply { action = ACTION_STOP }

        fun createTogglePauseIntent(context: Context): Intent =
            Intent(context, LiveCaptionService::class.java).apply { action = ACTION_TOGGLE_PAUSE }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var preferencesRepo: PreferencesRepository
    private lateinit var historyRepo: CaptionHistoryRepository
    private lateinit var modelManager: VoskModelManager
    private val voskEngine = VoskStreamingEngine()
    private val geminiTranslator = GeminiCaptionTranslator()
    private val audioAnalyzer = AudioAnalyzer()
    private val rollingBuffer =
        PcmRollingBuffer(capacityBytes = TARGET_SAMPLE_RATE * 2 * ROLLING_BUFFER_SECONDS)

    private val currentPrefs = MutableStateFlow(CaptionPreferences())
    private var overlay: FloatingCaptionOverlay? = null
    private var mediaProjection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var producerJobs: MutableList<Job> = mutableListOf()
    private var mixerJob: Job? = null
    private var consumerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    /**
     * Bounded concurrency for cloud verification: without this every utterance (or every 420 ms
     * pause) launched its own request, so a burst of speech could have dozens of 10-18 s calls in
     * flight, burning Firebase quota and rewriting segments out of order.
     */
    private val aiSemaphore = Semaphore(permits = 2)
    private val aiPendingCount = java.util.concurrent.atomic.AtomicInteger(0)
    private var speechFallback: OnDeviceSpeechFallback? = null
    private var sessionId: String = UUID.randomUUID().toString()

    private val pendingHotSwapLang = AtomicReference<String?>(null)

    @Volatile
    private var isPaused = false

    @Volatile
    private var languageConfirmed = false

    override fun onCreate() {
        super.onCreate()
        preferencesRepo = PreferencesRepository(applicationContext)
        historyRepo = CaptionHistoryRepository(
            CaptionHistoryDatabase.getInstance(applicationContext).captionEntryDao()
        )
        modelManager = VoskModelManager(applicationContext)
        createNotificationChannel()

        serviceScope.launch {
            preferencesRepo.preferences.collect { prefs ->
                currentPrefs.value = prefs
            }
        }

        overlay = FloatingCaptionOverlay(
            context = applicationContext,
            preferencesFlow = currentPrefs,
            onTogglePause = { togglePause() },
            onStopRequested = { stopSelfSafely() }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A null intent means the system is recreating the service after a process kill. A
        // MediaProjection consent grant cannot be replayed (and Android 14+ requires fresh consent
        // for every capture), so resurrecting the session would only produce a permanent error
        // notification. Shut down instead of pretending to run.
        if (intent == null) {
            Log.i(TAG, "Service recreated without an intent; stopping because capture cannot resume")
            stopSelfSafely()
            return START_NOT_STICKY
        }
        when (intent.action) {
            ACTION_STOP -> {
                stopSelfSafely()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_PAUSE -> {
                togglePause()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val sourceName = intent.getStringExtra(EXTRA_SOURCE_MODE)
                val sourceMode = sourceName?.let {
                    runCatching { AudioSourceMode.valueOf(it) }.getOrNull()
                } ?: currentPrefs.value.audioSourceMode

                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                startForegroundWithTypes(sourceMode)
                startSession(sourceMode, resultCode, resultData)
            }
            else -> {
                Log.w(TAG, "Ignoring unknown action: ${intent.action}")
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithTypes(sourceMode: AudioSourceMode) {
        val notification = buildNotification(sourceMode, paused = false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val fgsTypes = when (sourceMode) {
                AudioSourceMode.SYSTEM_AUDIO -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                AudioSourceMode.MICROPHONE -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                AudioSourceMode.HYBRID_BOTH ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(NOTIFICATION_ID, notification, fgsTypes)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startSession(
        sourceMode: AudioSourceMode,
        resultCode: Int,
        resultData: Intent?
    ) {
        stopCapturePipeline()
        sessionId = UUID.randomUUID().toString()
        isPaused = false
        pendingHotSwapLang.set(null)
        rollingBuffer.clear()
        CaptionSessionBus.clearPartial()

        val hasRecordPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasRecordPerm) {
            CaptionSessionBus.setError(getString(R.string.error_missing_record_audio))
            stopSelfSafely()
            return
        }

        // Overlay attach/detach is marshalled to the main thread inside FloatingCaptionOverlay, so
        // this is safe even when startSession() is reached from a background coroutine.
        overlay?.show()
        acquireWakeLock()

        serviceScope.launch(Dispatchers.IO) {
            // Transcripts are conversation records; keep them, but not forever.
            runCatching { historyRepo.pruneOldEntries() }
        }

        serviceScope.launch {
            val prefs = preferencesRepo.preferences.first()
            currentPrefs.value = prefs
            modelManager.refreshInstalledModels()

            if (sourceMode != AudioSourceMode.MICROPHONE) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    CaptionSessionBus.setError(getString(R.string.error_system_audio_needs_android10))
                    startSession(AudioSourceMode.MICROPHONE, Activity.RESULT_CANCELED, null)
                    return@launch
                }
                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    CaptionSessionBus.setError(getString(R.string.error_projection_denied))
                    stopSelfSafely()
                    return@launch
                }

                val projectionManager =
                    getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val projection = projectionManager.getMediaProjection(resultCode, resultData)
                if (projection == null) {
                    CaptionSessionBus.setError(getString(R.string.error_projection_init_failed))
                    stopSelfSafely()
                    return@launch
                }
                val callback = object : MediaProjection.Callback() {
                    override fun onStop() {
                        Log.i(TAG, "MediaProjection stopped by system")
                        stopSelfSafely()
                    }
                }
                projection.registerCallback(callback, Handler(Looper.getMainLooper()))
                projectionCallback = callback
                mediaProjection = projection
            }

            val isAuto = prefs.sourceLanguageCode == AUTO_DETECT_LANGUAGE_CODE
            languageConfirmed = !isAuto

            // Pick initial offline Vosk language if available
            val initialVoskLang: String? = when {
                prefs.engineMode == RecognitionEngineMode.CLOUD_MULTILINGUAL_AI -> null
                !isAuto -> prefs.sourceLanguageCode.takeIf { modelManager.isModelInstalled(it) }
                else -> {
                    val installed = modelManager.installedLanguages.value
                    when {
                        installed.contains("en") -> "en"
                        installed.contains("vi") -> "vi"
                        else -> installed.firstOrNull()
                    }
                }
            }

            val initialModelDir = initialVoskLang?.let { modelManager.getModelDirectory(it) }
            val useVoskInitially = initialModelDir != null && voskEngine.initialize(initialModelDir)

            val engineLabel = buildEngineLabel(
                prefs = prefs,
                useVosk = useVoskInitially,
                activeLang = initialVoskLang
            )

            CaptionSessionBus.setStarting(sourceMode, engineLabel)

            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val mediaVolumeZero = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0

            if (!useVoskInitially && sourceMode == AudioSourceMode.MICROPHONE &&
                prefs.engineMode == RecognitionEngineMode.OFFLINE_VOSK_ONLY
            ) {
                CaptionSessionBus.setRunning("On-Device SpeechRecognizer", mediaVolumeZero)
                CaptionSessionBus.setAiNotice(getString(R.string.notice_device_recognizer))
                startMicSpeechFallback(prefs)
            } else {
                CaptionSessionBus.setRunning(engineLabel, mediaVolumeZero)
                if (!isAuto && !useVoskInitially && prefs.engineMode != RecognitionEngineMode.CLOUD_MULTILINGUAL_AI) {
                    val missingModelName = SupportedLanguages.byCode(prefs.sourceLanguageCode).displayNameVi
                    CaptionSessionBus.setAiNotice(getString(R.string.notice_missing_model, missingModelName))
                }
                startDualThreadAudioPipeline(
                    sourceMode = sourceMode,
                    initialVoskActive = useVoskInitially,
                    initialVoskLang = initialVoskLang
                )
            }
        }
    }

    private fun buildEngineLabel(
        prefs: CaptionPreferences,
        useVosk: Boolean,
        activeLang: String?
    ): String {
        return when {
            useVosk && prefs.engineMode == RecognitionEngineMode.HYBRID_OFFLINE_PLUS_AI ->
                "Offline+AI (${activeLang?.uppercase() ?: "AUTO"})"
            useVosk ->
                "Offline (${activeLang?.uppercase() ?: "VOSK"})"
            else ->
                "AI Đa ngôn ngữ"
        }
    }

    private fun startMicSpeechFallback(prefs: CaptionPreferences) {
        val langCode = if (prefs.sourceLanguageCode == AUTO_DETECT_LANGUAGE_CODE) "vi" else prefs.sourceLanguageCode
        val lang = SupportedLanguages.byCode(langCode)
        val fallback = OnDeviceSpeechFallback(
            context = applicationContext,
            onPartial = { partial ->
                if (!isPaused) {
                    CaptionSessionBus.updatePartial(partial, 120L)
                }
            },
            onFinal = { finalText ->
                if (!isPaused) {
                    val segId = CaptionSessionBus.nextSegmentId()
                    CaptionSessionBus.commitSegment(
                        CaptionSegment(
                            id = segId,
                            originalText = finalText,
                            sourceLanguage = lang.code,
                            targetLanguage = if (prefs.bilingualEnabled) prefs.targetLanguageCode else null,
                            soundCue = SoundCueType.SPEECH,
                            latencyMs = 130L
                        )
                    )
                }
            },
            onRmsDb = { rmsDb ->
                if (!isPaused) {
                    val norm = ((rmsDb + 2f) / 12f).coerceIn(0.08f, 1f)
                    CaptionSessionBus.updateAudioMetrics(
                        levelDb = (rmsDb * 4f - 50f).coerceIn(-60f, 0f),
                        bars = listOf(norm * 0.7f, norm * 0.9f, norm, norm * 0.85f, norm * 0.65f),
                        soundCue = if (norm > 0.25f) SoundCueType.SPEECH else SoundCueType.SILENCE,
                        loudAlert = false
                    )
                }
            },
            onStatusError = { msg -> CaptionSessionBus.setError(msg) }
        )
        speechFallback = fallback
        fallback.start(lang.bcp47)
    }

    /**
     * Decouples hardware AudioRecord reads (Producer on IO) from Vosk/AI decoding (Consumer on Default)
     * so AudioRecord ring buffers never overflow or drop spoken frames.
     */
    @SuppressLint("MissingPermission")
    private fun startDualThreadAudioPipeline(
        sourceMode: AudioSourceMode,
        initialVoskActive: Boolean,
        initialVoskLang: String?
    ) {
        val pcmChannel = Channel<ByteArray>(
            capacity = 64,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
        // Raw per-stream frames straight from the hardware producers.
        val framesChannel = Channel<TaggedPcmFrame>(
            capacity = 32,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
        val isHybrid = sourceMode == AudioSourceMode.HYBRID_BOTH

        // 1. One producer per hardware stream. Each blocks only on its own AudioRecord, so hybrid
        //    mode no longer reads two devices back-to-back (which took 2x the audio period and made
        //    both ring buffers overflow forever).
        if (sourceMode == AudioSourceMode.SYSTEM_AUDIO || isHybrid) {
            producerJobs += serviceScope.launch(Dispatchers.IO) {
                runAudioProducer(
                    isSystemStream = true,
                    framesChannel = framesChannel,
                    initErrorRes = R.string.error_playback_capture_init
                )
            }
        }
        if (sourceMode == AudioSourceMode.MICROPHONE || isHybrid) {
            producerJobs += serviceScope.launch(Dispatchers.IO) {
                runAudioProducer(
                    isSystemStream = false,
                    framesChannel = framesChannel,
                    initErrorRes = R.string.error_audio_record_failed
                )
            }
        }

        // 2. Mixer + analyser. Pairs the two streams sample-accurately in hybrid mode, then feeds
        //    waveform metrics, the rolling audio buffer and the decoder.
        mixerJob = serviceScope.launch(Dispatchers.Default) {
            val mixer = HybridMixer()
            try {
                for (frame in framesChannel) {
                    val chunks = if (isHybrid) {
                        if (frame.isSystemStream) mixer.pushSystem(frame.bytes)
                        else mixer.pushMic(frame.bytes)
                    } else {
                        listOf(frame.bytes)
                    }
                    for (chunk in chunks) {
                        publishAudioChunk(chunk, pcmChannel)
                    }
                }
            } finally {
                if (isHybrid) {
                    mixer.flush().forEach { publishAudioChunk(it, pcmChannel) }
                }
                pcmChannel.close()
            }
        }

        // 2. Dedicated Decoder Consumer (Vosk Streaming + Language Hot-Swap + AI Verification)
        consumerJob = serviceScope.launch(Dispatchers.Default) {
            var voskActive = initialVoskActive
            var activeVoskLang = initialVoskLang
            val chunkStream = ByteArrayOutputStream()
            var voicedChunkMs = 0L
            var silenceStreakMs = 0L
            var hasVoicedInCurrentWindow = false
            var lastProbeMs = 0L

            for (pcmChunk in pcmChannel) {
                if (!isActive) break
                val prefs = currentPrefs.value

                // Apply thread-safe Vosk model hot-swap if AI detected a different spoken language
                val swapTarget = pendingHotSwapLang.getAndSet(null)
                if (swapTarget != null && swapTarget != activeVoskLang) {
                    CaptionSessionBus.clearPartial()
                    val newModelDir = if (prefs.engineMode != RecognitionEngineMode.CLOUD_MULTILINGUAL_AI) {
                        modelManager.getModelDirectory(swapTarget)
                    } else null

                    if (newModelDir != null && voskEngine.initialize(newModelDir)) {
                        voskActive = true
                        activeVoskLang = swapTarget
                        val label = buildEngineLabel(prefs, useVosk = true, activeLang = swapTarget)
                        CaptionSessionBus.updateEngineAndLanguage(label, swapTarget)
                        CaptionSessionBus.setAiNotice(null)
                    } else {
                        voskEngine.release()
                        voskActive = false
                        activeVoskLang = swapTarget
                        val label = buildEngineLabel(prefs, useVosk = false, activeLang = swapTarget)
                        CaptionSessionBus.updateEngineAndLanguage(label, swapTarget)
                        val detectedName = SupportedLanguages.byCode(swapTarget).displayNameVi
                        CaptionSessionBus.setAiNotice(
                            getString(R.string.notice_switched_to_ai, detectedName)
                        )
                    }
                    chunkStream.reset()
                    voicedChunkMs = 0L
                    silenceStreakMs = 0L
                    hasVoicedInCurrentWindow = false
                }

                val currentCue = CaptionSessionBus.state.value.soundCue
                val isVoiced = currentCue != SoundCueType.SILENCE

                if (voskActive) {
                    val output = voskEngine.processAudioFrame(pcmChunk, pcmChunk.size)
                    if (isVoiced) {
                        voicedChunkMs += CHUNK_MS
                    }

                    // Initial auto-detect probe: if auto-detect is on and language isn't confirmed yet,
                    // verify audio after 2.2s of speech so wrong-language Vosk gibberish never lingers.
                    val nowMs = System.currentTimeMillis()
                    if (prefs.sourceLanguageCode == AUTO_DETECT_LANGUAGE_CODE &&
                        !languageConfirmed &&
                        prefs.engineMode == RecognitionEngineMode.HYBRID_OFFLINE_PLUS_AI &&
                        voicedChunkMs >= 2100L &&
                        (nowMs - lastProbeMs) > 2500L
                    ) {
                        lastProbeMs = nowMs
                        voicedChunkMs = 0L
                        val clip = rollingBuffer.snapshotLastMs(2600)
                        val draft = output?.text ?: CaptionSessionBus.state.value.partialText
                        launchAiAudioVerification(
                            pcmClip = clip,
                            voskDraft = draft.takeIf { it.isNotBlank() },
                            existingSegmentId = null,
                            existingDbRowId = -1L,
                            activeVoskLang = activeVoskLang,
                            latencyMs = output?.processingTimeMs ?: 120L
                        )
                    }

                    if (output != null) {
                        if (output.isFinal) {
                            val capturedDuration = voicedChunkMs.toInt().coerceIn(1400, 3800)
                            voicedChunkMs = 0L
                            val audioClip = rollingBuffer.snapshotLastMs(capturedDuration)
                            handleVoskFinalizedUtterance(
                                draftText = output.text,
                                activeVoskLang = activeVoskLang ?: prefs.sourceLanguageCode,
                                latencyMs = output.processingTimeMs,
                                soundCue = currentCue,
                                audioClip = audioClip
                            )
                        } else {
                            // Only display Vosk partials once language matches (or when strictly offline)
                            if (languageConfirmed || prefs.engineMode == RecognitionEngineMode.OFFLINE_VOSK_ONLY) {
                                CaptionSessionBus.updatePartial(output.text, output.processingTimeMs)
                            } else {
                                CaptionSessionBus.updatePartial(
                                    getString(R.string.partial_detecting_language),
                                    output.processingTimeMs
                                )
                            }
                        }
                    }
                } else {
                    // AI Multilingual Audio Chunking with Silence-Aware Endpointing
                    if (isVoiced) {
                        hasVoicedInCurrentWindow = true
                        silenceStreakMs = 0L
                    } else if (hasVoicedInCurrentWindow) {
                        silenceStreakMs += CHUNK_MS
                    }

                    if (hasVoicedInCurrentWindow) {
                        chunkStream.write(pcmChunk)
                        voicedChunkMs += CHUNK_MS

                        val reachedMaxWindow = voicedChunkMs >= 2600L
                        val naturalPauseReached = silenceStreakMs >= 420L && voicedChunkMs >= 900L

                        if (reachedMaxWindow || naturalPauseReached) {
                            val clip = chunkStream.toByteArray()
                            chunkStream.reset()
                            voicedChunkMs = 0L
                            silenceStreakMs = 0L
                            hasVoicedInCurrentWindow = false
                            launchAiAudioVerification(
                                pcmClip = clip,
                                voskDraft = null,
                                existingSegmentId = null,
                                existingDbRowId = -1L,
                                activeVoskLang = activeVoskLang,
                                latencyMs = 0L
                            )
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun runAudioProducer(
        isSystemStream: Boolean,
        framesChannel: Channel<TaggedPcmFrame>,
        initErrorRes: Int
    ) {
        var holder: AudioRecordHolder? = null
        val resampler = AudioResampler()
        try {
            val activeHolder =
                if (isSystemStream) buildSystemAudioRecordHolder() else buildMicAudioRecordHolder()
            holder = activeHolder
            val record = activeHolder.record
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException(getString(initErrorRes))
            }
            record.startRecording()

            val raw = ByteArray(activeHolder.chunkBytes)
            var consecutiveErrors = 0

            while (currentCoroutineContext().isActive) {
                val read = record.read(raw, 0, raw.size)
                if (read > 0) {
                    consecutiveErrors = 0
                    val pcm16k = resampler.process(
                        raw,
                        read,
                        activeHolder.sampleRate,
                        activeHolder.channelCount
                    )
                    if (pcm16k.isNotEmpty()) {
                        framesChannel.trySend(TaggedPcmFrame(isSystemStream, pcm16k))
                    }
                    continue
                }
                when (read) {
                    0 -> delay(5) // no data yet: never busy-spin
                    AUDIO_ERROR_DEAD_OBJECT, AUDIO_ERROR_INVALID_OPERATION -> {
                        // e.g. the playback-capture session ended or the mic was taken by a call.
                        Log.e(TAG, "AudioRecord died (read=$read, system=$isSystemStream)")
                        CaptionSessionBus.setError(getString(R.string.error_audio_device_lost))
                        stopSelfSafely()
                        return
                    }
                    else -> {
                        consecutiveErrors++
                        Log.w(TAG, "AudioRecord read error $read (consecutive=$consecutiveErrors)")
                        if (consecutiveErrors >= MAX_CONSECUTIVE_READ_ERRORS) {
                            CaptionSessionBus.setError(getString(R.string.error_audio_record_failed))
                            stopSelfSafely()
                            return
                        }
                        delay(20)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Log.e(TAG, "Audio capture permission error", e)
            CaptionSessionBus.setError(
                getString(R.string.error_capture_permission, e.localizedMessage ?: "")
            )
            stopSelfSafely()
        } catch (e: Exception) {
            Log.e(TAG, "Audio producer terminated", e)
            CaptionSessionBus.setError(
                getString(R.string.error_capture_loop, e.localizedMessage ?: e::class.java.simpleName)
            )
            stopSelfSafely()
        } finally {
            runCatching { holder?.record?.stop() }
            runCatching { holder?.record?.release() }
        }
    }

    /** Waveform metrics, haptic alert, rolling buffer and decoder hand-off for one 16 kHz chunk. */
    private fun publishAudioChunk(chunk: ByteArray, pcmChannel: Channel<ByteArray>) {
        if (chunk.isEmpty()) return
        if (isPaused) return

        val metrics = audioAnalyzer.analyze(chunk, chunk.size)
        CaptionSessionBus.updateAudioMetrics(
            levelDb = metrics.levelDb,
            bars = metrics.normalizedBars,
            soundCue = metrics.soundCue,
            loudAlert = metrics.isSuddenSpike
        )
        if (metrics.isSuddenSpike && currentPrefs.value.hapticAlertEnabled) {
            triggerHapticAlert()
        }
        rollingBuffer.append(chunk, chunk.size)
        pcmChannel.trySend(chunk)
    }

    private fun handleVoskFinalizedUtterance(
        draftText: String,
        activeVoskLang: String,
        latencyMs: Long,
        soundCue: SoundCueType,
        audioClip: ByteArray
    ) {
        val prefs = currentPrefs.value
        if (prefs.engineMode == RecognitionEngineMode.OFFLINE_VOSK_ONLY) {
            val segId = CaptionSessionBus.nextSegmentId()
            val segment = CaptionSegment(
                id = segId,
                originalText = draftText,
                translatedText = null,
                sourceLanguage = activeVoskLang,
                targetLanguage = null,
                soundCue = soundCue,
                latencyMs = latencyMs
            )
            CaptionSessionBus.commitSegment(segment)
            serviceScope.launch(Dispatchers.IO) { persistSegment(segment) }
            return
        }

        // In Hybrid mode: if language is already confirmed, show Vosk draft immediately for 0-wait UX,
        // then verify & translate directly from the real PCM audio clip to fix any misheard words.
        if (languageConfirmed) {
            val segId = CaptionSessionBus.nextSegmentId()
            // Never persist a "translating..." placeholder: it used to leak into the history
            // database and into exported SRT files whenever the AI call failed or was slow.
            val provisionalSegment = CaptionSegment(
                id = segId,
                originalText = draftText,
                translatedText = null,
                sourceLanguage = activeVoskLang,
                targetLanguage = if (prefs.bilingualEnabled) prefs.targetLanguageCode else null,
                soundCue = soundCue,
                latencyMs = latencyMs
            )
            CaptionSessionBus.commitSegment(provisionalSegment)

            serviceScope.launch(Dispatchers.IO) {
                val dbRowId = persistSegment(provisionalSegment)
                launchAiAudioVerification(
                    pcmClip = audioClip,
                    voskDraft = draftText,
                    existingSegmentId = segId,
                    existingDbRowId = dbRowId,
                    activeVoskLang = activeVoskLang,
                    latencyMs = latencyMs
                )
            }
        } else {
            // Language not yet confirmed in Auto-Detect: let AI hear the clip before committing
            // so wrong-language Vosk syllables are never flashed onto the overlay.
            launchAiAudioVerification(
                pcmClip = audioClip,
                voskDraft = draftText,
                existingSegmentId = null,
                existingDbRowId = -1L,
                activeVoskLang = activeVoskLang,
                latencyMs = latencyMs
            )
        }
    }

    private fun launchAiAudioVerification(
        pcmClip: ByteArray,
        voskDraft: String?,
        existingSegmentId: Long?,
        existingDbRowId: Long,
        activeVoskLang: String?,
        latencyMs: Long
    ) {
        if (pcmClip.isEmpty()) return
        val prefs = currentPrefs.value
        val startedAt = System.currentTimeMillis()

        serviceScope.launch(Dispatchers.IO) {
            // Drop the clip instead of queueing it behind a slow request: a caption that arrives
            // 20 s late is worse than no caption, and unbounded fan-out burned quota.
            if (aiSemaphore.availablePermits == 0 && aiPendingCount.get() >= MAX_PENDING_AI_REQUESTS) {
                Log.w(TAG, "Dropping audio clip: too many AI verifications pending")
                return@launch
            }
            aiPendingCount.incrementAndGet()
            val res = try {
                aiSemaphore.withPermit {
                    geminiTranslator.verifyAndTranslateAudioClip(
                        pcmBytes = pcmClip,
                        voskDraft = voskDraft,
                        sourceLangHint = prefs.sourceLanguageCode,
                        targetLangCode = prefs.targetLanguageCode,
                        bilingualEnabled = prefs.bilingualEnabled
                    )
                }
            } finally {
                aiPendingCount.decrementAndGet()
            }
            res.onSuccess { result ->
                val detected = result.detectedLanguageCode
                // Only trust the language once we actually have words for it.
                if (result.originalText.isNotBlank()) {
                    languageConfirmed = true
                }
                CaptionSessionBus.updateDetectedLanguage(detected)

                if (prefs.sourceLanguageCode == AUTO_DETECT_LANGUAGE_CODE &&
                    detected != activeVoskLang &&
                    LanguageCodes.isSupported(detected)
                ) {
                    pendingHotSwapLang.set(detected)
                }

                val elapsed = if (latencyMs > 0L) latencyMs else (System.currentTimeMillis() - startedAt)
                if (result.originalText.isBlank()) {
                    if (existingSegmentId != null && !voskDraft.isNullOrBlank()) {
                        // Translate draft if audio returned silent/short
                        val tr = if (prefs.bilingualEnabled && detected != prefs.targetLanguageCode) {
                            geminiTranslator.translateLineStreaming(
                                text = voskDraft,
                                sourceLangCode = detected,
                                targetLangCode = prefs.targetLanguageCode,
                                onPartialTranslation = {}
                            ).getOrNull()
                        } else null
                        CaptionSessionBus.updateSegmentWithAiVerification(
                            segmentId = existingSegmentId,
                            correctedOriginal = voskDraft,
                            translatedText = tr,
                            detectedLangCode = detected,
                            soundCue = result.soundCue
                        )
                    }
                    return@onSuccess
                }

                if (existingSegmentId != null &&
                    CaptionSessionBus.state.value.segments.none { it.id == existingSegmentId }
                ) {
                    // Segment already dropped from the rolling 60-line window: do not resurrect it.
                    return@onSuccess
                }

                if (existingSegmentId != null) {
                    CaptionSessionBus.updateSegmentWithAiVerification(
                        segmentId = existingSegmentId,
                        correctedOriginal = result.originalText,
                        translatedText = result.translatedText,
                        detectedLangCode = detected,
                        soundCue = result.soundCue
                    )
                    if (existingDbRowId > 0L) {
                        historyRepo.updateCorrection(
                            id = existingDbRowId,
                            originalText = result.originalText,
                            translatedText = result.translatedText,
                            sourceLanguage = detected,
                            targetLanguage = if (prefs.bilingualEnabled) prefs.targetLanguageCode else null
                        )
                    }
                } else {
                    val newSeg = CaptionSegment(
                        id = CaptionSessionBus.nextSegmentId(),
                        originalText = result.originalText,
                        translatedText = result.translatedText,
                        sourceLanguage = detected,
                        targetLanguage = if (prefs.bilingualEnabled) prefs.targetLanguageCode else null,
                        soundCue = result.soundCue,
                        latencyMs = elapsed,
                        isAiVerified = true
                    )
                    CaptionSessionBus.commitSegment(newSeg)
                    persistSegment(newSeg)
                }
            }.onFailure { err ->
                CaptionSessionBus.setAiNotice(
                    err.localizedMessage ?: getString(R.string.notice_ai_interrupted)
                )
                if (existingSegmentId != null && !voskDraft.isNullOrBlank()) {
                    CaptionSessionBus.updateSegmentTranslation(existingSegmentId, "")
                }
            }
        }
    }

    private suspend fun persistSegment(segment: CaptionSegment): Long {
        if (!currentPrefs.value.saveHistoryEnabled) return -1L
        return runCatching {
            historyRepo.insert(
                CaptionEntryEntity(
                    sessionId = sessionId,
                    originalText = segment.originalText,
                    translatedText = segment.translatedText,
                    sourceLanguage = segment.sourceLanguage,
                    targetLanguage = segment.targetLanguage,
                    soundCueName = segment.soundCue.name,
                    timestampMs = segment.timestampMs
                )
            )
        }.getOrDefault(-1L)
    }

    @SuppressLint("MissingPermission")
    private fun buildSystemAudioRecordHolder(): AudioRecordHolder {
        val projection = mediaProjection
            ?: throw IllegalStateException(getString(R.string.error_projection_missing))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw IllegalStateException("AudioPlaybackCapture yêu cầu Android 10+")
        }
        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .addMatchingUsage(AudioAttributes.USAGE_ASSISTANT)
            .build()

        // Try 16kHz Mono first (lowest overhead), then fallback to 48kHz Stereo if OEM HAL rejects 16kHz
        val candidates = listOf(
            Pair(16000, AudioFormat.CHANNEL_IN_MONO),
            Pair(48000, AudioFormat.CHANNEL_IN_STEREO),
            Pair(48000, AudioFormat.CHANNEL_IN_MONO)
        )
        for ((rate, mask) in candidates) {
            val minBuf = AudioRecord.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) continue
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(rate)
                .setChannelMask(mask)
                .build()
            val record = AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(minBuf * 4)
                .setAudioPlaybackCaptureConfig(config)
                .build()
            if (record.state == AudioRecord.STATE_INITIALIZED) {
                val channels = if (mask == AudioFormat.CHANNEL_IN_STEREO) 2 else 1
                return AudioRecordHolder(record, rate, channels)
            }
            record.release()
        }
        throw IllegalStateException(getString(R.string.error_playback_capture_init))
    }

    @SuppressLint("MissingPermission")
    private fun buildMicAudioRecordHolder(): AudioRecordHolder {
        val minBuf = AudioRecord.getMinBufferSize(
            TARGET_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            TARGET_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 4
        )
        return AudioRecordHolder(record, TARGET_SAMPLE_RATE, 1)
    }

    private fun triggerHapticAlert() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(
                    VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(90L)
                }
            }
        }
    }

    private fun togglePause() {
        isPaused = !isPaused
        CaptionSessionBus.setPaused(isPaused)
        // Updating the existing notification requires POST_NOTIFICATIONS on Android 13+; without the
        // check this throws SecurityException on some OEM builds (and is a lint error).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(CaptionSessionBus.state.value.activeSource, isPaused))
    }

    private fun stopCapturePipeline() {
        producerJobs.forEach { it.cancel() }
        producerJobs.clear()
        mixerJob?.cancel()
        mixerJob = null
        consumerJob?.cancel()
        consumerJob = null
        speechFallback?.stop()
        speechFallback = null
        voskEngine.release()
        rollingBuffer.clear()
        releaseWakeLock()
        projectionCallback?.let { cb ->
            runCatching { mediaProjection?.unregisterCallback(cb) }
        }
        projectionCallback = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }

    /**
     * Keeps the CPU (not the screen) alive while captioning. Without it the app is suspended once
     * the display sleeps, which is exactly what happens when a video is watched in bed.
     */
    private fun acquireWakeLock() {
        if (wakeLock != null) return
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "EchoCap::LiveCaption").apply {
                setReferenceCounted(false)
                acquire(60L * 60L * 1000L)
            }
        }.onFailure { Log.w(TAG, "Could not acquire wake lock", it) }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    private fun stopSelfSafely() {
        stopCapturePipeline()
        overlay?.dismiss()
        CaptionSessionBus.setStopped()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopCapturePipeline()
        releaseWakeLock()
        overlay?.dismiss()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(sourceMode: AudioSourceMode, paused: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pauseIntent = PendingIntent.getService(
            this,
            1,
            createTogglePauseIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            createStopIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = if (sourceMode == AudioSourceMode.MICROPHONE) {
            getString(R.string.notification_text_mic)
        } else {
            getString(R.string.notification_text_system)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title_running))
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_stat_caption)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(
                0,
                if (paused) getString(R.string.notification_action_resume)
                else getString(R.string.notification_action_pause),
                pauseIntent
            )
            .addAction(0, getString(R.string.notification_action_stop), stopIntent)
            .build()
    }
}
