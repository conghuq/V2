package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AUTO_DETECT_LANGUAGE_CODE
import com.example.model.AudioSourceMode
import com.example.model.CaptionLanguage
import com.example.model.CaptionPreferences
import com.example.model.CaptionSegment
import com.example.model.CaptionSessionState
import com.example.model.CaptureStatus
import com.example.model.ModelDownloadState
import com.example.model.SoundCueType
import com.example.model.SupportedLanguages
import com.example.ui.PermissionSnapshot
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricCyanSoft
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.InterFamily
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SignalAmber
import kotlin.math.roundToInt

@Composable
fun StudioScreen(
    preferences: CaptionPreferences,
    sessionState: CaptionSessionState,
    permissions: PermissionSnapshot,
    installedModels: Set<String>,
    downloadState: ModelDownloadState,
    onStartOrStopClick: () -> Unit,
    onTogglePauseClick: () -> Unit,
    onRequestAudioPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onSelectSourceMode: (AudioSourceMode) -> Unit,
    onSelectSourceLanguage: (String) -> Unit,
    onSelectTargetLanguage: (String) -> Unit,
    onToggleBilingual: (Boolean) -> Unit,
    onDownloadLanguage: (CaptionLanguage) -> Unit,
    onOpenModelsTab: () -> Unit,
    onClearSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRunningOrPaused = sessionState.status == CaptureStatus.RUNNING ||
        sessionState.status == CaptureStatus.PAUSED ||
        sessionState.status == CaptureStatus.STARTING

    val isAutoMode = preferences.sourceLanguageCode == AUTO_DETECT_LANGUAGE_CODE
    val activeSourceLang = SupportedLanguages.byCode(
        if (isAutoMode) "en" else preferences.sourceLanguageCode
    )
    val isSourceModelInstalled = if (isAutoMode) {
        installedModels.isNotEmpty()
    } else {
        installedModels.contains(activeSourceLang.code)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                HeroControlCard(
                    sessionState = sessionState,
                    isRunningOrPaused = isRunningOrPaused,
                    isSourceModelInstalled = isSourceModelInstalled,
                    isAutoMode = isAutoMode,
                    sourceLang = activeSourceLang,
                    onStartOrStopClick = onStartOrStopClick,
                    onTogglePauseClick = onTogglePauseClick
                )
            }

            if (!permissions.hasRecordAudio || !permissions.hasOverlay || !permissions.hasNotifications || (!isAutoMode && !isSourceModelInstalled)) {
                item {
                    ReadinessChecklistCard(
                        permissions = permissions,
                        sourceLang = activeSourceLang,
                        isSourceModelInstalled = isAutoMode || isSourceModelInstalled,
                        downloadState = downloadState,
                        onRequestAudioPermission = onRequestAudioPermission,
                        onRequestOverlayPermission = onRequestOverlayPermission,
                        onRequestNotificationPermission = onRequestNotificationPermission,
                        onDownloadLanguage = { onDownloadLanguage(activeSourceLang) },
                        onOpenModelsTab = onOpenModelsTab
                    )
                }
            }

            item {
                SourceAndLanguageCard(
                    preferences = preferences,
                    installedModels = installedModels,
                    onSelectSourceMode = onSelectSourceMode,
                    onSelectSourceLanguage = onSelectSourceLanguage,
                    onSelectTargetLanguage = onSelectTargetLanguage,
                    onToggleBilingual = onToggleBilingual
                )
            }

            item {
                LiveCaptionMonitorCard(
                    sessionState = sessionState,
                    preferences = preferences,
                    onClearSession = onClearSession
                )
            }

            if (sessionState.segments.isNotEmpty()) {
                item {
                    Text(
                        text = "Bản ghi trực tiếp phiên này",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(
                    items = sessionState.segments.asReversed(),
                    key = { it.id }
                ) { segment ->
                    SessionSegmentRow(segment = segment, showTranslation = preferences.bilingualEnabled)
                }
            }
        }
    }
}

