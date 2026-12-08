package com.northstream.tv.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.northstream.tv.R
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.player.Media3PlayerScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Phase 12.6c: the phone's accumulating tap seek, driven through the real player overlay.
 *
 * The gestures are real touch input, the seeks go through `PlaybackController.seekTo`, and the
 * recording player is the same fake every other player test uses. These tests prove that only the
 * first press waits for a second one, that every press after it adds a step without another double
 * tap, that a quiet second ends the series, that a single press still toggles the overlay
 * immediately, and that live, an unseekable film, the tracks panel and the television get nothing.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class PlayerDoubleTapSeekTest {

    private companion object {
        const val DURATION_MS = 7_200_000L
    }

    /** One physical press: how long the finger stays down, and the air before it. */
    private data class Press(
        val xFraction: Float,
        val holdMs: Long = 40L,
        val pauseBeforeMs: Long = 80L,
    )

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val channel = Channel(
        id = "xt_101",
        name = "Sportkanalen",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
        groupTitle = "Sport",
        sourceId = "xt",
        providerId = "101",
    )

    private val movie = Movie(
        id = "vod_501",
        name = "Testfilm",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
        groupTitle = "Action",
    )

    private var backCount = 0

    private fun player(durationMs: Long = DURATION_MS, seekable: Boolean = true) =
        RecordingPlayer(Looper.getMainLooper()).apply {
            this.durationMs = durationMs
            this.seekable = seekable
        }

    private fun render(
        request: PlaybackRequest,
        player: RecordingPlayer = player(),
        touchFirst: Boolean = true,
    ): RecordingPlayer {
        backCount = 0
        compose.setContent {
            NorthStreamTheme {
                Media3PlayerScreen(
                    request = request,
                    onBack = { backCount++ },
                    playerFactory = { player },
                    videoSurface = { },
                    touchFirst = touchFirst,
                )
            }
        }
        compose.waitForIdle()
        readDuration()
        return player
    }

    /** The overlay reads the position and the duration once a second; the rail appears after that. */
    private fun readDuration(extraMs: Long = 1_500L) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(extraMs))
        compose.mainClock.advanceTimeBy(extraMs)
        compose.waitForIdle()
    }

    /**
     * Sends the presses in one gesture, in event time: the pause before a press is the time the
     * finger was off the screen, and a hold is the time it stayed down.
     */
    private fun gestures(vararg presses: Press) {
        compose.onNodeWithTag("player_surface").performTouchInput {
            presses.forEachIndexed { index, press ->
                if (index > 0) advanceEventTime(press.pauseBeforeMs)
                down(Offset(width * press.xFraction, height / 2f))
                advanceEventTime(press.holdMs)
                up()
            }
        }
        compose.waitForIdle()
    }

    /** Presses in the steady rhythm: 0.2 is the left half of the video, 0.8 the right one. */
    private fun taps(vararg xFractions: Float) {
        gestures(*xFractions.map { Press(it) }.toTypedArray())
    }

    private fun tap(xFraction: Float) = taps(xFraction)

    private fun assertFeedback(stringRes: Int, seconds: Int) {
        compose.onNodeWithTag("seek_feedback")
            .assertTextEquals(compose.activity.getString(stringRes, seconds))
    }

    /**
     * The fake player advances its own clock by a millisecond or two per state snapshot, so the
     * recorded targets are compared with a negligible tolerance instead of exactly.
     */
    private fun assertSeeks(player: RecordingPlayer, vararg expected: Long) {
        assertEquals(
            "the seeks were ${player.seekPositions}",
            expected.size,
            player.seekPositions.size,
        )
        expected.forEachIndexed { index, value ->
            val actual = player.seekPositions[index]
            assertTrue(
                "seek $index should be $value ms but was $actual ms",
                kotlin.math.abs(actual - value) <= 5L,
            )
        }
    }

    private fun assertLastSeek(player: RecordingPlayer, expected: Long) {
        val actual = player.seekPositions.lastOrNull()
        assertTrue(
            "the last seek should be $expected ms but was $actual ms",
            actual != null && kotlin.math.abs(actual - expected) <= 5L,
        )
    }

    // --- the two sides and the press table ------------------------------------

    @Test
    fun `a left double tap seeks fifteen seconds back`() {
        val player = render(PlaybackRequests.movie(movie))
        // The fake's clock advances with every overlay read, so the base is pinned right before the
        // gesture instead of a second earlier.
        player.moveTo(120_000L)

        taps(0.2f, 0.2f)

        assertSeeks(player, 105_000L)
        assertFeedback(R.string.player_seek_feedback_back, 15)
    }

    @Test
    fun `a right double tap seeks fifteen seconds forward`() {
        val player = render(PlaybackRequests.movie(movie))
        player.moveTo(120_000L)

        taps(0.8f, 0.8f)

        assertSeeks(player, 135_000L)
        assertFeedback(R.string.player_seek_feedback_forward, 15)
    }

    @Test
    fun `seven right presses add up to ninety seconds`() {
        val player = render(PlaybackRequests.movie(movie))
        player.moveTo(600_000L)

        taps(0.8f, 0.8f, 0.8f, 0.8f, 0.8f, 0.8f, 0.8f)

        assertSeeks(player, 615_000L, 630_000L, 645_000L, 660_000L, 675_000L, 690_000L)
        assertFeedback(R.string.player_seek_feedback_forward, 90)
    }

    @Test
    fun `seven left presses add up to ninety seconds back`() {
        val player = render(PlaybackRequests.movie(movie))
        player.moveTo(600_000L)

        taps(0.2f, 0.2f, 0.2f, 0.2f, 0.2f, 0.2f, 0.2f)

        assertSeeks(player, 585_000L, 570_000L, 555_000L, 540_000L, 525_000L, 510_000L)
        assertFeedback(R.string.player_seek_feedback_back, 90)
    }

    @Test
    fun `a direction change turns from the last logical target`() {
        val player = render(PlaybackRequests.movie(movie))
        player.moveTo(600_000L)

        // Four presses forward: +45 s. Then two presses back: +30 s and +15 s net.
        taps(0.8f, 0.8f, 0.8f, 0.8f, 0.2f, 0.2f)

        assertSeeks(player, 615_000L, 630_000L, 645_000L, 630_000L, 615_000L)
        assertFeedback(R.string.player_seek_feedback_forward, 15)
    }

    @Test
    fun `a series tapped back to its start has no acknowledgement`() {
        val player = render(PlaybackRequests.movie(movie))
        player.moveTo(600_000L)

        // +45 s, then three presses back: the series is exactly where it began, so there is no net
        // move to show even though the last press still seeks.
        taps(0.8f, 0.8f, 0.8f, 0.8f, 0.2f, 0.2f, 0.2f)

        assertLastSeek(player, 600_000L)
        compose.onNodeWithTag("seek_feedback").assertDoesNotExist()
    }

    // --- press lengths and the quiet second -----------------------------------

    @Test
    fun `a long second press still counts as one step`() {
        val player = render(PlaybackRequests.movie(movie))
        player.moveTo(600_000L)

        // The second press is held for a quarter of a second: it still completes the double tap
        // (the window is measured to its down) and it still produces exactly one step.
        gestures(
            Press(0.8f),
            Press(0.8f, holdMs = 250L),
            Press(0.8f),
        )

        assertSeeks(player, 615_000L, 630_000L)
        assertFeedback(R.string.player_seek_feedback_forward, 30)
    }

    @Test
    fun `a quiet second ends the series`() {
        val player = render(PlaybackRequests.movie(movie))
        player.moveTo(600_000L)

        gestures(
            Press(0.8f),
            Press(0.8f),
            Press(0.8f),
            // More than a second of air: the next press is an ordinary first press again.
            Press(0.8f, pauseBeforeMs = 1_400L),
            Press(0.8f),
        )

        assertSeeks(player, 615_000L, 630_000L, 615_000L)
        assertFeedback(R.string.player_seek_feedback_forward, 15)
    }

    // --- the single tap --------------------------------------------------------

    @Test
    fun `a single tap still toggles the overlay straight away`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithText(movie.name).assertExists()
        tap(0.5f)

        // No clock was advanced between the tap and this assertion: the toggle is immediate, it is
        // not waiting for a second press.
        compose.onNodeWithText(movie.name).assertDoesNotExist()
        assertTrue("a single tap must not seek", player.seekPositions.isEmpty())
    }

    @Test
    fun `a second press after the window is another single tap`() {
        val player = render(PlaybackRequests.movie(movie))
        compose.onNodeWithText(movie.name).assertExists()

        gestures(
            Press(0.5f),
            // Longer than the framework's double tap window: these are two separate taps.
            Press(0.5f, pauseBeforeMs = 400L),
        )

        assertTrue("two separate taps report no seek", player.seekPositions.isEmpty())
        // Two toggles, so the bar is back where it started - never left half-hidden.
        compose.onNodeWithText(movie.name).assertExists()
    }

    @Test
    fun `a double tap leaves the controls visible`() {
        val player = render(PlaybackRequests.movie(movie))

        // Let the overlay hide itself: no press is involved, so the pair below is a real new pair
        // instead of a continuation of a tap that was already on the surface.
        readDuration(extraMs = 6_500L)
        compose.onNodeWithText(movie.name).assertDoesNotExist()
        player.moveTo(0L)

        taps(0.8f, 0.8f)

        compose.onNodeWithText(movie.name).assertExists()
        compose.onNodeWithTag("seek_feedback").assertExists()
        assertSeeks(player, 15_000L)
    }

    @Test
    fun `the acknowledgement disappears on its own`() {
        render(PlaybackRequests.movie(movie))
        taps(0.8f, 0.8f)
        compose.onNodeWithTag("seek_feedback").assertExists()

        readDuration(extraMs = 1_200L)

        compose.onNodeWithTag("seek_feedback").assertDoesNotExist()
    }

    @Test
    fun `playing and pausing are unchanged`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_play_pause").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("btn_play_pause").performClick()
        compose.waitForIdle()

        // Prepare starts playback; the two presses then pause and play again, one call each.
        assertEquals(listOf(true, false, true), player.playWhenReadyCalls)
        assertTrue("a button press must not become a tap seek", player.seekPositions.isEmpty())
    }

    @Test
    fun `a double tap on a control never seeks`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_play_pause").performTouchInput { doubleClick(center) }
        compose.waitForIdle()

        assertTrue("the bar owns its presses", player.seekPositions.isEmpty())
        compose.onNodeWithTag("seek_feedback").assertDoesNotExist()
    }

    @Test
    fun `the tracks panel never seeks`() {
        val player = render(PlaybackRequests.movie(movie))
        player.moveTo(600_000L)

        // The phone opens the panel from the round audio button next to the close button; the
        // television's "Spår" button no longer exists here.
        compose.onNodeWithTag("btn_player_audio").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("player_settings_panel").assertExists()

        // Presses that land on the open panel's side of the surface are not seeks.
        taps(0.1f, 0.1f, 0.1f)

        assertTrue("the panel owns the screen", player.seekPositions.isEmpty())
        compose.onNodeWithTag("seek_feedback").assertDoesNotExist()
        compose.onNodeWithTag("player_settings_panel").assertExists()
    }

    // --- what must be ignored --------------------------------------------------

    @Test
    fun `an unseekable film is ignored`() {
        val player = render(PlaybackRequests.movie(movie), player = player(seekable = false))
        player.moveTo(600_000L)

        taps(0.8f, 0.8f)

        assertTrue("Media3 says this item cannot be seeked", player.seekPositions.isEmpty())
        compose.onNodeWithTag("seek_feedback").assertDoesNotExist()
    }

    @Test
    fun `live television is ignored`() {
        val player = render(PlaybackRequests.live(source, channel), player = player(durationMs = 0L))

        taps(0.8f, 0.8f)

        assertTrue(player.seekPositions.isEmpty())
        compose.onNodeWithTag("seek_feedback").assertDoesNotExist()
    }

    @Test
    fun `a live stream with a dvr window is still ignored`() {
        // A DVR channel reports a length; the request is what says it is live.
        val player = render(PlaybackRequests.live(source, channel), player = player())

        taps(0.8f, 0.8f)

        assertTrue(player.seekPositions.isEmpty())
        compose.onNodeWithTag("seek_feedback").assertDoesNotExist()
    }

    @Test
    fun `a new playback starts a new sequence`() {
        var request by mutableStateOf(PlaybackRequests.movie(movie))
        val player = player()
        compose.setContent {
            NorthStreamTheme {
                Media3PlayerScreen(
                    request = request,
                    onBack = { backCount++ },
                    playerFactory = { player },
                    videoSurface = { },
                    touchFirst = true,
                )
            }
        }
        compose.waitForIdle()
        readDuration()
        player.moveTo(600_000L)
        taps(0.8f, 0.8f, 0.8f, 0.8f)
        assertLastSeek(player, 645_000L)

        compose.runOnIdle {
            request = PlaybackRequests.movie(movie.copy(id = "vod_502", name = "Andra filmen"))
        }
        compose.waitForIdle()
        readDuration()
        player.moveTo(600_000L)

        taps(0.8f, 0.8f)

        assertLastSeek(player, 615_000L)
    }

    // --- the bounds ------------------------------------------------------------

    @Test
    fun `the seek stops one second before the end`() {
        val player = render(PlaybackRequests.movie(movie))
        player.moveTo(DURATION_MS - 5_000L)

        // Two presses reach the guard (7 199 000 ms). Two more forward steps cannot move, and the
        // press that turns around is measured from the guard.
        taps(0.8f, 0.8f, 0.8f, 0.2f)

        assertSeeks(player, 7_199_000L, 7_184_000L)
        assertFeedback(R.string.player_seek_feedback_back, 11)
    }

    @Test
    fun `the seek stops at zero`() {
        val player = render(PlaybackRequests.movie(movie))
        // Ten seconds in, not exactly zero: the fake player advances a millisecond or two per
        // snapshot, and an exact zero would make the boundary assertion about that drift.
        player.moveTo(10_000L)

        // Two presses reach zero. The next press back cannot move, and the press that turns around
        // steps forward from zero.
        taps(0.2f, 0.2f, 0.2f, 0.8f)

        assertSeeks(player, 0L, 15_000L)
    }

    // --- the television --------------------------------------------------------

    @Test
    fun `the television gets no seek from a double tap`() {
        val player = render(PlaybackRequests.movie(movie), touchFirst = false)
        player.moveTo(600_000L)

        taps(0.8f, 0.8f)
        taps(0.2f, 0.2f)

        assertTrue("touchFirst is the phone's path only", player.seekPositions.isEmpty())
        compose.onNodeWithTag("seek_feedback").assertDoesNotExist()

        // The remote is untouched: the rail is focused and steps 30 seconds as before.
        compose.onNodeWithTag("player_seek_rail").requestFocus()
        compose.onNodeWithTag("player_seek_rail").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()

        assertEquals("the rail still seeks with the remote", 1, player.seekPositions.size)
        assertTrue(
            "it stepped forward from where the film is, not from a double tap",
            player.seekPositions.single() > 600_000L,
        )
    }
}
