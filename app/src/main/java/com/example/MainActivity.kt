package com.example

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.model.AudioSourceMode
import com.example.model.CaptureStatus
import com.example.ui.MainViewModel
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ModelsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.EchoCapTheme
import com.example.ui.theme.SignalAmber

enum class EchoCapTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    STUDIO("Studio", Icons.Filled.ClosedCaption, Icons.Outlined.ClosedCaption, "nav_studio"),
    MODELS("Gói Offline", Icons.Filled.Language, Icons.Outlined.Language, "nav_models"),
    HISTORY("Lịch sử", Icons.Filled.History, Icons.Outlined.History, "nav_history"),
    SETTINGS("Tùy chỉnh", Icons.Filled.Tune, Icons.Outlined.Tune, "nav_settings")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()

            EchoCapTheme(darkTheme = preferences.darkTheme) {
                EchoCapApp(viewModel = viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EchoCapApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val installedModels by viewModel.installedModels.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    val historyEntries by viewModel.historyEntries.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(EchoCapTab.STUDIO) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissions()
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val projectionData = result.data
        if (result.resultCode == Activity.RESULT_OK && projectionData != null) {
            viewModel.startSystemAudioCapture(result.resultCode, projectionData)
        } else {
            Toast.makeText(
                context,
                "Cần cấp quyền thu âm thanh hệ thống để tạo phụ đề từ video/web.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
    }

    val overlaySettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissions()
    }

    // Holds the SRT document produced for the current export request, so the picker callback can
    // write it without blocking the main thread on a database query.
    var pendingSrtDocument by remember { mutableStateOf("") }

    val srtSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-subrip")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(pendingSrtDocument.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(context, "Đã xuất tệp phụ đề .SRT", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Không thể ghi tệp .SRT", Toast.LENGTH_SHORT).show()
            }
        }
        pendingSrtDocument = ""
    }

    fun requestAudioAndNotifications() {
        val list = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionLauncher.launch(list)
    }

    fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        overlaySettingsLauncher.launch(intent)
    }

    fun launchCaptureFlow() {
        val isActive = sessionState.status == CaptureStatus.RUNNING ||
            sessionState.status == CaptureStatus.PAUSED ||
            sessionState.status == CaptureStatus.STARTING
        if (isActive) {
            viewModel.stopCapture()
            return
        }

        if (!permissions.hasRecordAudio) {
            requestAudioAndNotifications()
            return
        }

        if (preferences.audioSourceMode == AudioSourceMode.MICROPHONE) {
            viewModel.startMicrophoneCapture()
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val projectionManager =
                    context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
            } else {
                Toast.makeText(
                    context,
                    "Thu âm hệ thống cần Android 10+. Đang chuyển sang chế độ Micro.",
                    Toast.LENGTH_SHORT
                ).show()
                viewModel.setAudioSourceMode(AudioSourceMode.MICROPHONE)
                viewModel.startMicrophoneCapture()
            }
        }
    }

    if (currentTab != EchoCapTab.STUDIO) {
        BackHandler { currentTab = EchoCapTab.STUDIO }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedWidth = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = when (currentTab) {
                            EchoCapTab.STUDIO -> "EchoCap Live Caption"
                            EchoCapTab.MODELS -> "Gói Ngôn Ngữ Offline"
                            EchoCapTab.HISTORY -> "Lịch Sử Phụ Đề"
                            EchoCapTab.SETTINGS -> "Trợ Năng & Giao Diện"
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        bottomBar = {
            if (!isExpandedWidth) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    EchoCapTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        NavigationBarItem(
                            selected = selected,
                            onClick = { currentTab = tab },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = SignalAmber,
                                selectedTextColor = SignalAmber,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            ),
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isExpandedWidth) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    windowInsets = WindowInsets(0, 0, 0, 0)
                ) {
                    EchoCapTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { currentTab = tab },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = SignalAmber,
                                selectedTextColor = SignalAmber,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            ),
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                when (currentTab) {
                    EchoCapTab.STUDIO -> StudioScreen(
                        preferences = preferences,
                        sessionState = sessionState,
                        permissions = permissions,
                        installedModels = installedModels,
                        downloadState = downloadState,
                        onStartOrStopClick = { launchCaptureFlow() },
                        onTogglePauseClick = { viewModel.togglePause() },
                        onRequestAudioPermission = { requestAudioAndNotifications() },
                        onRequestOverlayPermission = { openOverlayPermissionSettings() },
                        onRequestNotificationPermission = { requestAudioAndNotifications() },
                        onSelectSourceMode = { viewModel.setAudioSourceMode(it) },
                        onSelectSourceLanguage = { viewModel.setSourceLanguage(it) },
                        onSelectTargetLanguage = { viewModel.setTargetLanguage(it) },
                        onToggleBilingual = { viewModel.setBilingualEnabled(it) },
                        onDownloadLanguage = { viewModel.downloadLanguageModel(it) },
                        onOpenModelsTab = { currentTab = EchoCapTab.MODELS },
                        onClearSession = { viewModel.clearSessionTranscripts() }
                    )

                    EchoCapTab.MODELS -> ModelsScreen(
                        preferences = preferences,
                        installedModels = installedModels,
                        downloadState = downloadState,
                        onSelectEngineMode = { viewModel.setEngineMode(it) },
                        onSelectSourceLanguage = { viewModel.setSourceLanguage(it) },
                        onDownloadModel = { viewModel.downloadLanguageModel(it) },
                        onDeleteModel = { viewModel.deleteLanguageModel(it) }
                    )

                    EchoCapTab.HISTORY -> HistoryScreen(
                        entries = historyEntries,
                        onCopyAll = {
                            val text = historyEntries.reversed().joinToString("\n\n") { entry ->
                                if (entry.translatedText.isNullOrBlank()) entry.originalText
                                else "${entry.originalText}\n${entry.translatedText}"
                            }
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("EchoCap Captions", text))
                            Toast.makeText(context, "Đã sao chép toàn bộ phụ đề", Toast.LENGTH_SHORT).show()
                        },
                        onExportSrt = {
                            viewModel.buildSrtDocument { document ->
                                if (document.isBlank()) {
                                    Toast.makeText(
                                        context,
                                        "Chưa có phụ đề nào để xuất",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    pendingSrtDocument = document
                                    srtSaveLauncher.launch("echocap_${System.currentTimeMillis()}.srt")
                                }
                            }
                        },
                        onDeleteEntry = { viewModel.deleteHistoryEntry(it) },
                        onClearAll = { viewModel.clearAllHistory() }
                    )

                    EchoCapTab.SETTINGS -> SettingsScreen(
                        preferences = preferences,
                        onFontSizeChange = { viewModel.setFontSizeSp(it) },
                        onOpacityChange = { viewModel.setOverlayOpacity(it) },
                        onHapticToggle = { viewModel.setHapticAlert(it) },
                        onFlashToggle = { viewModel.setFlashAlert(it) },
                        onSaveHistoryToggle = { viewModel.setSaveHistory(it) },
                        onDarkThemeToggle = { viewModel.setDarkTheme(it) }
                    )
                }
            }
        }
        }
    }
}
