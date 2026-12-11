package com.example.overlay

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.R
import com.example.model.AUTO_DETECT_LANGUAGE_CODE
import com.example.model.AudioSourceMode
import com.example.model.CaptionPreferences
import com.example.model.CaptionSessionState
import com.example.model.CaptureStatus
import com.example.model.SoundCueType
import com.example.service.CaptionSessionBus
import com.example.ui.theme.EchoCapTheme
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricCyanSoft
import com.example.ui.theme.InterFamily
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SignalAmber
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

private const val TAG = "FloatingCaptionOverlay"

private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun onCreate() {
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }
}

class FloatingCaptionOverlay(
    private val context: Context,
    private val preferencesFlow: StateFlow<CaptionPreferences>,
    private val onTogglePause: () -> Unit,
    private val onStopRequested: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var composeView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var overlayLayoutParams: WindowManager.LayoutParams? = null

    fun show() {
        // Compose/WMS calls must happen on the thread that owns the window. show()/dismiss() are
        // reachable from the service's background coroutines, so hop to main here instead of
        // relying on every caller.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { show() }
            return
        }
        if (composeView != null) return
        if (!Settings.canDrawOverlays(context)) {
            CaptionSessionBus.setOverlayAttached(false)
            return
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val density = context.resources.displayMetrics.density
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (56 * density).roundToInt()
        }

        val owner = OverlayLifecycleOwner().apply { onCreate() }
        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val session by CaptionSessionBus.state.collectAsStateWithLifecycle()
                val prefs by preferencesFlow.collectAsStateWithLifecycle()
                EchoCapTheme(darkTheme = true) {
                    FloatingCaptionCard(
                        session = session,
                        prefs = prefs,
                        onDragDeltaY = { deltaY ->
                            val currentParams = overlayLayoutParams ?: return@FloatingCaptionCard
                            currentParams.y = (currentParams.y - deltaY.roundToInt())
                                .coerceIn(12, (context.resources.displayMetrics.heightPixels * 0.72f).roundToInt())
                            runCatching {
                                windowManager.updateViewLayout(this, currentParams)
                            }
                        },
                        onToggleMinimize = { CaptionSessionBus.toggleOverlayMinimized() },
                        onTogglePause = onTogglePause,
                        onOpenApp = {
                            val openIntent = Intent(context, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            }
                            context.startActivity(openIntent)
                        },
                        onClose = onStopRequested
                    )
                }
            }
        }

        try {
            windowManager.addView(view, params)
            composeView = view
            lifecycleOwner = owner
            overlayLayoutParams = params
            CaptionSessionBus.setOverlayAttached(true)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach overlay window", e)
            owner.onDestroy()
            CaptionSessionBus.setOverlayAttached(false)
        }
    }

    fun dismiss() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { dismiss() }
            return
        }
        val view = composeView ?: return
        try {
            windowManager.removeViewImmediate(view)
        } catch (e: Exception) {
            // Previously swallowed, which left an orphaned caption window on screen while the
            // service believed the overlay was gone.
            Log.e(TAG, "Failed to remove overlay window", e)
        }
        runCatching { lifecycleOwner?.onDestroy() }
        composeView = null
        lifecycleOwner = null
        overlayLayoutParams = null
        CaptionSessionBus.setOverlayAttached(false)
    }
}

