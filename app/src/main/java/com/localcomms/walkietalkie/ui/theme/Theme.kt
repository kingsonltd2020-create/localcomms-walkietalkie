package com.localcomms.walkietalkie.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object TacticalColors {
    val DeepSlate = Color(0xFF0B1117)
    val SlateSurface = Color(0xFF151E28)
    val SlateElevated = Color(0xFF1C2836)
    val SlateBorder = Color(0xFF2B3A4D)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    val RadioGreen = Color(0xFF10B981)
    val RadioGreenSurface = Color(0xFF064E3B)
    val TransmitRed = Color(0xFFEF4444)
    val TransmitAmber = Color(0xFFF59E0B)
    val TransmitSurface = Color(0xFF451A03)
    val OffGray = Color(0xFF475569)
}

private val TacticalDarkColorScheme = darkColorScheme(
    primary = TacticalColors.RadioGreen,
    onPrimary = Color(0xFF032318),
    secondary = TacticalColors.TransmitAmber,
    onSecondary = Color(0xFF281600),
    error = TacticalColors.TransmitRed,
    background = TacticalColors.DeepSlate,
    onBackground = TacticalColors.TextPrimary,
    surface = TacticalColors.SlateSurface,
    onSurface = TacticalColors.TextPrimary,
    surfaceVariant = TacticalColors.SlateElevated,
    onSurfaceVariant = TacticalColors.TextSecondary,
    outline = TacticalColors.SlateBorder
)

private val TacticalTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp
    )
)

@Composable
fun LocalCommsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TacticalDarkColorScheme,
        typography = TacticalTypography,
        content = content
    )
}
