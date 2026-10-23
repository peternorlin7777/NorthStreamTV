package com.northstream.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/** Light blue accent used for playing state, progress and highlights. */
val Accent = Color(0xFF4FC3F7)
val AccentSoft = Color(0xFF9BDCFF)

/** Receiver background: near-black navy, the way a set-top box paints its chrome. */
val Background = Color(0xFF050E17)
val BackgroundDeep = Color(0xFF02070C)

/** Panels: the channel list, info column and dialogs sit on these. */
val SurfaceDark = Color(0xFF0B2133)
val SurfaceRaised = Color(0xFF16374E)
val PanelEdge = Color(0x33FFFFFF)

/** Selection: a solid white pill with dark text, as in the reference receiver UI. */
val Pill = Color(0xFFF4F7FA)
val OnPill = Color(0xFF071A29)

val TextPrimary = Color(0xFFF2F6FA)
val TextSecondary = Color(0xFFC2D3E0)
val TextMuted = Color(0xFF8AA3B6)

/** Scrim painted over the home artwork so the rail and text stay readable. */
val ArtworkScrim = Color(0xE6050E17)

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
