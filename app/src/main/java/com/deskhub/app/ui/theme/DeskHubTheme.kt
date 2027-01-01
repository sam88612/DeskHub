package com.deskhub.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object DeskColors {
    val PureBlack = Color(0xFF000000)
    val DeepObsidian = Color(0xFF070A10)
    val SurfaceCard = Color(0xFF121824)
    val SurfaceCardElevated = Color(0xFF1B2435)
    val AccentBlue = Color(0xFF64B5F6)
    val AccentTeal = Color(0xFF4FD1C5)
    val AccentViolet = Color(0xFFA78BFA)
    val WarnAmber = Color(0xFFFFB74D)
    val DangerRed = Color(0xFFEF5350)
    val SafeGreen = Color(0xFF66BB6A)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val DividerSubtle = Color(0xFF233044)
}

private val DeskDarkColorScheme = darkColorScheme(
    primary = DeskColors.AccentBlue,
    onPrimary = Color(0xFF061626),
    secondary = DeskColors.AccentTeal,
    onSecondary = Color(0xFF031F1D),
    tertiary = DeskColors.AccentViolet,
    background = DeskColors.DeepObsidian,
    onBackground = DeskColors.TextPrimary,
    surface = DeskColors.SurfaceCard,
    onSurface = DeskColors.TextPrimary,
    surfaceVariant = DeskColors.SurfaceCardElevated,
    onSurfaceVariant = DeskColors.TextSecondary,
    error = DeskColors.DangerRed,
    outline = DeskColors.DividerSubtle
)

private val DeskTypography = Typography(
    headlineLarge = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, color = DeskColors.TextPrimary),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = DeskColors.TextPrimary),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = DeskColors.TextPrimary),
    bodyLarge = TextStyle(fontSize = 15.sp, color = DeskColors.TextPrimary),
    bodyMedium = TextStyle(fontSize = 13.sp, color = DeskColors.TextSecondary),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = DeskColors.TextSecondary)
)

@Composable
fun DeskHubTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DeskDarkColorScheme,
        typography = DeskTypography,
        content = content
    )
}
