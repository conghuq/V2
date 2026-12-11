package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AUTO_DETECT_LANGUAGE_CODE
import com.example.model.AudioSourceMode
import com.example.model.CaptionPreferences
import com.example.model.RecognitionEngineMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.echoCapDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "echocap_preferences"
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val SOURCE_LANG = stringPreferencesKey("source_language_code")
        val TARGET_LANG = stringPreferencesKey("target_language_code")
        val BILINGUAL_ENABLED = booleanPreferencesKey("bilingual_enabled")
        val AUDIO_SOURCE = stringPreferencesKey("audio_source_mode")
        val ENGINE_MODE = stringPreferencesKey("engine_mode")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val OVERLAY_OPACITY = floatPreferencesKey("overlay_opacity")
        val HAPTIC_ALERT = booleanPreferencesKey("haptic_alert_enabled")
        val FLASH_ALERT = booleanPreferencesKey("flash_alert_enabled")
        val SAVE_HISTORY = booleanPreferencesKey("save_history_enabled")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
    }

    val preferences: Flow<CaptionPreferences> = context.echoCapDataStore.data.map { prefs ->
        CaptionPreferences(
            sourceLanguageCode = prefs[Keys.SOURCE_LANG] ?: AUTO_DETECT_LANGUAGE_CODE,
            targetLanguageCode = prefs[Keys.TARGET_LANG] ?: "vi",
            bilingualEnabled = prefs[Keys.BILINGUAL_ENABLED] ?: true,
            audioSourceMode = prefs[Keys.AUDIO_SOURCE]?.let {
                runCatching { AudioSourceMode.valueOf(it) }.getOrNull()
            } ?: AudioSourceMode.SYSTEM_AUDIO,
            engineMode = prefs[Keys.ENGINE_MODE]?.let {
                runCatching { RecognitionEngineMode.valueOf(it) }.getOrNull()
            } ?: RecognitionEngineMode.HYBRID_OFFLINE_PLUS_AI,
            fontSizeSp = prefs[Keys.FONT_SIZE_SP] ?: 18f,
            overlayOpacity = (prefs[Keys.OVERLAY_OPACITY] ?: 0.96f).coerceIn(0.75f, 1.0f),
            hapticAlertEnabled = prefs[Keys.HAPTIC_ALERT] ?: true,
            flashAlertEnabled = prefs[Keys.FLASH_ALERT] ?: true,
            saveHistoryEnabled = prefs[Keys.SAVE_HISTORY] ?: true,
            darkTheme = prefs[Keys.DARK_THEME] ?: true
        )
    }

    suspend fun updateSourceLanguage(code: String) {
        context.echoCapDataStore.edit { it[Keys.SOURCE_LANG] = code }
    }

    suspend fun updateTargetLanguage(code: String) {
        context.echoCapDataStore.edit { it[Keys.TARGET_LANG] = code }
    }

    suspend fun updateBilingualEnabled(enabled: Boolean) {
        context.echoCapDataStore.edit { it[Keys.BILINGUAL_ENABLED] = enabled }
    }

    suspend fun updateAudioSourceMode(mode: AudioSourceMode) {
        context.echoCapDataStore.edit { it[Keys.AUDIO_SOURCE] = mode.name }
    }

    suspend fun updateEngineMode(mode: RecognitionEngineMode) {
        context.echoCapDataStore.edit { it[Keys.ENGINE_MODE] = mode.name }
    }

    suspend fun updateFontSizeSp(sizeSp: Float) {
        context.echoCapDataStore.edit { it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(14f, 30f) }
    }

    suspend fun updateOverlayOpacity(opacity: Float) {
        context.echoCapDataStore.edit { it[Keys.OVERLAY_OPACITY] = opacity.coerceIn(0.75f, 1.0f) }
    }

    suspend fun updateHapticAlert(enabled: Boolean) {
        context.echoCapDataStore.edit { it[Keys.HAPTIC_ALERT] = enabled }
    }

    suspend fun updateFlashAlert(enabled: Boolean) {
        context.echoCapDataStore.edit { it[Keys.FLASH_ALERT] = enabled }
    }

    suspend fun updateSaveHistory(enabled: Boolean) {
        context.echoCapDataStore.edit { it[Keys.SAVE_HISTORY] = enabled }
    }

    suspend fun updateDarkTheme(enabled: Boolean) {
        context.echoCapDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }
}
