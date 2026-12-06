package com.northstream.tv.ui.mobile

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.sp
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.AccentDeep
import com.northstream.tv.ui.theme.AccentSoft
import com.northstream.tv.ui.theme.Background
import com.northstream.tv.ui.theme.BackgroundDeep
import com.northstream.tv.ui.theme.Danger
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.PanelEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceElevated
import com.northstream.tv.ui.theme.SurfaceRaised
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.TextSecondary
import com.northstream.tv.ui.theme.Type

/**
 * Phone and tablet theme: the same ink-and-cyan design system as the television workspace, wired
 * into Material 3 so text fields, dialogs and menus keep the touch behaviour a phone user expects.
 *
 * The typography is the shared [Type] scale, not Material's defaults: that is what makes a title on
 * a phone look like the same product as a title on the TV instead of like a stock Material app.
 */
private val MobileColorScheme = darkColorScheme(
    primary = Accent,
    onPrimary = OnPill,
    primaryContainer = AccentDeep,
    onPrimaryContainer = TextPrimary,
    secondary = AccentSoft,
    onSecondary = OnPill,
    secondaryContainer = SurfaceRaised,
    onSecondaryContainer = TextPrimary,
    background = Background,
    onBackground = TextPrimary,
    surface = Background,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceDark,
    onSurfaceVariant = TextSecondary,
    surfaceContainerHigh = SurfaceRaised,
    surfaceContainerHighest = SurfaceElevated,
    outline = PanelEdge,
    outlineVariant = PanelEdge,
    error = Danger,
    onError = BackgroundDeep,
    scrim = BackgroundDeep,
)

private val MobileTypography = Typography(
    headlineLarge = Type.title.copy(fontSize = 34.sp, lineHeight = 40.sp),
    headlineMedium = Type.title,
    headlineSmall = Type.headline,
    titleLarge = Type.headline,
    titleMedium = Type.section,
    titleSmall = Type.cardTitle,
    bodyLarge = Type.body.copy(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = Type.body,
    bodySmall = Type.caption,
    labelLarge = Type.button,
    labelMedium = Type.buttonSmall,
    labelSmall = Type.numeric.copy(fontSize = 11.sp),
)

private val MobileShapes = Shapes(
    extraSmall = RoundedCornerShape(Radius.xs),
    small = RoundedCornerShape(Radius.sm),
    medium = RoundedCornerShape(Radius.md),
    large = RoundedCornerShape(Radius.lg),
    extraLarge = RoundedCornerShape(Radius.xl),
)

@Composable
fun NorthStreamMobileTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MobileColorScheme,
        typography = MobileTypography,
        shapes = MobileShapes,
        content = content,
    )
}
