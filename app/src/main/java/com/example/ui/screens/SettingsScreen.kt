package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CaptionPreferences
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricCyanSoft
import com.example.ui.theme.InterFamily
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SignalAmber
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    preferences: CaptionPreferences,
    onFontSizeChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onHapticToggle: (Boolean) -> Unit,
    onFlashToggle: (Boolean) -> Unit,
    onSaveHistoryToggle: (Boolean) -> Unit,
    onDarkThemeToggle: (Boolean) -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = "Xem trước thanh phụ đề nổi",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            item {
                Surface(
                    color = Color(0xFF090C10).copy(alpha = preferences.overlayOpacity.coerceIn(0.75f, 1.0f)),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.2.dp, Color(0xFF334155)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PreviewLineBadge(
                                label = "GỐC",
                                bgColor = Color(0xFF1E293B),
                                textColor = Color(0xFFE2E8F0)
                            )
                            Text(
                                text = "Real-time audio captions follow the playback speed automatically.",
                                color = Color.White,
                                fontFamily = InterFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = preferences.fontSizeSp.sp,
                                lineHeight = (preferences.fontSizeSp * 1.3f).sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (preferences.bilingualEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PreviewLineBadge(
                                    label = "DỊCH",
                                    bgColor = Color(0xFF082F49),
                                    textColor = ElectricCyan
                                )
                                Text(
                                    text = "Phụ đề trực tiếp tự động khớp theo tốc độ phát của âm thanh.",
                                    color = ElectricCyanSoft,
                                    fontFamily = InterFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = (preferences.fontSizeSp - 1.5f).coerceAtLeast(13f).sp,
                                    lineHeight = (preferences.fontSizeSp * 1.26f).sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            item {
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
                            text = "Kích thước & Độ tương phản",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Column {
                            // Dragging writes to the local state only; persisting on every tick
                            // meant a DataStore write + full preferences re-emission per pixel.
                            var fontSizeDraft by remember(preferences.fontSizeSp) {
                                mutableFloatStateOf(preferences.fontSizeSp)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Cỡ chữ phụ đề", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${fontSizeDraft.roundToInt()} sp",
                                    fontFamily = JetBrainsMonoFamily,
                                    color = SignalAmber
                                )
                            }
                            Slider(
                                value = fontSizeDraft,
                                onValueChange = { fontSizeDraft = it },
                                onValueChangeFinished = { onFontSizeChange(fontSizeDraft) },
                                valueRange = 14f..30f,
                                colors = SliderDefaults.colors(
                                    thumbColor = SignalAmber,
                                    activeTrackColor = SignalAmber
                                ),
                                modifier = Modifier.testTag("font_size_slider")
                            )
                        }

                        Column {
                            var opacityDraft by remember(preferences.overlayOpacity) {
                                mutableFloatStateOf(preferences.overlayOpacity.coerceIn(0.75f, 1.0f))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Độ đậm nền thanh nổi", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${(opacityDraft * 100).roundToInt()}%",
                                    fontFamily = JetBrainsMonoFamily,
                                    color = ElectricCyan
                                )
                            }
                            Slider(
                                value = opacityDraft,
                                onValueChange = { opacityDraft = it },
                                onValueChangeFinished = { onOpacityChange(opacityDraft) },
                                valueRange = 0.75f..1.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = ElectricCyan,
                                    activeTrackColor = ElectricCyan
                                ),
                                modifier = Modifier.testTag("overlay_opacity_slider")
                            )
                        }
                    }
                }
            }

            item {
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
                            text = "Trợ năng cho người khiếm thính",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        SettingSwitchRow(
                            icon = Icons.Default.Vibration,
                            title = "Rung phản hồi khi có tiếng lớn",
                            subtitle = "Rung nhẹ thiết bị khi phát hiện âm thanh đột biến lúc yên tĩnh",
                            checked = preferences.hapticAlertEnabled,
                            testTag = "haptic_alert_switch",
                            onCheckedChange = onHapticToggle
                        )

                        SettingSwitchRow(
                            icon = Icons.Default.FlashOn,
                            title = "Nháy viền hổ phách cảnh báo",
                            subtitle = "Làm nổi khung viền thanh phụ đề khi có âm báo lớn",
                            checked = preferences.flashAlertEnabled,
                            testTag = "flash_alert_switch",
                            onCheckedChange = onFlashToggle
                        )

                        SettingSwitchRow(
                            icon = Icons.Default.History,
                            title = "Lưu lịch sử phụ đề trên máy",
                            subtitle = "Cho phép xem lại hội thoại và xuất file .SRT ngoại tuyến",
                            checked = preferences.saveHistoryEnabled,
                            testTag = "save_history_switch",
                            onCheckedChange = onSaveHistoryToggle
                        )

                        SettingSwitchRow(
                            icon = Icons.Default.Contrast,
                            title = "Giao diện tối Obsidian",
                            subtitle = "Tắt để chuyển sang chế độ sáng tương phản cao ban ngày",
                            checked = preferences.darkTheme,
                            testTag = "dark_theme_switch",
                            onCheckedChange = onDarkThemeToggle
                        )
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Code,
                                contentDescription = null,
                                tint = SignalAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Tối ưu cho GitHub & Build APK",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Mã nguồn dự án giữ gọn nhẹ (không nhúng tệp mô hình AI nặng vào Git). Các gói ngôn ngữ offline được tải về bộ nhớ ứng dụng theo nhu cầu. Xem tệp README.md ở thư mục gốc để đẩy lên GitHub và đóng gói APK nhanh chóng.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = SignalAmber,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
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
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SignalAmber),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun PreviewLineBadge(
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
