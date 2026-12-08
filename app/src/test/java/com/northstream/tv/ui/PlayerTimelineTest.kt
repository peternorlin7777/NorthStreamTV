package com.northstream.tv.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.NetworkAvailability
import com.northstream.tv.playback.PlaybackController
import com.northstream.tv.playback.PlaybackEngine
import com.northstream.tv.playback.PlaybackFailure
import com.northstream.tv.playback.PlaybackFailureReason
import com.northstream.tv.playback.PlaybackState
import com.northstream.tv.playback.PlaybackStatus
import com.northstream.tv.ui.player.Media3PlayerScreen
import com.northstream.tv.ui.player.PlayerScreen
import com.northstream.tv.ui.player.timelineClearance
import com.northstream.tv.ui.theme.NorthStreamTheme
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Phase 12.8: the phone's timeline.
 *
 * The transport row along the bottom carries the round pause/play and, for a film whose length is
 * known and seekable, the elapsed time, the total length and the draggable rail. These tests drive
 * real touch input through the real overlay: a tap picks a position, a drag previews and seeks once
 * on release, the bounds are the controller's, live and unseekable media get no timeline at all, and
 * the television keeps exactly its own rail.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class PlayerTimelineTest {

    private companion object {
        const val DURATION_MS = 7_200_000L

        /** One percent of the film: the gesture is pixel based, so the target is not exact. */
        const val TOLERANCE_MS = DURATION_MS / 100

        /** The controller never seeks into the last second of the media. */
        const val END_GUARD_MS = 1_000L
    }

    /** One physical press: how long the finger stays down, and the air before it. */
    private data class Press(
        val xFraction: Float,
        val holdMs: Long = 40L,
        val pauseBeforeMs: Long = 80L,
    )

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var backCount = 0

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

    /**
     * Moves both clocks the overlay depends on: Compose's frame clock for the fade and Robolectric's
     * main looper for the once-a-second position and duration read.
     */
    private fun readDuration(extraMs: Long = 1_500L) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(extraMs))
        compose.mainClock.advanceTimeBy(extraMs)
        compose.waitForIdle()
    }

    /**
     * The label's text. The fake player's clock runs on the test's own elapsed time, so the exact
     * starting position is not a fixed number the way a real stream's is - the format and the
     * movement are what the readout can be held to.
     */
    private fun clockText(tag: String): String {
        val text = compose.onNodeWithTag(tag).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
            .joinToString("") { it.text }
        return text
    }

    private fun clockSeconds(text: String): Long {
        val parts = text.split(":").map { it.trim().toLongOrNull() ?: -1L }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> -1L
        }
    }

    /**
     * The acknowledgement's number, whatever unit the locale uses for seconds ("+15 s", "+15 sek").
     * A continued series would announce the series' total move, so the number is the observable that
     * separates "a new series from here" from "another step of the old one".
     */
    private fun assertFeedbackSeconds(seconds: Int) {
        val text = clockText("seek_feedback")
        val number = Regex("\\d+").find(text)?.value?.toIntOrNull()
        assertTrue(
            "the announcement should read $seconds seconds but read '$text'",
            number == seconds,
        )
    }

    private fun assertNear(expected: Long, actual: Long) {
        assertTrue(
            "expected $expected ms (±$TOLERANCE_MS) but the seek went to $actual ms",
            kotlin.math.abs(expected - actual) <= TOLERANCE_MS,
        )
    }

    /** Sends the presses in one gesture, in event time, exactly like a thumb would. */
    private fun presses(vararg presses: Press) {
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

    // --- what the timeline shows ----------------------------------------------

    @Test
    fun `a film shows the elapsed and the total time`() {
        render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("player_timeline").assertExists()
        // The total is the film's own length; the elapsed time is a clock that starts where the
        // player is and keeps counting.
        compose.onNodeWithTag("player_timeline_total").assertTextEquals("2:00:00")
        val elapsed = clockText("player_timeline_elapsed")
        assertTrue(
            "the elapsed time should be a clock but was '$elapsed'",
            Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$").matches(elapsed),
        )
        assertTrue(
            "the elapsed time should be past the start but was '$elapsed'",
            clockSeconds(elapsed) >= 0,
        )
    }

    @Test
    fun `the elapsed time follows playback`() {
        render(PlaybackRequests.movie(movie))

        val before = clockSeconds(clockText("player_timeline_elapsed"))
        readDuration(extraMs = 2_500L)
        val after = clockSeconds(clockText("player_timeline_elapsed"))

        assertTrue(
            "the elapsed time must move forward: '$before' -> '$after'",
            after > before,
        )
        assertTrue("the clock must stay under the total", after < DURATION_MS / 1_000L)
    }

    // --- tap and drag ---------------------------------------------------------

    @Test
    fun `a tap on the timeline seeks there`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("player_timeline_rail").performTouchInput { click(center) }
        compose.waitForIdle()

        assertEquals("one tap is one seek", 1, player.seekPositions.size)
        assertNear(DURATION_MS / 2, player.seekPositions.single())
    }

    @Test
    fun `a drag forward previews and seeks once on release`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("player_timeline_rail").performTouchInput {
            down(Offset(width * 0.2f, height / 2f))
            moveTo(Offset(width * 0.4f, height / 2f))
            moveTo(Offset(width * 0.6f, height / 2f))
            up()
        }
        compose.waitForIdle()

        assertEquals("a whole drag is exactly one seek", 1, player.seekPositions.size)
        assertNear((DURATION_MS * 0.6).toLong(), player.seekPositions.single())
    }

    @Test
    fun `a drag back seeks once`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("player_timeline_rail").performTouchInput {
            down(Offset(width * 0.8f, height / 2f))
            moveTo(Offset(width * 0.5f, height / 2f))
            moveTo(Offset(width * 0.3f, height / 2f))
            up()
        }
        compose.waitForIdle()

        assertEquals("a whole drag is exactly one seek", 1, player.seekPositions.size)
        assertNear((DURATION_MS * 0.3).toLong(), player.seekPositions.single())
    }

    @Test
    fun `the drag previews the time under the finger`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("player_timeline_rail").performTouchInput {
            down(Offset(width * 0.2f, height / 2f))
            moveTo(Offset(width * 0.5f, height / 2f))
        }
        compose.waitForIdle()

        // Half of two hours, while the finger is still down and before any seek has happened.
        compose.onNodeWithTag("player_timeline_elapsed").assertTextEquals("1:00:00")
        assertTrue("a drag must not seek before it is released", player.seekPositions.isEmpty())

        compose.onNodeWithTag("player_timeline_rail").performTouchInput { up() }
        compose.waitForIdle()

        assertEquals("the released drag seeks once", 1, player.seekPositions.size)
        assertNear(DURATION_MS / 2, player.seekPositions.single())
    }

    @Test
    fun `a cancelled drag seeks nothing`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("player_timeline_rail").performTouchInput {
            down(Offset(width * 0.3f, height / 2f))
            moveTo(Offset(width * 0.7f, height / 2f))
            cancel()
        }
        compose.waitForIdle()

        assertTrue("an aborted gesture must not seek", player.seekPositions.isEmpty())
        // The overlay must come back to a normal state after the cancelled gesture.
        compose.onNodeWithTag("player_timeline").assertExists()
    }

    @Test
    fun `the timeline clamps at the start and at the end`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("player_timeline_rail").performTouchInput {
            down(Offset(width * 0.5f, height / 2f))
            moveTo(Offset(-40f, height / 2f))
            up()
        }
        compose.waitForIdle()
        assertEquals("dragging past the left edge seeks to zero", listOf(0L), player.seekPositions)

        compose.onNodeWithTag("player_timeline_rail").performTouchInput {
            down(Offset(width * 0.5f, height / 2f))
            moveTo(Offset(width + 40f, height / 2f))
            up()
        }
        compose.waitForIdle()

        assertEquals("two drags, two seeks", 2, player.seekPositions.size)
        assertEquals(
            "dragging past the right edge stops one second before the end",
            DURATION_MS - END_GUARD_MS,
            player.seekPositions.last(),
        )
    }

    @Test
    fun `the label shows the position after a seek`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("player_timeline_rail").performTouchInput { click(center) }
        compose.waitForIdle()

        // The target is shown at once instead of the stale polled position.
        compose.onNodeWithTag("player_timeline_elapsed").assertTextEquals("1:00:00")
        assertEquals(1, player.seekPositions.size)
    }

    // --- the rest of the transport row ---------------------------------------

    @Test
    fun `play and pause still work beside the timeline`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_play_pause").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("btn_play_pause").performClick()
        compose.waitForIdle()

        assertEquals(listOf(true, false, true), player.playWhenReadyCalls)
        assertTrue("the transport row must not seek", player.seekPositions.isEmpty())
    }

    @Test
    fun `a tap on the timeline is not a tap seek on the video`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("player_timeline_rail").performTouchInput { click(center) }
        compose.waitForIdle()

        // One seek, the position picked - no acknowledgement pill and no overlay toggle.
        assertEquals("the timeline tap is exactly one seek", 1, player.seekPositions.size)
        compose.onNodeWithTag("seek_feedback").assertDoesNotExist()
        compose.onNodeWithTag("player_timeline").assertExists()

        // The next single press on the video is a plain tap, not the second half of a series that
        // the timeline tap should have dropped.
        presses(Press(0.8f))
        assertEquals("the timeline reset the tap series", 1, player.seekPositions.size)
    }

    @Test
    fun `a double tap on the video still seeks fifteen seconds`() {
        val player = render(PlaybackRequests.movie(movie))
        // The fake's clock advances with every overlay read, so the base is pinned right before the
        // gesture instead of a second earlier.
        player.moveTo(120_000L)

        presses(Press(0.8f), Press(0.8f))

        assertEquals("one seek from the double tap", 1, player.seekPositions.size)
        val seek = player.seekPositions.single()
        assertTrue(
            "the double tap should seek to 135 000 ms but the seek was $seek ms",
            kotlin.math.abs(seek - 135_000L) <= 5L,
        )
    }

    // --- nothing to show ------------------------------------------------------

    @Test
    fun `live television has no timeline`() {
        render(PlaybackRequests.live(source, channel), player(durationMs = 0L))

        compose.onNodeWithTag("player_timeline").assertDoesNotExist()
        compose.onNodeWithTag("player_timeline_elapsed").assertDoesNotExist()
        compose.onNodeWithTag("player_seek_rail").assertDoesNotExist()
    }

    @Test
    fun `an unknown duration has no timeline`() {
        render(PlaybackRequests.movie(movie), player(durationMs = 0L))

        compose.onNodeWithTag("player_timeline").assertDoesNotExist()
        compose.onNodeWithTag("player_seek_rail").assertDoesNotExist()
    }

    @Test
    fun `an unseekable film has no timeline`() {
        val player = render(PlaybackRequests.movie(movie), player(seekable = false))

        compose.onNodeWithTag("player_timeline").assertDoesNotExist()
        compose.onNodeWithTag("player_seek_rail").assertDoesNotExist()

        // There is nothing to drag where the timeline would have been.
        compose.onNodeWithTag("player_surface").performTouchInput {
            click(Offset(width * 0.5f, height * 0.95f))
        }
        compose.waitForIdle()

        assertTrue("unseekable media must never take a seek", player.seekPositions.isEmpty())
    }

    // --- panel and overlay ----------------------------------------------------

    @Test
    fun `the track panel leaves the timeline visible but disabled`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_player_audio").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("player_settings_panel").assertExists()

        compose.onNodeWithTag("player_timeline").assertExists()
        compose.onNodeWithTag("player_timeline_rail").assertIsNotEnabled()

        compose.onNodeWithTag("player_timeline_rail").performTouchInput { click(center) }
        compose.waitForIdle()

        assertTrue("the open panel owns the screen, so nothing seeks", player.seekPositions.isEmpty())
    }

    @Test
    fun `the timeline hides with the overlay and a drag keeps it up`() {
        val player = render(PlaybackRequests.movie(movie))
        compose.onNodeWithTag("player_timeline").assertExists()

        // Past the six second auto-hide.
        readDuration(extraMs = 6_500L)
        compose.onNodeWithTag("player_timeline").assertDoesNotExist()

        // A tap on the video brings the overlay back.
        compose.onNodeWithTag("player_surface").performTouchInput { click(center) }
        compose.waitForIdle()
        compose.onNodeWithTag("player_timeline").assertExists()

        // A finger on the timeline outlives the auto-hide.
        compose.onNodeWithTag("player_timeline_rail").performTouchInput {
            down(Offset(width * 0.3f, height / 2f))
            moveTo(Offset(width * 0.5f, height / 2f))
        }
        compose.waitForIdle()
        readDuration(extraMs = 7_000L)
        compose.onNodeWithTag("player_timeline").assertExists()

        compose.onNodeWithTag("player_timeline_rail").performTouchInput { up() }
        compose.waitForIdle()
        assertEquals("the released drag seeks once", 1, player.seekPositions.size)

        // And the auto-hide works again after the release.
        readDuration(extraMs = 6_500L)
        compose.onNodeWithTag("player_timeline").assertDoesNotExist()
    }

    // --- 12.8c: the running series, the failure state and the row -------------

    @Test
    fun `a timeline move ends the running double tap series`() {
        val player = render(PlaybackRequests.movie(movie))
        // The fake's clock runs on the test's own elapsed time, so the base is pinned.
        player.moveTo(120_000L)

        // Two presses close together are an active series: one step from 120 000 to 135 000.
        presses(Press(0.8f), Press(0.8f))
        val firstStep = player.seekPositions.single()
        assertTrue(
            "the series should step to 135 000 ms but went to $firstStep ms",
            kotlin.math.abs(firstStep - 135_000L) <= 5L,
        )
        assertFeedbackSeconds(15)

        // The timeline is a new interaction: it seeks to a quarter of the film and drops the series.
        compose.onNodeWithTag("player_timeline_rail").performTouchInput {
            click(Offset(width * 0.25f, height / 2f))
        }
        compose.waitForIdle()

        assertEquals("the timeline tap seeks on its own", 2, player.seekPositions.size)
        assertNear(DURATION_MS / 4, player.seekPositions.last())
        // The fake leaves its reported position alone after a seek, so the test moves it: the next
        // series must start where the viewer now is, not where the old series left off.
        player.moveTo(DURATION_MS / 4)

        presses(Press(0.8f), Press(0.8f))

        assertEquals("one step per press series", 3, player.seekPositions.size)
        // A continuation of the old series would have stepped to 150 000 ms; a new series starts
        // from 0:30:00 and steps to 0:30:15.
        assertNear(DURATION_MS / 4 + 15_000L, player.seekPositions.last())
        // Not 30: the announcement counts from the new series' own start.
        assertFeedbackSeconds(15)
    }

    @Test
    fun `a failed stream has no timeline`() {
        val engine = FailingEngine()
        val controller = PlaybackController(engine)
        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = PlaybackRequests.movie(movie),
                    onBack = { backCount++ },
                    controller = controller,
                    videoSurface = { },
                    touchFirst = true,
                )
            }
        }
        compose.waitForIdle()
        readDuration()
        // Every other timeline condition is met: VOD, a known length, seekable.
        compose.onNodeWithTag("player_timeline").assertExists()

        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_retry_playback").assertExists()
        compose.onNodeWithTag("player_timeline").assertDoesNotExist()
        compose.onNodeWithTag("player_timeline_elapsed").assertDoesNotExist()
        compose.onNodeWithTag("player_timeline_rail").assertDoesNotExist()
    }

    @Test
    fun `the buffering pill clears the measured transport row`() {
        // Normal text: the approved 84 dp, exactly as before the fix.
        assertEquals(84.dp, timelineClearance(74.dp))
        assertEquals(84.dp, timelineClearance(58.dp))
        // 2.0x system text: the labels grow the row to ~90 dp, so the pill moves up with it.
        assertEquals(98.dp, timelineClearance(90.dp))
        assertTrue(
            "the pill always keeps 8 dp of air above the measured row",
            timelineClearance(120.dp) > 120.dp,
        )
    }

    @Test
    fun `back closes the player while the timeline has the keyboard focus`() {
        render(PlaybackRequests.movie(movie))
        backCount = 0

        compose.onNodeWithTag("player_timeline_rail").requestFocus()
        compose.onNodeWithTag("player_timeline_rail").performKeyInput { pressKey(Key.Back) }
        compose.waitForIdle()

        assertEquals("BACK must not be swallowed by the phone's rail", 1, backCount)
    }

    /** An engine at a known VOD length that fails on demand, for the visibility gate. */
    private class FailingEngine : PlaybackEngine {
        private val mutable = MutableStateFlow(
            PlaybackState(status = PlaybackStatus.READY, isPlaying = true, playWhenReady = true),
        )
        override val state: StateFlow<PlaybackState> = mutable
        override val positionMs: Long = 0L
        override val durationMs: Long = DURATION_MS

        override fun prepare(request: PlaybackRequest, startPositionMs: Long) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun selectAudioTrack(trackId: String) = Unit
        override fun selectTextTrack(trackId: String?) = Unit
        override fun onNetworkStatusChanged(availability: NetworkAvailability) = Unit
        override fun retry() = Unit
        override fun clearNotice() = Unit
        override fun release() = Unit

        fun fail() {
            mutable.value = PlaybackState(
                status = PlaybackStatus.BUFFERING,
                failure = PlaybackFailure(
                    reason = PlaybackFailureReason.NETWORK,
                    codeName = "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED",
                    candidateCount = 1,
                ),
            )
        }
    }

    // --- the television is untouched -----------------------------------------

    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun `the television keeps its rail and gets no phone timeline`() {
        render(PlaybackRequests.movie(movie), touchFirst = false)

        compose.onNodeWithTag("player_seek_rail").assertExists()
        compose.onNodeWithTag("btn_player_tracks").assertExists()
        compose.onNodeWithTag("player_timeline").assertDoesNotExist()
        compose.onNodeWithTag("player_timeline_rail").assertDoesNotExist()
    }
}
