package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CaptionLanguage
import com.example.model.CaptionPreferences
import com.example.model.ModelDownloadState
import com.example.model.RecognitionEngineMode
import com.example.model.SupportedLanguages
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SignalAmber

@Composable
fun ModelsScreen(
    preferences: CaptionPreferences,
    installedModels: Set<String>,
    downloadState: ModelDownloadState,
    onSelectEngineMode: (RecognitionEngineMode) -> Unit,
    onSelectSourceLanguage: (String) -> Unit,
    onDownloadModel: (CaptionLanguage) -> Unit,
    onDeleteModel: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                EngineModeCard(
                    selectedMode = preferences.engineMode,
                    onSelectMode = onSelectEngineMode
                )
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Memory,
                        contentDescription = null,
                        tint = SignalAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Gói AI nhận diện Offline (Vosk)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Tải về bộ nhớ riêng của máy để chạy độ trễ thấp nhất mà không làm nặng mã nguồn GitHub",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (downloadState is ModelDownloadState.Failed) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = downloadState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            items(SupportedLanguages.all, key = { it.code }) { lang ->
                val isInstalled = installedModels.contains(lang.code)
                val isSelected = preferences.sourceLanguageCode == lang.code
                val isDownloading = (downloadState as? ModelDownloadState.Downloading)?.languageCode == lang.code
                val isExtracting = (downloadState as? ModelDownloadState.Extracting)?.languageCode == lang.code
                val downloadPercent = (downloadState as? ModelDownloadState.Downloading)?.progressPercent ?: 0

                LanguageModelRow(
                    language = lang,
                    isInstalled = isInstalled,
                    isSelected = isSelected,
                    isDownloading = isDownloading,
                    isExtracting = isExtracting,
                    downloadPercent = downloadPercent,
                    onSelectAsActive = { onSelectSourceLanguage(lang.code) },
                    onDownload = { onDownloadModel(lang) },
                    onDelete = { onDeleteModel(lang.code) }
                )
            }
        }
    }
}

@Composable
private fun EngineModeCard(
    selectedMode: RecognitionEngineMode,
    onSelectMode: (RecognitionEngineMode) -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Chế độ động cơ nhận diện",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            RecognitionEngineMode.entries.forEach { mode ->
                Surface(
                    onClick = { onSelectMode(mode) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selectedMode == mode) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (selectedMode == mode) SignalAmber else Color.Transparent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("engine_mode_${mode.name}")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedMode == mode,
                            onClick = { onSelectMode(mode) },
                            colors = RadioButtonDefaults.colors(selectedColor = SignalAmber)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.labelVi,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = mode.descriptionVi,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageModelRow(
    language: CaptionLanguage,
    isInstalled: Boolean,
    isSelected: Boolean,
    isDownloading: Boolean,
    isExtracting: Boolean,
    downloadPercent: Int,
    onSelectAsActive: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) SignalAmber else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${language.displayNameVi} (${language.nativeName})",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (isInstalled) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Đã cài đặt",
                                tint = EmeraldReady,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = "${language.voskModelId} • ~${language.approxSizeMb} MB",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                when {
                    isDownloading || isExtracting -> {
                        Text(
                            text = if (isExtracting) "Giải nén..." else "$downloadPercent%",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 13.sp,
                            color = SignalAmber
                        )
                    }
                    isInstalled -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = onSelectAsActive,
                                border = BorderStroke(1.dp, if (isSelected) EmeraldReady else SignalAmber),
                                modifier = Modifier.testTag("use_model_${language.code}")
                            ) {
                                Text(
                                    text = if (isSelected) "Đang chọn" else "Dùng",
                                    color = if (isSelected) EmeraldReady else SignalAmber
                                )
                            }
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("delete_model_${language.code}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Xóa gói ${language.displayNameVi}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    else -> {
                        Button(
                            onClick = onDownload,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SignalAmber,
                                contentColor = Color(0xFF1A1100)
                            ),
                            modifier = Modifier.testTag("download_model_${language.code}")
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Tải")
                        }
                    }
                }
            }

            if (isDownloading) {
                LinearProgressIndicator(
                    progress = { downloadPercent / 100f },
                    color = SignalAmber,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (isExtracting) {
                LinearProgressIndicator(
                    color = EmeraldReady,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
