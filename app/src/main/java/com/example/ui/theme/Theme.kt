package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val EchoCapDarkColorScheme = darkColorScheme(
    primary = SignalAmber,
    onPrimary = OnSignalAmber,
    primaryContainer = SignalAmberContainer,
    onPrimaryContainer = SignalAmberLight,
    secondary = ElectricCyan,
    onSecondary = ObsidianBackground,
    secondaryContainer = ElectricCyanContainer,
    onSecondaryContainer = ElectricCyanSoft,
    tertiary = EmeraldReady,
    onTertiary = ObsidianBackground,
    tertiaryContainer = EmeraldReadyContainer,
    onTertiaryContainer = EmeraldReady,
    error = AlertCoral,
    onError = TextPrimary,
    errorContainer = AlertCoralContainer,
    onErrorContainer = AlertCoral,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = GlassPanelSurface,
    onSurfaceVariant = TextSecondary,
    outline = SubtleBorder,
    outlineVariant = SubtleBorder
)

private val EchoCapLightColorScheme = lightColorScheme(
    primary = DaylightPrimary,
    onPrimary = DaylightSurface,
    primaryContainer = SignalAmberLight,
    onPrimaryContainer = OnSignalAmber,
    secondary = DaylightSecondary,
    onSecondary = DaylightSurface,
    secondaryContainer = ElectricCyanSoft,
    onSecondaryContainer = ElectricCyanContainer,
    tertiary = EmeraldReady,
    onTertiary = DaylightSurface,
    error = AlertCoral,
    onError = DaylightSurface,
    background = DaylightBackground,
    onBackground = DaylightTextPrimary,
    surface = DaylightSurface,
    onSurface = DaylightTextPrimary,
    surfaceVariant = DaylightSurfaceVariant,
    onSurfaceVariant = DaylightTextSecondary,
    outline = DaylightTextSecondary
)

val EchoCapShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun EchoCapTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) EchoCapDarkColorScheme else EchoCapLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = EchoCapTypography,
        shapes = EchoCapShapes,
        content = content
    )
}
