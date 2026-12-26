package com.safonov.yamatv14.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Yam {
    val Background = Color(0xFF0B0D12)
    val Surface = Color(0xFF16181E)
    val SurfaceHigh = Color(0xFF22252D)
    val Accent = Color(0xFFFFCC00)
    val TextPrimary = Color(0xFFF4F6FA)
    val TextSecondary = Color(0xFFA8ADB8)
    val Love = Color(0xFFFF5C7A)
}

private val DarkColors = darkColorScheme(
    primary = Yam.Accent,
    onPrimary = Color(0xFF15130A),
    background = Yam.Background,
    onBackground = Yam.TextPrimary,
    surface = Yam.Surface,
    onSurface = Yam.TextPrimary,
    surfaceVariant = Yam.SurfaceHigh,
    onSurfaceVariant = Yam.TextSecondary
)

@Composable
fun YamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = Typography(),
        content = content
    )
}
