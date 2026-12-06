package com.northstream.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/**
 * The app theme.
 *
 * The palette itself lives in [Tokens.kt] and the type scale in [Type.kt]; this file only wires the
 * tokens into Compose for TV's `MaterialTheme`, so components that read from the theme and
 * components that read the tokens directly always agree.
 *
 * Deliberately dark only: a television is watched in a dark room and a light variant would fight
 * every poster in the catalog.
 */
private val NorthStreamColorScheme = darkColorScheme(
    primary = Accent,
    onPrimary = OnPill,
    primaryContainer = AccentDeep,
    onPrimaryContainer = TextPrimary,
    secondary = AccentSoft,
    onSecondary = OnPill,
    background = Background,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceRaised,
    onSurfaceVariant = TextSecondary,
    border = PanelEdge,
    inverseSurface = Pill,
    inverseOnSurface = OnPill,
)

@Composable
fun NorthStreamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NorthStreamColorScheme,
        content = content,
    )
}

/** Convenience for surfaces that need a translucent variant of a token. */
fun Color.onDark(alpha: Float = 0.14f): Color = copy(alpha = alpha)
