package com.voicetranslate.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object StudioTokens {
    val BgCanvas = Color(0xFF0D1117)
    val BgSurface = Color(0xFF151B24)
    val BgElevated = Color(0xFF1B2330)
    val BgInput = Color(0xFF0B0F15)
    val BgHover = Color(0xFF1E2736)

    val BorderSubtle = Color(0xFF242E3E)
    val BorderInteractive = Color(0xFF334155)

    val AccentPrimary = Color(0xFF2563EB)
    val Accent = Color(0xFF3B82F6)
    val FocusRing = Color(0xFF58A6FF)

    val TextPrimary = Color(0xFFF0F4F8)
    val TextSecondary = Color(0xFFB6C2D2)
    val TextMuted = Color(0xFF8291A6)

    val SuccessFg = Color(0xFF34D399)
    val SuccessBg = Color(0xFF0F2A1F)
    val SuccessBorder = Color(0xFF1F5E42)

    val WarningFg = Color(0xFFFBBF24)
    val WarningBg = Color(0xFF2C200B)
    val WarningBorder = Color(0xFF714B12)

    val DangerFg = Color(0xFFFCA5A5)
    val DangerBg = Color(0xFF2E1418)
    val DangerBorder = Color(0xFF7F1D1D)

    val RomanizationColor = Color(0xFFFDE68A)
}

private val StudioDarkColorScheme = darkColorScheme(
    primary = StudioTokens.Accent,
    onPrimary = Color.White,
    primaryContainer = StudioTokens.BgElevated,
    onPrimaryContainer = StudioTokens.TextPrimary,
    secondary = StudioTokens.FocusRing,
    onSecondary = Color.White,
    secondaryContainer = StudioTokens.BgHover,
    onSecondaryContainer = StudioTokens.TextPrimary,
    tertiary = StudioTokens.RomanizationColor,
    background = StudioTokens.BgCanvas,
    onBackground = StudioTokens.TextPrimary,
    surface = StudioTokens.BgCanvas,
    onSurface = StudioTokens.TextPrimary,
    surfaceVariant = StudioTokens.BgSurface,
    onSurfaceVariant = StudioTokens.TextSecondary,
    surfaceContainerLow = StudioTokens.BgSurface,
    surfaceContainer = StudioTokens.BgElevated,
    surfaceContainerHigh = StudioTokens.BgHover,
    outline = StudioTokens.BorderInteractive,
    outlineVariant = StudioTokens.BorderSubtle,
    error = StudioTokens.DangerFg,
    onError = StudioTokens.BgCanvas,
    errorContainer = StudioTokens.DangerBg,
    onErrorContainer = StudioTokens.DangerFg
)

@Composable
fun VoiceTranslateTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StudioDarkColorScheme,
        content = content
    )
}