@Composable
private fun FloatingCaptionCard(
    session: CaptionSessionState,
    prefs: CaptionPreferences,
    onDragDeltaY: (Float) -> Unit,
    onToggleMinimize: () -> Unit,
    onTogglePause: () -> Unit,
    onOpenApp: () -> Unit,
    onClose: () -> Unit
) {
    val latestCommitted = session.segments.lastOrNull()
    val pausedText = stringResource(R.string.overlay_paused)
    val listeningText = stringResource(
        if (session.activeSource == AudioSourceMode.MICROPHONE) R.string.overlay_listening_mic
        else R.string.overlay_listening_system
    )

    val primaryText = when {
        session.partialText.isNotBlank() -> session.partialText
        latestCommitted != null -> latestCommitted.originalText
        session.status == CaptureStatus.PAUSED -> pausedText
        else -> listeningText
    }

    val secondaryTranslation = if (prefs.bilingualEnabled) {
        latestCommitted?.translatedText?.takeIf { it.isNotBlank() }
    } else null

    val detectedLang = session.detectedSourceLanguage
        ?: latestCommitted?.sourceLanguage?.takeIf { it != AUTO_DETECT_LANGUAGE_CODE }
        ?: prefs.sourceLanguageCode.takeIf { it != AUTO_DETECT_LANGUAGE_CODE }

    val languagePairLabel = when {
        detectedLang != null && prefs.bilingualEnabled && detectedLang != prefs.targetLanguageCode ->
            "${detectedLang.uppercase()} → ${prefs.targetLanguageCode.uppercase()}"
        detectedLang != null -> detectedLang.uppercase()
        else -> stringResource(R.string.overlay_language_auto)
    }

    val borderColor by animateColorAsState(
        targetValue = when {
            session.isLoudAlertActive && prefs.flashAlertEnabled -> SignalAmber
            session.status == CaptureStatus.PAUSED -> Color(0xFF475569)
            else -> Color(0xFF334155)
        },
        animationSpec = tween(180),
        label = "overlayBorder"
    )

    val containerBg = Color(0xFF090C10).copy(alpha = prefs.overlayOpacity.coerceIn(0.75f, 1.0f))

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        if (session.isOverlayMinimized) {
            Surface(
                onClick = onToggleMinimize,
                color = containerBg,
                shape = CircleShape,
                border = BorderStroke(1.5.dp, borderColor),
                shadowElevation = 10.dp,
                modifier = Modifier.pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDragDeltaY(dragAmount.y)
                    }
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiniWaveformBars(bars = session.spectrumBars, active = session.status == CaptureStatus.RUNNING)
                    Text(
                        text = languagePairLabel,
                        color = Color.White,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                    Icon(
                        imageVector = Icons.Default.ExpandLess,
                        contentDescription = "Mở rộng phụ đề",
                        tint = SignalAmber,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else {
            Surface(
                color = containerBg,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    width = if (session.isLoudAlertActive && prefs.flashAlertEnabled) 2.dp else 1.2.dp,
                    color = borderColor
                ),
                shadowElevation = 16.dp,
                modifier = Modifier
                    .widthIn(max = 580.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 12.dp)
                ) {
                    // Header row: drag handle, waveform, language pair + sound cue pill, actions
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    onDragDeltaY(dragAmount.y)
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragHandle,
                            contentDescription = "Kéo để đổi vị trí thanh phụ đề",
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        MiniWaveformBars(
                            bars = session.spectrumBars,
                            active = session.status == CaptureStatus.RUNNING
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusAndLangPill(
                            languagePairLabel = languagePairLabel,
                            cue = session.soundCue,
                            latencyMs = session.latencyMs
                        )
                        Spacer(modifier = Modifier.weight(1f))

                        IconButton(
                            onClick = onTogglePause,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = if (session.status == CaptureStatus.PAUSED) {
                                    Icons.Default.PlayArrow
                                } else {
                                    Icons.Default.Pause
                                },
                                contentDescription = if (session.status == CaptureStatus.PAUSED) "Tiếp tục" else "Tạm dừng",
                                tint = SignalAmber,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onOpenApp,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInNew,
                                contentDescription = "Mở EchoCap",
                                tint = Color(0xFFCBD5E1),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = onToggleMinimize,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ExpandMore,
                                contentDescription = "Thu gọn",
                                tint = Color(0xFFCBD5E1),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Tắt phụ đề trực tiếp",
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    HorizontalDivider(
                        color = Color(0xFF1E293B),
                        thickness = 0.8.dp,
                        modifier = Modifier.padding(end = 6.dp, bottom = 8.dp)
                    )

                    // Row 1: GỐC
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 6.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LineBadge(
                            label = stringResource(R.string.overlay_source_label),
                            bgColor = Color(0xFF1E293B),
                            textColor = Color(0xFFE2E8F0)
                        )
                        Text(
                            text = primaryText,
                            color = Color.White,
                            fontFamily = InterFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = prefs.fontSizeSp.sp,
                            lineHeight = (prefs.fontSizeSp * 1.32f).sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Row 2: DỊCH
                    if (!secondaryTranslation.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 6.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LineBadge(
                                label = stringResource(R.string.overlay_translation_label),
                                bgColor = Color(0xFF082F49),
                                textColor = ElectricCyan
                            )
                            Text(
                                text = secondaryTranslation,
                                color = ElectricCyanSoft,
                                fontFamily = InterFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = (prefs.fontSizeSp - 1.5f).coerceAtLeast(13f).sp,
                                lineHeight = (prefs.fontSizeSp * 1.26f).sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LineBadge(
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
private fun MiniWaveformBars(bars: List<Float>, active: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.height(16.dp)
    ) {
        bars.forEach { level ->
            val targetHeight by animateDpAsState(
                targetValue = if (active) (4 + (level * 12)).dp else 4.dp,
                animationSpec = tween(70),
                label = "barHeight"
            )
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(targetHeight)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (active) ElectricCyan else Color(0xFF64748B))
            )
        }
    }
}

@Composable
private fun StatusAndLangPill(
    languagePairLabel: String,
    cue: SoundCueType,
    latencyMs: Long
) {
    val icon = when (cue) {
        SoundCueType.MUSIC -> Icons.Default.MusicNote
        SoundCueType.LOUD_ALERT -> Icons.Default.NotificationsActive
        else -> Icons.Default.GraphicEq
    }
    val tint = when (cue) {
        SoundCueType.MUSIC -> ElectricCyan
        SoundCueType.LOUD_ALERT, SoundCueType.SPEECH -> SignalAmber
        else -> Color(0xFF64748B)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF141923))
            .border(0.6.dp, Color(0xFF2B3548), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = cue.badgeLabelVi,
            tint = tint,
            modifier = Modifier.size(12.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        val text = if (latencyMs > 0L) "$languagePairLabel • ${latencyMs}ms" else languagePairLabel
        Text(
            text = text,
            color = Color(0xFFE2E8F0),
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.sp,
            maxLines = 1
        )
    }
}
