package com.northstream.tv.ui.mobile

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.AccentSoft
import com.northstream.tv.ui.theme.Background
import com.northstream.tv.ui.theme.BackgroundDeep
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceRaised
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.TextSecondary

/**
 * Phone theme: the same navy receiver palette as the TV UI, but with Material 3 components so
 * touch targets, text fields and navigation bars behave the way a phone user expects.
 */
private val MobileColorScheme = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF00131C),
    primaryContainer = SurfaceRaised,
    onPrimaryContainer = TextPrimary,
    secondary = AccentSoft,
    onSecondary = Color(0xFF00131C),
    secondaryContainer = SurfaceRaised,
    onSecondaryContainer = TextPrimary,
    background = Background,
    onBackground = TextPrimary,
    surface = Background,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceDark,
    onSurfaceVariant = TextSecondary,
    outline = TextMuted,
    error = Color(0xFFFF8A80),
    onError = Color(0xFF2B0000),
    scrim = BackgroundDeep,
)

@Composable
fun NorthStreamMobileTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MobileColorScheme,
        typography = Typography(),
        content = content,
    )
}
