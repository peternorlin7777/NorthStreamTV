package com.northstream.tv.ui.sources

import com.northstream.tv.ui.mobile.MobileWindowClass
import com.northstream.tv.ui.mobile.mobileLayoutFor

/**
 * How the start screen arranges itself inside the window it is given.
 *
 * Two arrangements, one screen: the receiver reads the welcome copy beside its saved profiles, a
 * hand-held window reads one after the other. Which one is used is decided from the window size in
 * dp, so a rotation, a split-screen pane or a resized desktop window is just a new size.
 */
enum class SourcesLayout {
    /** Welcome copy, then the profiles beneath it, in a single scroll. */
    ONE_COLUMN,

    /** Welcome copy beside the profile list. */
    TWO_COLUMN,
}

/**
 * Chrome a two-column start screen spends outside its two columns: `Space.xxxl` on both sides and
 * `Space.xxl` between them (48 + 48 + 32 dp). Exposed so the width arithmetic below can be asserted
 * without a composition.
 */
internal const val SOURCES_TWO_COLUMN_CHROME_DP = 128f

/**
 * Which arrangement a window of [widthDp] gets.
 *
 * A television always keeps the two columns it was designed around: [television] comes from
 * [com.northstream.tv.ui.deviceForm], which asks the platform what kind of device this is (ui mode
 * and the leanback/television features) instead of guessing from a screen size or a density. A touch
 * window follows the same window classes as the rest of the phone UI ([mobileLayoutFor]): COMPACT and
 * MEDIUM have no room for two readable columns, so they stack; EXPANDED has.
 *
 * The height is deliberately not part of the decision: the one-column arrangement scrolls, and the
 * two-column one already scrolls its welcome column and keeps the trust note pinned below it.
 */
fun sourcesLayoutFor(television: Boolean, widthDp: Float): SourcesLayout {
    if (television) return SourcesLayout.TWO_COLUMN
    // The window class is a function of the width alone; the height only changes other decisions.
    val windowClass = mobileLayoutFor(widthDp, heightDp = 0f).windowClass
    return when (windowClass) {
        MobileWindowClass.COMPACT, MobileWindowClass.MEDIUM -> SourcesLayout.ONE_COLUMN
        MobileWindowClass.EXPANDED -> SourcesLayout.TWO_COLUMN
    }
}

/**
 * Width of the profile column: 40 % of the window, never narrower than 320 dp and never wider than
 * the 560 dp the cards were designed for.
 *
 * The 40 % share is what keeps the welcome column readable. With the chrome above, the welcome
 * column ends up at `window - 128 dp - this`, which is 272 dp at a 720 dp window (the 320 dp floor
 * applies), 390 dp at 864, 420 dp at 914 and 448 dp at 960 — enough for the wordmark and for two
 * actions on a line.
 */
fun profileColumnWidthDp(windowWidthDp: Float): Float =
    (windowWidthDp * 0.40f).coerceIn(320f, 560f)
