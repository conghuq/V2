package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.asr.VoskModelManager
import com.example.data.CaptionEntryEntity
import com.example.data.CaptionHistoryDatabase
import com.example.data.CaptionHistoryRepository
import com.example.data.PreferencesRepository
import com.example.model.AudioSourceMode
import com.example.model.CaptionLanguage
import com.example.model.CaptionPreferences
import com.example.model.CaptionSessionState
import com.example.model.ModelDownloadState
import com.example.model.RecognitionEngineMode
import com.example.service.CaptionSessionBus
import com.example.service.LiveCaptionService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PermissionSnapshot(
    val hasRecordAudio: Boolean = false,
    val hasOverlay: Boolean = false,
    val hasNotifications: Boolean = true
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val preferencesRepo = PreferencesRepository(application)
    private val historyRepo = CaptionHistoryRepository(
        CaptionHistoryDatabase.getInstance(application).captionEntryDao()
    )
    private val modelManager = VoskModelManager(application)

    val preferences: StateFlow<CaptionPreferences> = preferencesRepo.preferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = CaptionPreferences()
        )

    val sessionState: StateFlow<CaptionSessionState> = CaptionSessionBus.state

    val installedModels: StateFlow<Set<String>> = modelManager.installedLanguages
    val downloadState: StateFlow<ModelDownloadState> = modelManager.downloadState

    val historyEntries: StateFlow<List<CaptionEntryEntity>> = historyRepo.recentEntries
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _permissions = MutableStateFlow(readPermissions(application))
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    fun refreshPermissions() {
        _permissions.value = readPermissions(getApplication())
        modelManager.refreshInstalledModels()
    }

    private fun readPermissions(context: Context): PermissionSnapshot {
        val hasAudio = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val hasOverlay = Settings.canDrawOverlays(context)
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return PermissionSnapshot(
            hasRecordAudio = hasAudio,
            hasOverlay = hasOverlay,
            hasNotifications = hasNotif
        )
    }

    fun startSystemAudioCapture(resultCode: Int, resultData: Intent) {
        val ctx = getApplication<Application>()
        val source = preferences.value.audioSourceMode.let {
            if (it == AudioSourceMode.MICROPHONE) AudioSourceMode.SYSTEM_AUDIO else it
        }
        val serviceIntent = LiveCaptionService.createStartIntent(
            context = ctx,
            sourceMode = source,
            resultCode = resultCode,
            resultData = resultData
        )
        ContextCompat.startForegroundService(ctx, serviceIntent)
    }

    fun startMicrophoneCapture() {
        val ctx = getApplication<Application>()
        val serviceIntent = LiveCaptionService.createStartIntent(
            context = ctx,
            sourceMode = AudioSourceMode.MICROPHONE
        )
        ContextCompat.startForegroundService(ctx, serviceIntent)
    }

    fun togglePause() {
        val ctx = getApplication<Application>()
        ctx.startService(LiveCaptionService.createTogglePauseIntent(ctx))
    }

    fun stopCapture() {
        val ctx = getApplication<Application>()
        ctx.startService(LiveCaptionService.createStopIntent(ctx))
    }

    fun toggleOverlayMinimized() {
        CaptionSessionBus.toggleOverlayMinimized()
    }

    fun clearSessionTranscripts() {
        CaptionSessionBus.clearSessionTranscripts()
    }

    fun downloadLanguageModel(language: CaptionLanguage) {
        viewModelScope.launch {
            modelManager.downloadAndInstallModel(language)
        }
    }

    fun deleteLanguageModel(languageCode: String) {
        viewModelScope.launch {
            modelManager.deleteModel(languageCode)
        }
    }

    fun resetDownloadState() {
        modelManager.resetDownloadState()
    }

    fun setSourceLanguage(code: String) = viewModelScope.launch {
        preferencesRepo.updateSourceLanguage(code)
    }

    fun setTargetLanguage(code: String) = viewModelScope.launch {
        preferencesRepo.updateTargetLanguage(code)
    }

    fun setBilingualEnabled(enabled: Boolean) = viewModelScope.launch {
        preferencesRepo.updateBilingualEnabled(enabled)
    }

    fun setAudioSourceMode(mode: AudioSourceMode) = viewModelScope.launch {
        preferencesRepo.updateAudioSourceMode(mode)
    }

    fun setEngineMode(mode: RecognitionEngineMode) = viewModelScope.launch {
        preferencesRepo.updateEngineMode(mode)
    }

    fun setFontSizeSp(sizeSp: Float) = viewModelScope.launch {
        preferencesRepo.updateFontSizeSp(sizeSp)
    }

    fun setOverlayOpacity(opacity: Float) = viewModelScope.launch {
        preferencesRepo.updateOverlayOpacity(opacity)
    }

    fun setHapticAlert(enabled: Boolean) = viewModelScope.launch {
        preferencesRepo.updateHapticAlert(enabled)
    }

    fun setFlashAlert(enabled: Boolean) = viewModelScope.launch {
        preferencesRepo.updateFlashAlert(enabled)
    }

    fun setSaveHistory(enabled: Boolean) = viewModelScope.launch {
        preferencesRepo.updateSaveHistory(enabled)
    }

    fun setDarkTheme(enabled: Boolean) = viewModelScope.launch {
        preferencesRepo.updateDarkTheme(enabled)
    }

    fun deleteHistoryEntry(id: Long) = viewModelScope.launch {
        historyRepo.deleteById(id)
    }

    fun clearAllHistory() = viewModelScope.launch {
        historyRepo.clearAll()
    }

    /**
     * Builds an SRT for the most recent session (all of its rows, not just the 300 shown in the
     * list) and hands it back on the main thread. Reading it from `historyEntries` produced files
     * that silently dropped everything past 300 lines and mixed unrelated sessions.
     */
    fun buildSrtDocument(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val document = runCatching { historyRepo.buildSrtForLatestSession() }.getOrDefault("")
            onReady(document)
        }
    }
}
