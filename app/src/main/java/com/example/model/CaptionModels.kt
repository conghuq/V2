package com.example.model

const val AUTO_DETECT_LANGUAGE_CODE = "auto"

enum class AudioSourceMode(val labelVi: String, val shortLabel: String) {
    SYSTEM_AUDIO("Âm thanh hệ thống (Video/Web/Nhạc)", "Hệ thống"),
    MICROPHONE("Micro môi trường (Hội thoại)", "Micro"),
    HYBRID_BOTH("Kết hợp Hệ thống + Micro", "Kết hợp")
}

enum class RecognitionEngineMode(val labelVi: String, val descriptionVi: String) {
    HYBRID_OFFLINE_PLUS_AI(
        "Offline Vosk + AI Sửa lỗi & Song ngữ",
        "Nhận diện siêu nhanh trên máy, tự động phát hiện ngôn ngữ & đối chiếu âm thanh thật bằng AI"
    ),
    OFFLINE_VOSK_ONLY(
        "100% Offline (Độ trễ thấp nhất)",
        "Chạy hoàn toàn trên CPU thiết bị, không cần mạng Internet"
    ),
    CLOUD_MULTILINGUAL_AI(
        "AI Đa ngôn ngữ (Không cần tải gói)",
        "Gửi đoạn âm thanh ngắn qua Firebase AI để tự nhận diện ngôn ngữ & dịch tức thì"
    )
}

enum class SoundCueType(val badgeLabelVi: String) {
    SPEECH("Giọng nói"),
    MUSIC("Nhạc"),
    LOUD_ALERT("Âm thanh lớn"),
    SILENCE("Yên tĩnh")
}

data class CaptionLanguage(
    val code: String,
    val bcp47: String,
    val displayNameVi: String,
    val nativeName: String,
    val voskModelId: String,
    val voskDownloadUrl: String,
    val approxSizeMb: Int
)

object SupportedLanguages {
    val all: List<CaptionLanguage> = listOf(
        CaptionLanguage(
            code = "vi",
            bcp47 = "vi-VN",
            displayNameVi = "Tiếng Việt",
            nativeName = "Tiếng Việt",
            voskModelId = "vosk-model-small-vn-0.4",
            voskDownloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-vn-0.4.zip",
            approxSizeMb = 32
        ),
        CaptionLanguage(
            code = "en",
            bcp47 = "en-US",
            displayNameVi = "Tiếng Anh",
            nativeName = "English",
            voskModelId = "vosk-model-small-en-us-0.15",
            voskDownloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
            approxSizeMb = 40
        ),
        CaptionLanguage(
            code = "ja",
            bcp47 = "ja-JP",
            displayNameVi = "Tiếng Nhật",
            nativeName = "日本語",
            voskModelId = "vosk-model-small-ja-0.22",
            voskDownloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-ja-0.22.zip",
            approxSizeMb = 48
        ),
        CaptionLanguage(
            code = "ko",
            bcp47 = "ko-KR",
            displayNameVi = "Tiếng Hàn",
            nativeName = "한국어",
            voskModelId = "vosk-model-small-ko-0.22",
            voskDownloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-ko-0.22.zip",
            approxSizeMb = 82
        ),
        CaptionLanguage(
            code = "zh",
            bcp47 = "zh-CN",
            displayNameVi = "Tiếng Trung",
            nativeName = "中文",
            voskModelId = "vosk-model-small-cn-0.22",
            voskDownloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip",
            approxSizeMb = 42
        ),
        CaptionLanguage(
            code = "fr",
            bcp47 = "fr-FR",
            displayNameVi = "Tiếng Pháp",
            nativeName = "Français",
            voskModelId = "vosk-model-small-fr-0.22",
            voskDownloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-fr-0.22.zip",
            approxSizeMb = 41
        ),
        CaptionLanguage(
            code = "es",
            bcp47 = "es-ES",
            displayNameVi = "Tiếng Tây Ban Nha",
            nativeName = "Español",
            voskModelId = "vosk-model-small-es-0.42",
            voskDownloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip",
            approxSizeMb = 39
        ),
        CaptionLanguage(
            code = "de",
            bcp47 = "de-DE",
            displayNameVi = "Tiếng Đức",
            nativeName = "Deutsch",
            voskModelId = "vosk-model-small-de-0.15",
            voskDownloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-de-0.15.zip",
            approxSizeMb = 45
        )
    )

