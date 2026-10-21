package com.northstream.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

val Accent = Color(0xFF4FC3F7)
val Background = Color(0xFF0B0F14)
val SurfaceDark = Color(0xFF141A21)
val SurfaceRaised = Color(0xFF1E2833)
val TextPrimary = Color(0xFFE6EDF3)
val TextSecondary = Color(0xFFB8C6D3)
val TextMuted = Color(0xFF8FA3B3)

private val NorthStreamColorScheme = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF00131C),
    secondary = Color(0xFF80CBC4),
    background = Background,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary,
)

/** TV-first dark theme. Compose for TV's MaterialTheme is used throughout the app. */
@Composable
fun NorthStreamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NorthStreamColorScheme,
        content = content,
    )
}
