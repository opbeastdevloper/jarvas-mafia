package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.core.ThemeMode

private val JarvisDarkColorScheme = darkColorScheme(
    primary = ArcCyan,
    onPrimary = DeepVoid,
    primaryContainer = Color(0xFF0A2E4D),
    onPrimaryContainer = ArcCyanBright,
    secondary = ArcCyanGlow,
    onSecondary = DeepVoid,
    secondaryContainer = HoloPanelHigh,
    onSecondaryContainer = IceText,
    tertiary = SignalEmerald,
    onTertiary = DeepVoid,
    error = EmergencyCrimson,
    onError = Color.White,
    errorContainer = EmergencyContainerDark,
    onErrorContainer = Color(0xFFFCA5A5),
    background = DeepVoid,
    onBackground = IceText,
    surface = ObsidianSurface,
    onSurface = IceText,
    surfaceVariant = ElevatedHolo,
    onSurfaceVariant = MistText,
    outline = HoloOutline,
    outlineVariant = HoloOutlineBright
)

private val JarvisLightColorScheme = lightColorScheme(
    primary = DaylightBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6ECFC),
    onPrimaryContainer = DaylightBlueDeep,
    secondary = DaylightBlueDeep,
    onSecondary = Color.White,
    secondaryContainer = DaylightElevated,
    onSecondaryContainer = DaylightInk,
    tertiary = Color(0xFF047857),
    onTertiary = Color.White,
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = DaylightEmergencyContainer,
    onErrorContainer = Color(0xFF991B1B),
    background = DaylightSurface,
    onBackground = DaylightInk,
    surface = DaylightCard,
    onSurface = DaylightInk,
    surfaceVariant = DaylightElevated,
    onSurfaceVariant = DaylightMuted,
    outline = DaylightOutline,
    outlineVariant = Color(0xFF9BBAD6)
)

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun JarvisTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) JarvisDarkColorScheme else JarvisLightColorScheme,
        typography = JarvisTypography,
        shapes = JarvisShapes,
        content = content
    )
}
