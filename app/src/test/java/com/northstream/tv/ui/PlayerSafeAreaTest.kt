package com.northstream.tv.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.northstream.tv.R
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.NetworkAvailability
import com.northstream.tv.playback.PlaybackController
import com.northstream.tv.playback.PlaybackEngine
import com.northstream.tv.playback.PlaybackFailure
import com.northstream.tv.playback.PlaybackFailureReason
import com.northstream.tv.playback.PlaybackNotice
import com.northstream.tv.playback.PlaybackState
import com.northstream.tv.playback.PlaybackStatus
import com.northstream.tv.ui.player.PlayerScreen
import com.northstream.tv.ui.player.safeAreaPaddingPx
import com.northstream.tv.ui.theme.NorthStreamTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Fas 12.9.2: the close button of the player has to behave like a button for both the remote and
 * the accessibility tree, in both playback states, and the overlay has to keep out of the system's
 * bands.
 *
 * Two kinds of proof live here, and they are not interchangeable:
 *
 *  - [safeAreaPaddingPx] is a pure function, so the geometry itself is tested for a three-button
 *    phone, a gesture-navigation phone, a split-screen window, a letterboxed window and a
 *    television. This is real proof of the calculation.
 *  - The Compose tests render [PlayerScreen] and hand it a known `safePadding`, so they prove that
 *    the overlay's anchors *consume* that padding and that the close button is one named,
 *    clickable node. They do not prove what Android reports on a device; that needs the emulator.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class PlayerSafeAreaTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val source = PlaylistSource(
        id = "src-1",
        name = "Test",
        type = SourceType.M3U,
        url = "http://example.test/list.m3u",
    )

    private val channel = Channel(
        id = "c1",
        name = "Kanal 1",
        number = 1,
        streamUrl = "http://example.test/stream.m3u8",
    )

    private val request: PlaybackRequest = PlaybackRequests.live(source, channel)

    /** Engine that reports whatever [PlaybackState] the test needs and records the release. */
    private class StubEngine(initial: PlaybackState) : PlaybackEngine {
        private val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<PlaybackState> = mutableState

        var released = false
        var prepared = false

        override val positionMs: Long = 0L
        override val durationMs: Long = 0L

        fun publish(next: PlaybackState) {
            mutableState.value = next
        }

        override fun prepare(request: PlaybackRequest, startPositionMs: Long) {
            prepared = true
        }

        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun selectAudioTrack(trackId: String) = Unit
        override fun selectTextTrack(trackId: String?) = Unit
        override fun onNetworkStatusChanged(availability: NetworkAvailability) = Unit
        override fun retry() = Unit
        override fun clearNotice() = Unit
        override fun release() {
            released = true
        }
    }

    private fun setPlayer(
        engine: StubEngine,
        insets: PaddingValues = PaddingValues(0.dp),
        touchFirst: Boolean = true,
        onBack: () -> Unit = {},
    ) {
        val controller = PlaybackController(engine)
        composeRule.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = request,
                    onBack = onBack,
                    controller = controller,
                    videoSurface = {},
                    modifier = Modifier.fillMaxSize(),
                    touchFirst = touchFirst,
                    safePadding = insets,
                )
            }
        }
    }

    private fun description(): String =
        composeRule.activity.getString(R.string.player_close_description)

    // ---- the button itself -------------------------------------------------

    /**
     * The name and the click action have to belong to the same semantics node. Two separate
     * assertions on `onNodeWithContentDescription` and `onNodeWithTag` would pass even when
     * Compose splits the button into an unnamed clickable node with a label underneath it, which
     * is exactly what uiautomator reported before this phase.
     */
    @Test
    fun closeButtonIsOneNamedClickableNode() {
        setPlayer(StubEngine(PlaybackState(status = PlaybackStatus.READY, isPlaying = true)))

        composeRule.onNodeWithContentDescription(description())
            .assertHasClickAction()
            .assertWidthIsAtLeast(40.dp)
            .assertHeightIsAtLeast(40.dp)
    }

    @Test
    fun closeButtonStaysInsideTheSafeContentArea() {
        val insetRight = 160.dp
        val insetTop = 40.dp
        setPlayer(
            engine = StubEngine(PlaybackState(status = PlaybackStatus.READY, isPlaying = true)),
            insets = PaddingValues(start = 0.dp, top = insetTop, end = insetRight, bottom = 0.dp),
        )

        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val close = composeRule.onNodeWithContentDescription(description())
            .getUnclippedBoundsInRoot()

        assertTrue(
            "X-knappens högerkant ${close.right} ska ligga innanför säkra ytan ${root.right - insetRight}",
            close.right <= root.right - insetRight,
        )
        assertTrue(
            "X-knappens överkant ${close.top} ska ligga under statusfältet $insetTop",
            close.top >= insetTop,
        )
        assertTrue("X-knappen ska vara kvar i bilden", close.left >= root.left)
    }

    @Test
    fun touchOnCloseClosesPlayback() {
        val engine = StubEngine(PlaybackState(status = PlaybackStatus.READY, isPlaying = true))
        var backCount = 0
        setPlayer(engine = engine, onBack = { backCount++ })

        composeRule.onNodeWithContentDescription(description()).performClick()
        composeRule.waitForIdle()

        assertTrue("X ska stänga spelaren via kontrollern", engine.released)
        assertEquals("X ska lämna spelaren genom samma stängningsväg", 1, backCount)
    }

    @Test
    fun closeButtonKeepsItsBoundsInTheFailureState() {
        val engine = StubEngine(
            PlaybackState(
                status = PlaybackStatus.IDLE,
                failure = PlaybackFailure(
                    reason = PlaybackFailureReason.HTTP,
                    codeName = "ERROR_CODE_IO_BAD_HTTP_STATUS",
                    candidateCount = 2,
                ),
            ),
        )
        setPlayer(engine)

        composeRule.onNodeWithText(
            composeRule.activity.getString(R.string.player_failed),
        ).assertExists()
        composeRule.onNodeWithContentDescription(description())
            .assertHasClickAction()
            .assertWidthIsAtLeast(40.dp)
            .assertHeightIsAtLeast(40.dp)

        composeRule.onNodeWithContentDescription(description()).performClick()
        composeRule.waitForIdle()
        assertTrue("X ska stänga även när uppspelningen har fallerat", engine.released)
    }

    /** The receiver layout keeps the X on screen without a tap and without the touch transport. */
    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun televisionKeepsTheCloseButtonWithoutTouch() {
        setPlayer(
            engine = StubEngine(PlaybackState(status = PlaybackStatus.READY, isPlaying = true)),
            touchFirst = false,
        )

        composeRule.onNodeWithContentDescription(description())
            .assertExists()
            .assertHasClickAction()
            .assertWidthIsAtLeast(40.dp)
            .assertHeightIsAtLeast(40.dp)
    }

    // ---- the rest of the overlay ------------------------------------------

    @Test
    fun bufferingPillStaysInsideTheSafeArea() {
        val insetRight = 160.dp
        setPlayer(
            engine = StubEngine(PlaybackState(status = PlaybackStatus.BUFFERING, isPlaying = false)),
            insets = PaddingValues(start = 0.dp, top = 0.dp, end = insetRight, bottom = 0.dp),
        )

        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val pill = composeRule.onNodeWithTag("player_buffering_pill")
            .getUnclippedBoundsInRoot()

        assertTrue(
            "buffrings-pillens högerkant ${pill.right} ska ligga innanför ${root.right - insetRight}",
            pill.right <= root.right - insetRight,
        )
    }

    @Test
    fun statusMessageStaysInsideTheSafeArea() {
        val insetBottom = 120.dp
        setPlayer(
            engine = StubEngine(
                PlaybackState(
                    status = PlaybackStatus.READY,
                    isPlaying = true,
                    notice = PlaybackNotice(id = 1, kind = PlaybackNotice.Kind.TRYING_NEXT_FORMAT),
                ),
            ),
            insets = PaddingValues(start = 0.dp, top = 0.dp, end = 0.dp, bottom = insetBottom),
        )

        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val message = composeRule.onNodeWithTag("player_status_message")
            .getUnclippedBoundsInRoot()

        assertTrue(
            "statusmeddelandets underkant ${message.bottom} ska ligga ovanför ${root.bottom - insetBottom}",
            message.bottom <= root.bottom - insetBottom,
        )
    }

    // ---- the calculation itself -------------------------------------------

    private fun insets(left: Int, top: Int, right: Int, bottom: Int) =
        intArrayOf(left, top, right, bottom)

    private fun bounds(left: Int, top: Int, right: Int, bottom: Int) =
        intArrayOf(left, top, right, bottom)

    /** The calculated padding for a view that *has* been measured. */
    private fun computedPadding(
        viewBounds: IntArray,
        insets: IntArray,
        frameBounds: IntArray?,
    ): IntArray = requireNotNull(safeAreaPaddingPx(viewBounds, insets, frameBounds)) {
        "en uppmätt vy ska alltid ge en beräkning"
    }

    /**
     * Three-button navigation in landscape: the window starts after the left cutout (so it reports
     * no left inset) and draws under the hidden navigation bar (132 px). The app area and the bar
     * describe the same band on the right, so taking the larger value must find exactly 132 - a sum
     * would have reserved 264 and pushed the button in towards the middle.
     */
    @Test
    fun threeButtonNavigationDoesNotDoubleCountTheReservedBand() {
        val padding = computedPadding(
            viewBounds = bounds(136, 0, 2340, 1080),
            insets = insets(0, 77, 132, 0),
            frameBounds = bounds(136, 0, 2208, 1080),
        )

        assertArrayEquals(intArrayOf(0, 77, 132, 0), padding)
    }

    /**
     * The frame can be narrower than the window (the platform already took the bar out of it). The
     * inset and the frame then describe the same 132 px band, and `maxOf` keeps it at 132 instead of
     * reserving the band twice and pushing the button in towards the middle.
     */
    @Test
    fun narrowerVisibleFrameDoesNotDoubleCountTheSameBand() {
        val padding = computedPadding(
            viewBounds = bounds(136, 0, 2340, 1080),
            insets = insets(0, 77, 132, 0),
            frameBounds = bounds(136, 0, 2208, 1080),
        )

        assertArrayEquals(intArrayOf(0, 77, 132, 0), padding)
    }

    /**
     * The right half of a split screen has a large left offset for a reason that has nothing to do
     * with the right edge. Each edge is measured against its own display edge, so the offset must
     * not become a right margin.
     */
    @Test
    fun splitScreenRightHalfGetsNoInwardMargin() {
        val padding = computedPadding(
            viewBounds = bounds(1080, 0, 2340, 1080),
            insets = insets(0, 0, 0, 0),
            frameBounds = bounds(1080, 0, 2340, 1080),
        )

        assertArrayEquals(intArrayOf(0, 0, 0, 0), padding)
    }

    /** A letterboxed window is smaller than its app area on both sides; both get the same margin. */
    @Test
    fun letterboxedWindowIsPaddedOnBothSides() {
        val padding = computedPadding(
            viewBounds = bounds(0, 0, 1920, 1080),
            insets = insets(0, 0, 0, 0),
            frameBounds = bounds(160, 0, 1760, 1080),
        )

        assertArrayEquals(intArrayOf(160, 0, 160, 0), padding)
    }

    /**
     * Gesture navigation: the side strips and the bottom handle are reported as gesture insets, not
     * as bars. They are the larger value on their edges and are not added to anything.
     */
    @Test
    fun gestureInsetsAreAppliedPerEdge() {
        val padding = computedPadding(
            viewBounds = bounds(0, 0, 1080, 2340),
            insets = insets(24, 100, 24, 60),
            frameBounds = bounds(0, 0, 1080, 2280),
        )

        assertArrayEquals(intArrayOf(24, 100, 24, 60), padding)
    }

    /** A television reports nothing at all: the overlay must not gain a margin. */
    @Test
    fun televisionGetsNoPaddingAtAll() {
        val padding = computedPadding(
            viewBounds = bounds(0, 0, 1920, 1080),
            insets = insets(0, 0, 0, 0),
            frameBounds = bounds(0, 0, 1920, 1080),
        )

        assertArrayEquals(intArrayOf(0, 0, 0, 0), padding)
    }

    /** Before the view has a window the frame is unknown; the window's insets still count. */
    @Test
    fun missingFrameFallsBackToTheWindowInsets() {
        val padding = computedPadding(
            viewBounds = bounds(0, 0, 1080, 2340),
            insets = insets(0, 100, 0, 60),
            frameBounds = null,
        )

        assertArrayEquals(intArrayOf(0, 100, 0, 60), padding)
    }

    // ---- a view that has not been measured yet ---------------------------

    /**
     * A zero-width view is not geometry. Without this guard the 0x0 rectangle made the frame reach
     * 2204 px past the view, i.e. the whole overlay inside a screen-wide right margin for the first
     * frame. The calculation must return nothing at all instead of a number.
     */
    @Test
    fun unmeasuredWidthIsNotUsedAsGeometry() {
        val padding = safeAreaPaddingPx(
            viewBounds = bounds(136, 0, 136, 1080),
            insets = insets(0, 77, 132, 0),
            frameBounds = bounds(136, 0, 2340, 1080),
        )

        assertNull("en 0 px bred vy får inte ge en beräkning", padding)
    }

    @Test
    fun unmeasuredHeightIsNotUsedAsGeometry() {
        val padding = safeAreaPaddingPx(
            viewBounds = bounds(0, 0, 2340, 0),
            insets = insets(0, 77, 132, 0),
            frameBounds = bounds(0, 0, 2340, 1080),
        )

        assertNull("en 0 px hög vy får inte ge en beräkning", padding)
    }

    /**
     * The real sequence in the player: the effect runs before the first layout (0x0, nothing
     * published), then the global layout listener runs again with the measured rectangle, which is
     * the value that reaches the overlay.
     */
    @Test
    fun firstUpdateBeforeLayoutPublishesNothingAndTheMeasuredLayoutComputesThePadding() {
        val beforeLayout = safeAreaPaddingPx(
            viewBounds = bounds(136, 0, 136, 0),
            insets = insets(0, 77, 132, 0),
            frameBounds = bounds(136, 0, 2340, 1080),
        )
        assertNull("första uppdateringen får inte publicera några marginaler", beforeLayout)

        val afterLayout = computedPadding(
            viewBounds = bounds(136, 0, 2340, 1080),
            insets = insets(0, 77, 132, 0),
            frameBounds = bounds(136, 0, 2340, 1080),
        )

        assertArrayEquals(intArrayOf(0, 77, 132, 0), afterLayout)
        assertTrue(
            "ingen marginal får vara större än vyn: ${afterLayout.toList()}",
            afterLayout[0] <= 2340 && afterLayout[1] <= 1080 &&
                afterLayout[2] <= 2340 && afterLayout[3] <= 1080,
        )
    }

    // ---- a frame that is not the window's own rectangle ------------------

    /** A frame that starts left of the view is clipped to the view: no 500 px left margin. */
    @Test
    fun frameReachingPastTheLeftEdgeIsClippedToTheView() {
        val padding = computedPadding(
            viewBounds = bounds(0, 0, 1080, 2340),
            insets = insets(24, 100, 24, 60),
            frameBounds = bounds(-500, 0, 1080, 2340),
        )

        assertArrayEquals(intArrayOf(24, 100, 24, 60), padding)
    }

    /** A frame that ends right of the view cannot create a right margin at all. */
    @Test
    fun frameReachingPastTheRightEdgeIsClippedToTheView() {
        val padding = computedPadding(
            viewBounds = bounds(0, 0, 1080, 2340),
            insets = insets(24, 100, 24, 60),
            frameBounds = bounds(0, 0, 3000, 2340),
        )

        assertArrayEquals(intArrayOf(24, 100, 24, 60), padding)
    }

    /** All four edges outside the view at once: the frame contributes nothing. */
    @Test
    fun frameReachingPastAllEdgesIsClippedToTheView() {
        val padding = computedPadding(
            viewBounds = bounds(0, 0, 1080, 2340),
            insets = insets(0, 0, 0, 0),
            frameBounds = bounds(-300, -200, 1500, 3000),
        )

        assertArrayEquals(intArrayOf(0, 0, 0, 0), padding)
    }

    /**
     * A frame that only partly overlaps the view still measures the part that is inside it: the
     * window starts at the cutout and the frame is reported from the display edge.
     */
    @Test
    fun partlyOverlappingFrameUsesOnlyThePartInsideTheView() {
        val padding = computedPadding(
            viewBounds = bounds(136, 0, 2340, 1080),
            insets = insets(0, 77, 132, 0),
            frameBounds = bounds(-100, 0, 2208, 1080),
        )

        assertArrayEquals(intArrayOf(0, 77, 132, 0), padding)
    }

    /** An empty, inside-out or disjoint frame is unknown, and then only the insets apply. */
    @Test
    fun emptyOrDisjointFrameFallsBackToTheInsets() {
        val empty = computedPadding(
            viewBounds = bounds(0, 0, 1080, 2340),
            insets = insets(24, 100, 24, 60),
            frameBounds = bounds(0, 0, 0, 0),
        )
        val disjoint = computedPadding(
            viewBounds = bounds(0, 0, 1080, 2340),
            insets = insets(24, 100, 24, 60),
            frameBounds = bounds(5000, 5000, 6000, 6000),
        )

        assertArrayEquals(intArrayOf(24, 100, 24, 60), empty)
        assertArrayEquals(intArrayOf(24, 100, 24, 60), disjoint)
    }

    /** The two configurations the guard must not change at all. */
    @Test
    fun normalBarsAndGesturesAreUnchangedByTheGuards() {
        val threeButton = computedPadding(
            viewBounds = bounds(136, 0, 2340, 1080),
            insets = insets(0, 77, 132, 0),
            frameBounds = bounds(136, 0, 2340, 1080),
        )
        val gestures = computedPadding(
            viewBounds = bounds(0, 0, 1080, 2340),
            insets = insets(24, 100, 24, 60),
            frameBounds = bounds(0, 0, 1080, 2280),
        )

        assertArrayEquals(intArrayOf(0, 77, 132, 0), threeButton)
        assertArrayEquals(intArrayOf(24, 100, 24, 60), gestures)
    }
}