@Composable
private fun HeroControlCard(
    sessionState: CaptionSessionState,
    isRunningOrPaused: Boolean,
    isSourceModelInstalled: Boolean,
    isAutoMode: Boolean,
    sourceLang: CaptionLanguage,
    onStartOrStopClick: () -> Unit,
    onTogglePauseClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (isRunningOrPaused) SignalAmber.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_studio_wave_1796897958636),
                contentDescription = "Hình minh họa sóng âm EchoCap",
                contentScale = ContentScale.Crop,
                alpha = 0.35f,
                modifier = Modifier
                    .matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xCC0B0E14),
                                Color(0xEB0B0E14)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    when (sessionState.status) {
                                        CaptureStatus.RUNNING -> EmeraldReady
                                        CaptureStatus.PAUSED -> SignalAmber
                                        CaptureStatus.ERROR -> MaterialTheme.colorScheme.error
                                        else -> Color(0xFF64748B)
                                    }
                                )
                        )
                        Text(
                            text = when (sessionState.status) {
                                CaptureStatus.RUNNING -> "ĐANG PHỤ ĐỀ TRỰC TIẾP"
                                CaptureStatus.PAUSED -> "ĐANG TẠM DỪNG"
                                CaptureStatus.STARTING -> "ĐANG KHỞI TẠO..."
                                CaptureStatus.ERROR -> "CẦN KIỂM TRA"
                                CaptureStatus.IDLE -> "SẴN SÀNG LIVE CAPTION"
                            },
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isRunningOrPaused) SignalAmber else Color(0xFFCBD5E1)
                        )
                    }

                    Surface(
                        color = Color(0xFF141923),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, Color(0xFF2B3548))
                    ) {
                        val badgeLabel = when {
                            isAutoMode && isSourceModelInstalled -> "Auto + Offline"
                            isAutoMode -> "Auto AI Ready"
                            isSourceModelInstalled -> "Offline ${sourceLang.code.uppercase()} Ready"
                            else -> "Hybrid AI Ready"
                        }
                        Text(
                            text = badgeLabel,
                            color = if (isSourceModelInstalled) EmeraldReady else ElectricCyanSoft,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = "Phụ đề tức thì khớp tốc độ âm thanh hệ thống",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Text(
                    text = "Thu trực tiếp video, trang web, nhạc hoặc hội thoại xung quanh. Hỗ trợ người khiếm thính ngay cả khi tắt loa.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFCBD5E1)
                )

                AnimatedVisibility(visible = !sessionState.errorMessage.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = sessionState.errorMessage.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = !sessionState.aiStatusNotice.isNullOrBlank()) {
                    Surface(
                        color = Color(0xFF1E293B),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = sessionState.aiStatusNotice.orEmpty(),
                            color = ElectricCyanSoft,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onStartOrStopClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRunningOrPaused) MaterialTheme.colorScheme.error else SignalAmber,
                            contentColor = if (isRunningOrPaused) Color.White else Color(0xFF1A1100)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("primary_caption_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isRunningOrPaused) Icons.Default.Stop else Icons.Default.ClosedCaption,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isRunningOrPaused) "Dừng Live Caption" else "Bắt đầu Live Caption",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    if (isRunningOrPaused) {
                        OutlinedButton(
                            onClick = onTogglePauseClick,
                            border = BorderStroke(1.dp, SignalAmber),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("pause_resume_button")
                        ) {
                            Icon(
                                imageVector = if (sessionState.status == CaptureStatus.PAUSED) {
                                    Icons.Default.PlayArrow
                                } else {
                                    Icons.Default.Pause
                                },
                                contentDescription = if (sessionState.status == CaptureStatus.PAUSED) "Tiếp tục" else "Tạm dừng",
                                tint = SignalAmber
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadinessChecklistCard(
    permissions: PermissionSnapshot,
    sourceLang: CaptionLanguage,
    isSourceModelInstalled: Boolean,
    downloadState: ModelDownloadState,
    onRequestAudioPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onDownloadLanguage: () -> Unit,
    onOpenModelsTab: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Thiết lập nhanh trước khi chạy",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (!permissions.hasRecordAudio) {
                ChecklistActionRow(
                    title = "Quyền thu âm thanh (Micro / Nội bộ)",
                    subtitle = "Bắt buộc để đọc luồng âm thanh hệ thống hoặc hội thoại",
                    buttonLabel = "Cấp quyền",
                    testTag = "grant_audio_button",
                    onClick = onRequestAudioPermission
                )
            }

            if (!permissions.hasOverlay) {
                ChecklistActionRow(
                    title = "Hiển thị phụ đề nổi trên app khác",
                    subtitle = "Cho phép thanh phụ đề nổi dưới YouTube, TikTok, Chrome",
                    buttonLabel = "Bật lớp phủ",
                    testTag = "grant_overlay_button",
                    onClick = onRequestOverlayPermission
                )
            }

            if (!permissions.hasNotifications) {
                ChecklistActionRow(
                    title = "Thông báo điều khiển nhanh",
                    subtitle = "Hiển thị nút Tạm dừng / Dừng ở thanh trạng thái",
                    buttonLabel = "Cho phép",
                    testTag = "grant_notification_button",
                    onClick = onRequestNotificationPermission
                )
            }

            if (!isSourceModelInstalled) {
                val isDownloadingThis = (downloadState as? ModelDownloadState.Downloading)?.languageCode == sourceLang.code ||
                    (downloadState as? ModelDownloadState.Extracting)?.languageCode == sourceLang.code
                val progressText = when (downloadState) {
                    is ModelDownloadState.Downloading -> if (downloadState.languageCode == sourceLang.code) {
                        "${downloadState.progressPercent}%"
                    } else null
                    is ModelDownloadState.Extracting -> if (downloadState.languageCode == sourceLang.code) "Giải nén" else null
                    else -> null
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Gói AI Offline ${sourceLang.displayNameVi} (~${sourceLang.approxSizeMb} MB)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Giúp nhận diện từng từ <250ms không cần mạng",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (isDownloadingThis) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = SignalAmber
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = progressText ?: "...",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp,
                                color = SignalAmber
                            )
                        }
                    } else {
                        Row {
                            TextButton(
                                onClick = onOpenModelsTab,
                                modifier = Modifier.testTag("browse_models_button")
                            ) {
                                Text("Xem tất cả")
                            }
                            Button(
                                onClick = onDownloadLanguage,
                                colors = ButtonDefaults.buttonColors(containerColor = SignalAmber, contentColor = Color(0xFF1A1100)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("quick_download_model_button")
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Tải gói", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChecklistActionRow(
    title: String,
    subtitle: String,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedButton(
            onClick = onClick,
            border = BorderStroke(1.dp, SignalAmber),
            modifier = Modifier.testTag(testTag)
        ) {
            Text(text = buttonLabel, color = SignalAmber)
        }
    }
}

@Composable
private fun SourceAndLanguageCard(
    preferences: CaptionPreferences,
    installedModels: Set<String>,
    onSelectSourceMode: (AudioSourceMode) -> Unit,
    onSelectSourceLanguage: (String) -> Unit,
    onSelectTargetLanguage: (String) -> Unit,
    onToggleBilingual: (Boolean) -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Nguồn âm thanh & Ngôn ngữ",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AudioSourceMode.entries.forEach { mode ->
                    val selected = preferences.audioSourceMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSourceMode(mode) },
                        label = { Text(mode.shortLabel) },
                        leadingIcon = {
                            Icon(
                                imageVector = when (mode) {
                                    AudioSourceMode.SYSTEM_AUDIO -> Icons.Default.Layers
                                    AudioSourceMode.MICROPHONE -> Icons.Default.Mic
                                    AudioSourceMode.HYBRID_BOTH -> Icons.Default.Hearing
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedLeadingIconColor = SignalAmber
                        ),
                        modifier = Modifier.testTag("source_chip_${mode.name}")
                    )
                }
            }

            Text(
                text = "Ngôn ngữ đang phát:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = preferences.sourceLanguageCode == AUTO_DETECT_LANGUAGE_CODE,
                    onClick = { onSelectSourceLanguage(AUTO_DETECT_LANGUAGE_CODE) },
                    label = { Text("Tự động") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Tự động nhận diện ngôn ngữ",
                            tint = if (preferences.sourceLanguageCode == AUTO_DETECT_LANGUAGE_CODE) SignalAmber else ElectricCyanSoft,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("src_lang_auto")
                )
                SupportedLanguages.all.forEach { lang ->
                    val selected = preferences.sourceLanguageCode == lang.code
                    val installed = installedModels.contains(lang.code)
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSourceLanguage(lang.code) },
                        label = { Text(lang.displayNameVi) },
                        trailingIcon = if (installed) {
                            {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Đã tải offline",
                                    tint = EmeraldReady,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        } else null,
                        modifier = Modifier.testTag("src_lang_${lang.code}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Translate,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Dịch song ngữ trực tiếp",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Giữ nguyên văn bên trên & dòng dịch bên dưới",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = preferences.bilingualEnabled,
                    onCheckedChange = onToggleBilingual,
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = ElectricCyan),
                    modifier = Modifier.testTag("bilingual_toggle_switch")
                )
            }

            AnimatedVisibility(visible = preferences.bilingualEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Dịch sang ngôn ngữ:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SupportedLanguages.all.forEach { lang ->
                            FilterChip(
                                selected = preferences.targetLanguageCode == lang.code,
                                onClick = { onSelectTargetLanguage(lang.code) },
                                label = { Text(lang.displayNameVi) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = ElectricCyanSoft
                                ),
                                modifier = Modifier.testTag("target_lang_${lang.code}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveCaptionMonitorCard(
    sessionState: CaptionSessionState,
    preferences: CaptionPreferences,
    onClearSession: () -> Unit
) {
    val latest = sessionState.segments.lastOrNull()
    val displayPrimary = when {
        sessionState.partialText.isNotBlank() -> sessionState.partialText
        latest != null -> latest.originalText
        else -> "Phụ đề trực tiếp sẽ hiển thị ngay tại đây và ở thanh nổi dưới màn hình khi có âm thanh..."
    }
    val displayTranslation = if (preferences.bilingualEnabled) {
        latest?.translatedText?.takeIf { it.isNotBlank() }
    } else null

    val detectedLang = sessionState.detectedSourceLanguage
        ?: latest?.sourceLanguage?.takeIf { it != AUTO_DETECT_LANGUAGE_CODE }
        ?: preferences.sourceLanguageCode.takeIf { it != AUTO_DETECT_LANGUAGE_CODE }
    val languagePairLabel = when {
        detectedLang != null && preferences.bilingualEnabled && detectedLang != preferences.targetLanguageCode ->
            "${detectedLang.uppercase()} → ${preferences.targetLanguageCode.uppercase()}"
        detectedLang != null -> detectedLang.uppercase()
        else -> "TỰ ĐỘNG"
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A0D12)),
        border = BorderStroke(
            width = if (sessionState.isLoudAlertActive && preferences.flashAlertEnabled) 2.dp else 1.dp,
            color = if (sessionState.isLoudAlertActive && preferences.flashAlertEnabled) SignalAmber else Color(0xFF2B3548)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioWaveformMeter(
                        bars = sessionState.spectrumBars,
                        active = sessionState.status == CaptureStatus.RUNNING
                    )
                    Text(
                        text = "${sessionState.levelDb.roundToInt()} dB • ${sessionState.soundCue.badgeLabelVi}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = if (sessionState.soundCue == SoundCueType.LOUD_ALERT) SignalAmber else Color(0xFF94A3B8)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = Color(0xFF141923),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(0.6.dp, Color(0xFF2B3548)),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Text(
                            text = languagePairLabel,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = ElectricCyanSoft,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (sessionState.latencyMs > 0L) {
                        Text(
                            text = "${sessionState.latencyMs}ms",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = EmeraldReady,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    }
                    if (sessionState.segments.isNotEmpty()) {
                        TextButton(
                            onClick = onClearSession,
                            modifier = Modifier.testTag("clear_session_button")
                        ) {
                            Text("Xóa phiên", fontSize = 12.sp, color = Color(0xFF94A3B8))
                        }
                    }
                }
            }

            if (sessionState.isDeviceMutedWarning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E293B))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VolumeOff,
                        contentDescription = null,
                        tint = SignalAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Chế độ Khiếm thính (Âm lượng loa = 0): Vẫn đang thu âm thanh hệ thống.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFE2E8F0)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioLineBadge(
                    label = "GỐC",
                    bgColor = Color(0xFF1E293B),
                    textColor = Color(0xFFE2E8F0)
                )
                Text(
                    text = displayPrimary,
                    color = Color.White,
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = preferences.fontSizeSp.sp,
                    lineHeight = (preferences.fontSizeSp * 1.32f).sp,
                    modifier = Modifier.weight(1f)
                )
            }

            if (!displayTranslation.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioLineBadge(
                        label = "DỊCH",
                        bgColor = Color(0xFF082F49),
                        textColor = ElectricCyan
                    )
                    Text(
                        text = displayTranslation,
                        color = ElectricCyanSoft,
                        fontFamily = InterFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = (preferences.fontSizeSp - 2f).coerceAtLeast(13f).sp,
                        lineHeight = (preferences.fontSizeSp * 1.24f).sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioLineBadge(
    label: String,
    bgColor: Color,
    textColor: Color
) {
    Box(
        modifier = Modifier
            .padding(top = 3.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun StudioWaveformMeter(bars: List<Float>, active: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.height(18.dp)
    ) {
        bars.forEach { level ->
            val heightDp by animateDpAsState(
                targetValue = if (active) (4 + level * 14).dp else 4.dp,
                animationSpec = tween(70),
                label = "studioWave"
            )
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(heightDp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (active) ElectricCyan else Color(0xFF475569))
            )
        }
    }
}

@Composable
private fun SessionSegmentRow(segment: CaptionSegment, showTranslation: Boolean) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = when (segment.soundCue) {
                        SoundCueType.MUSIC -> Icons.Default.MusicNote
                        SoundCueType.LOUD_ALERT -> Icons.Default.NotificationsActive
                        else -> Icons.Default.GraphicEq
                    },
                    contentDescription = null,
                    tint = SignalAmber,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = buildString {
                        append(segment.sourceLanguage.uppercase())
                        if (showTranslation && !segment.targetLanguage.isNullOrBlank() && segment.targetLanguage != segment.sourceLanguage) {
                            append(" → ${segment.targetLanguage.uppercase()}")
                        }
                        append(" • ${segment.latencyMs}ms")
                        if (segment.isAiVerified) {
                            append(" • AI")
                        }
                    },
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioLineBadge(
                    label = "GỐC",
                    bgColor = Color(0xFF1E293B),
                    textColor = Color(0xFFE2E8F0)
                )
                Text(
                    text = segment.originalText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (showTranslation && !segment.translatedText.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioLineBadge(
                        label = "DỊCH",
                        bgColor = Color(0xFF082F49),
                        textColor = ElectricCyan
                    )
                    Text(
                        text = segment.translatedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElectricCyanSoft,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
