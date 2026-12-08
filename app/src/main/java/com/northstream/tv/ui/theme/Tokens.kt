package com.northstream.tv.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * NorthStream design tokens.
 *
 * One source of truth for the whole app: every screen and component reads its colours, spacing,
 * radii and gradients here instead of inventing local values. That is what keeps the television
 * workspace, the phone flows and the player looking like one product, and it is why a change here
 * lands everywhere at once.
 *
 * The palette is a deep ink navy with a single cyan accent and a warm gold for ratings. Nothing is
 * pure black or pure white: a receiver is watched in a dark room, and #000 on an OLED panel makes
 * every edge look like a hole.
 */

// --- Accent -----------------------------------------------------------------------------------

/** Primary accent. Used for focus, playing state, progress and the brand mark. */
val Accent = Color(0xFF52D3F6)

/** Lighter accent for text that sits on dark glass. */
val AccentSoft = Color(0xFFA7E8FB)

/** Deep accent used as the far end of primary gradients. */
val AccentDeep = Color(0xFF1F7FA6)

/** Warm gold for ratings and award badges. */
val Rating = Color(0xFFFFC46B)

// --- Backgrounds ------------------------------------------------------------------------------

/** App background: near-black ink, slightly blue. */
val Background = Color(0xFF060A11)

/** The deepest layer, used behind video and behind the rail. */
val BackgroundDeep = Color(0xFF02050A)

/** Panel surface: channel lists, info columns, cards without artwork. */
val SurfaceDark = Color(0xFF0C141F)

/** Raised surface: hovered rows, chips, controls. */
val SurfaceRaised = Color(0xFF16212F)

/** The highest surface: sheets, the player menu, dialogs. */
val SurfaceElevated = Color(0xFF1C2A3B)

/** Hairline on top of a surface. */
val PanelEdge = Color(0x1FFFFFFF)

/** Stronger hairline for the outline of a focused or selected surface. */
val PanelEdgeStrong = Color(0x40FFFFFF)

/** Divider between rows. */
val Divider = Color(0x14FFFFFF)

/** Scrim painted over artwork so rail and copy stay readable. */
val ArtworkScrim = Color(0xF2060A11)

/** Glass fill for the floating player bar and the track panel. */
val Glass = Color(0xE60B131E)

/** Glass border. */
val GlassEdge = Color(0x33FFFFFF)

// --- Selection --------------------------------------------------------------------------------

/** Selection: a solid near-white pill with ink text, the receiver's selection language. */
val Pill = Color(0xFFF5F8FC)

/** Text on [Pill]. */
val OnPill = Color(0xFF04070C)

// --- Text -------------------------------------------------------------------------------------

val TextPrimary = Color(0xFFF4F7FB)
val TextSecondary = Color(0xFFB9C7D6)
val TextMuted = Color(0xFF7E8FA3)

// --- Semantic ---------------------------------------------------------------------------------

val Success = Color(0xFF86E3A6)
val Warning = Color(0xFFFFCF6B)
val Danger = Color(0xFFFF8A80)

// --- Gradients --------------------------------------------------------------------------------

/** The app backdrop: two soft pools of light over ink, never a flat fill. */
val BackdropBrush: Brush = Brush.radialGradient(
    colors = listOf(Color(0xFF10263A), Background, BackgroundDeep),
    radius = 2200f,
)

/** Fades the bottom of a hero or poster row into the background. */
val BottomFade: Brush = Brush.verticalGradient(
    0f to Color.Transparent,
    0.72f to Color.Transparent,
    1f to Background,
)

/** Left-to-right scrim used over hero artwork. */
val HeroScrim: Brush = Brush.horizontalGradient(
    0f to Background.copy(alpha = 0.97f),
    0.45f to Background.copy(alpha = 0.82f),
    1f to Color.Transparent,
)

/** Fill for primary buttons. */
val PrimaryButtonBrush: Brush = Brush.verticalGradient(
    listOf(Accent, AccentDeep),
)

/** Thin highlight used as a top edge on glass surfaces. */
val GlassHighlight: Brush = Brush.verticalGradient(
    listOf(Color(0x1FFFFFFF), Color(0x00FFFFFF)),
)

// --- Spacing ----------------------------------------------------------------------------------

/**
 * 4 dp rhythm. Panes use `lg` for their outer padding and `md` between related blocks, which gives
 * every screen the same breathing room on a television at three metres.
 */
object Space {
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 24.dp
    val xxl: Dp = 32.dp
    val xxxl: Dp = 48.dp

    /** Standard pane padding: enough for a focus ring to breathe without a double border. */
    val pane: Dp = 24.dp
}

// --- Shape ------------------------------------------------------------------------------------

/** Corner radii. The app is soft but not bubbly: 12–18 dp on containers, full pills for actions. */
object Radius {
    val xs: Dp = 6.dp
    val sm: Dp = 10.dp
    val md: Dp = 14.dp
    val lg: Dp = 18.dp
    val xl: Dp = 24.dp
    val pill: Dp = 999.dp
}

// --- Cards ------------------------------------------------------------------------------------

/**
 * Geometry of the content cards, in one place.
 *
 * A poster is the same size in Hem, Favoriter, Filmer and Serier; the caller picks the shape and
 * the component owns the number. The two insets are what make the artwork the same size on every
 * rail: 164 − 2×4 = 156 dp of poster, 240 − 2×6 = 228 dp of wide card. Both were the sizes the
 * television UI already drew before the tokens existed, so no card moves when it reads them.
 */
object CardSize {
    /** Width of a 2:3 poster card on a television rail or in a grid. */
    val poster: Dp = 164.dp

    /** Width of a 16:9 card: a channel logo, or a saved group. */
    val wide: Dp = 240.dp

    /** Inset inside a poster card. 4 dp keeps the 156 dp artwork Hem and Filmer already draw. */
    val posterInset: Int = 4

    /**
     * Inset inside a wide card. 6 dp is the value `MediaCard` has always used, and it is kept so
     * every wide card keeps its 228 dp artwork. It is intentionally not a `Space` step: it is the
     * card's own geometry, not a spacing choice.
     */
    val wideInset: Int = 6
}

/** Artwork shapes. Posters are portrait, channel and group artwork is landscape. */
object CardRatio {
    /** 2:3 poster. */
    const val poster: Float = 2f / 3f

    /** 16:9 wide card. */
    const val wide: Float = 16f / 9f
}

// --- Motion -----------------------------------------------------------------------------------

/**
 * Timing for every transition in the app.
 *
 * Short on purpose: a television interface is driven with a D-pad at arm's length, and anything
 * above ~220 ms starts to feel like the box is thinking. Tests never depend on these values, and
 * all of them are finite, so no test can wait on a running animation.
 */
object Motion {
    const val FOCUS_MS = 140
    const val QUICK_MS = 120
    const val STANDARD_MS = 200
    const val EMPHASIS_MS = 260

    /** How far a focused card lifts, as a scale. Subtle: posters must not jump out of the row. */
    const val FOCUS_SCALE = 1.035f

    /** Focus scale for buttons and pills. */
    const val BUTTON_FOCUS_SCALE = 1.05f

    /** Alpha of the content fade when a section changes. */
    const val SECTION_ENTER_ALPHA = 0.35f
}
