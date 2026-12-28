package com.lumaai.camera.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object LumaColors {
    val Background = Color(0xFF06070A)
    val Surface = Color(0xFF11141C)
    val SurfaceGlass = Color(0xCC10141D)
    val SurfaceBorder = Color(0x33FFFFFF)
    val GoldAccent = Color(0xFFF5B73B)
    val AiEmerald = Color(0xFF22C55E)
    val CyanAccent = Color(0xFF38BDF8)
    val RecordRed = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

private val LumaDarkColorScheme = darkColorScheme(
    primary = LumaColors.GoldAccent,
    secondary = LumaColors.AiEmerald,
    tertiary = LumaColors.CyanAccent,
    background = LumaColors.Background,
    surface = LumaColors.Surface,
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = LumaColors.TextPrimary,
    onSurface = LumaColors.TextPrimary
)

@Composable
fun LumaAITheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LumaDarkColorScheme,
        content = content
    )
}
