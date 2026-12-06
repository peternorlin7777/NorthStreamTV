package com.northstream.tv.ui.mobile

/**
 * How much room the touch workspace has, and what that changes.
 *
 * The phone UI used to be one layout for every touch device. A tablet, a split-screen window and a
 * rotated phone all get a different amount of space, so the workspace now asks this file instead of
 * asking the device what it is: everything is decided from the window size in dp, which is what
 * actually matters when the layout has to fit.
 *
 * The thresholds are the Material size classes (600 dp and 840 dp) because they are the widths at
 * which a two-column phone UI stops making sense. Nothing here is tied to a screen resolution: a
 * 1280×800 tablet, a 2560×1600 tablet at 2× density and a 1280 dp desktop window all land on the
 * same class.
 */
enum class MobileWindowClass {
    /** A phone in portrait, or anything narrow: one column, bottom navigation. */
    COMPACT,

    /** A small tablet, a landscape phone with room to spare, a narrow split-screen pane. */
    MEDIUM,

    /** A tablet in landscape, a large tablet in portrait, a wide desktop window. */
    EXPANDED,
}

/**
 * Everything the touch UI varies by window size. Produced by [mobileLayoutFor]; never built by hand
 * outside of tests, so a tablet can only look one way.
 *
 * Sizes are in dp so they survive any density. [contentMaxWidthDp] of 0 means "no cap".
 */
data class MobileLayout(
    val windowClass: MobileWindowClass,
    /** Content stops growing here and is centred, so nothing is stretched edge to edge. */
    val contentMaxWidthDp: Float,
    /** Columns in the poster/cover grids; calculated, never a fixed count per device. */
    val gridColumns: Int,
    /** The width the grid columns are derived from; shown here so tests can assert the maths. */
    val gridMinCardDp: Float,
    /** Poster width on the home rails. */
    val railCardWidthDp: Float,
    /** Width of a wide 16:9 card (a channel, a "continue watching" entry). */
    val channelCardWidthDp: Float,
    /**
     * A window too short for a stacked header: a landscape phone, a split-screen pane. Headers put
     * their controls on one row and drop their second line instead of leaving the cards a sliver.
     */
    val compactHeight: Boolean,
    /** Permanent navigation rail instead of the bottom bar. */
    val navigationRail: Boolean,
    /** Poster on the left, description and actions on the right. */
    val twoPaneDetail: Boolean,
)

/** Horizontal padding of a grid/list inside the content column (`Space.lg`). */
private const val CONTENT_PADDING_DP = 16f

/** Space between two grid cells (`Space.md`). */
private const val GRID_GAP_DP = 12f

private const val RAIL_MIN_WIDTH_DP = 600f
private const val EXPANDED_MIN_WIDTH_DP = 840f

/**
 * A rail needs vertical room for five destinations plus settings; a landscape phone does not have
 * it, and squeezing the rail in would leave the content with less height than the bottom bar costs.
 */
private const val RAIL_MIN_HEIGHT_DP = 480f

/**
 * The two-pane detail needs a full poster column next to a readable text column. A tablet in
 * portrait (800 dp) has exactly that; anything narrower would squeeze the text to a ribbon.
 */
private const val TWO_PANE_MIN_WIDTH_DP = 800f

private const val TWO_PANE_MIN_HEIGHT_DP = 600f

/**
 * The layout for a window of [widthDp] × [heightDp].
 *
 * Pure arithmetic on purpose: it is the one place a tablet layout is decided, so it can be tested
 * without a device, and a resize (rotation, split-screen, a desktop window being dragged) simply
 * produces a new value.
 */
fun mobileLayoutFor(widthDp: Float, heightDp: Float): MobileLayout {
    val width = widthDp.coerceAtLeast(0f)
    val height = heightDp.coerceAtLeast(0f)

    val windowClass = when {
        width < RAIL_MIN_WIDTH_DP -> MobileWindowClass.COMPACT
        width < EXPANDED_MIN_WIDTH_DP -> MobileWindowClass.MEDIUM
        else -> MobileWindowClass.EXPANDED
    }

    val contentMaxWidth = when (windowClass) {
        MobileWindowClass.COMPACT -> 0f
        MobileWindowClass.MEDIUM -> 840f
        MobileWindowClass.EXPANDED -> 1120f
    }
    val gridWidth = if (contentMaxWidth > 0f) minOf(width, contentMaxWidth) else width

    val minCard = when (windowClass) {
        MobileWindowClass.COMPACT -> 112f
        MobileWindowClass.MEDIUM -> 140f
        MobileWindowClass.EXPANDED -> 168f
    }
    val maxColumns = if (windowClass == MobileWindowClass.COMPACT) 4 else 6

    return MobileLayout(
        windowClass = windowClass,
        contentMaxWidthDp = contentMaxWidth,
        gridColumns = gridColumnsFor(gridWidth, minCard, maxColumns),
        gridMinCardDp = minCard,
        railCardWidthDp = when (windowClass) {
            MobileWindowClass.COMPACT -> 132f
            MobileWindowClass.MEDIUM -> 148f
            MobileWindowClass.EXPANDED -> 168f
        },
        channelCardWidthDp = when (windowClass) {
            MobileWindowClass.COMPACT -> 210f
            MobileWindowClass.MEDIUM -> 236f
            MobileWindowClass.EXPANDED -> 264f
        },
        compactHeight = height < RAIL_MIN_HEIGHT_DP,
        navigationRail = width >= RAIL_MIN_WIDTH_DP && height >= RAIL_MIN_HEIGHT_DP,
        // Width alone is not enough: a landscape phone is wide but too short to stand a poster
        // column next to the text.
        twoPaneDetail = width >= TWO_PANE_MIN_WIDTH_DP && height >= TWO_PANE_MIN_HEIGHT_DP,
    )
}

/**
 * How many cards of at least [minCardDp] fit in [widthDp], given the grid's padding and gap.
 *
 * This is the same arithmetic as `GridCells.Adaptive`, with a hard ceiling: adaptive alone would
 * keep adding narrow columns on a wide screen, which is exactly what a tablet layout must not do.
 */
internal fun gridColumnsFor(
    widthDp: Float,
    minCardDp: Float,
    maxColumns: Int,
    horizontalPaddingDp: Float = CONTENT_PADDING_DP,
    gapDp: Float = GRID_GAP_DP,
): Int {
    if (widthDp <= 0f || minCardDp <= 0f) return 1
    val usable = widthDp - 2 * horizontalPaddingDp
    val fit = ((usable + gapDp) / (minCardDp + gapDp)).toInt()
    return fit.coerceIn(1, maxColumns)
}