    /**
     * Strict lookup: `null` for anything we do not actually ship, so callers cannot silently fall
     * back to Vietnamese (the old behaviour) and load the wrong speech model.
     */
    fun byCodeOrNull(code: String?): CaptionLanguage? {
        val normalized = code?.trim()?.lowercase() ?: return null
        return all.firstOrNull { it.code == normalized }
    }

    /**
     * Display-only lookup: unknown codes become Vietnamese so the UI always has a label. Never use
     * this to decide which model to load — use [byCodeOrNull].
     */
    fun byCode(code: String): CaptionLanguage = byCodeOrNull(code) ?: all.first()

    fun displayLabel(code: String): String =
        if (code == AUTO_DETECT_LANGUAGE_CODE) "Tự động" else byCode(code).displayNameVi
}

data class CaptionSegment(
    val id: Long,
    val originalText: String,
    val translatedText: String? = null,
    val sourceLanguage: String,
    val targetLanguage: String? = null,
    val soundCue: SoundCueType = SoundCueType.SPEECH,
    val timestampMs: Long = System.currentTimeMillis(),
    val latencyMs: Long = 0L,
    val isFinal: Boolean = true,
    val isAiVerified: Boolean = false
)

data class CaptionPreferences(
    val sourceLanguageCode: String = AUTO_DETECT_LANGUAGE_CODE,
    val targetLanguageCode: String = "vi",
    val bilingualEnabled: Boolean = true,
    val audioSourceMode: AudioSourceMode = AudioSourceMode.SYSTEM_AUDIO,
    val engineMode: RecognitionEngineMode = RecognitionEngineMode.HYBRID_OFFLINE_PLUS_AI,
    val fontSizeSp: Float = 18f,
    val overlayOpacity: Float = 0.96f,
    val hapticAlertEnabled: Boolean = true,
    val flashAlertEnabled: Boolean = true,
    val saveHistoryEnabled: Boolean = true,
    val darkTheme: Boolean = true
)

sealed interface ModelDownloadState {
    data object Idle : ModelDownloadState
    data class Downloading(val languageCode: String, val progressPercent: Int) : ModelDownloadState
    data class Extracting(val languageCode: String) : ModelDownloadState
    data class Ready(val languageCode: String) : ModelDownloadState
    data class Failed(val languageCode: String, val message: String) : ModelDownloadState
}

enum class CaptureStatus {
    IDLE,
    STARTING,
    RUNNING,
    PAUSED,
    ERROR
}

data class CaptionSessionState(
    val status: CaptureStatus = CaptureStatus.IDLE,
    val activeSource: AudioSourceMode = AudioSourceMode.SYSTEM_AUDIO,
    val activeEngineLabel: String = "Offline + AI",
    val detectedSourceLanguage: String? = null,
    val partialText: String = "",
    val partialTranslation: String? = null,
    val segments: List<CaptionSegment> = emptyList(),
    val spectrumBars: List<Float> = listOf(0.08f, 0.12f, 0.08f, 0.12f, 0.08f),
    val levelDb: Float = -60f,
    val soundCue: SoundCueType = SoundCueType.SILENCE,
    val isLoudAlertActive: Boolean = false,
    val isDeviceMutedWarning: Boolean = false,
    val latencyMs: Long = 0L,
    val isOverlayAttached: Boolean = false,
    val isOverlayMinimized: Boolean = false,
    val errorMessage: String? = null,
    val aiStatusNotice: String? = null
)
