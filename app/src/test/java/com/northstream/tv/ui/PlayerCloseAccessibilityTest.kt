package com.northstream.tv.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.northstream.tv.R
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
 * Phase 12.9.2: the close button is one accessibility node, and it stays reachable beside the error.
 *
 * The name and the click action must be on the same node, so a screen reader, uiautomator and the
 * remote find one button and not an unnamed clickable node with a label underneath it. When a
 * playback failure takes over the screen, the auto-hide must not take the X away with it: the X is
 * the one control that is always there to leave the player.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class PlayerCloseAccessibilityTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private companion object {
        const val CONTROLS_HIDE_DELAY_MS = 6_500L
        const val DURATION_MS = 7_200_000L
    }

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

    private fun render(
        request: PlaybackRequest,
        touchFirst: Boolean = true,
    ): RecordingPlayer {
        backCount = 0
        val player = RecordingPlayer(Looper.getMainLooper()).apply { durationMs = DURATION_MS }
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
        return player
    }

    /** A player whose stream fails on command and comes back on retry. */
    private fun renderFailing(touchFirst: Boolean = true): FailingEngine {
        backCount = 0
        val engine = FailingEngine()
        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = PlaybackRequests.movie(movie),
                    onBack = { backCount++ },
                    controller = PlaybackController(engine),
                    videoSurface = { },
                    touchFirst = touchFirst,
                )
            }
        }
        compose.waitForIdle()
        return engine
    }

    /** The label the button carries, from the same string resource the screen uses. */
    private val closeDescription: String
        get() = compose.activity.getString(R.string.player_close_description)

    @Test
    fun `the close button is exactly one named node with the click action`() {
        render(PlaybackRequests.movie(movie))

        compose.onAllNodesWithContentDescription(closeDescription).assertCountEquals(1)

        // One node that carries both the name and the click, not a named child under a clickable
        // parent: the query finds a node by name and the click action must be on that same node.
        compose.onNodeWithContentDescription(closeDescription).assertHasClickAction()
    }

    @Test
    fun `the named node is the one that closes playback`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithContentDescription(closeDescription).performClick()

        compose.runOnIdle {
            assertEquals(1, backCount)
            assertTrue("the X must release the player", player.releaseCalled)
        }
    }

    @Test
    fun `the audio button is one named node with its own click action`() {
        render(PlaybackRequests.movie(movie))

        val audio = compose.activity.getString(R.string.player_audio_description)
        compose.onAllNodesWithContentDescription(audio).assertCountEquals(1)
        compose.onNodeWithContentDescription(audio).assertHasClickAction()

        // The two buttons keep their own names: neither one borrows the other's label.
        compose.onAllNodesWithContentDescription(closeDescription).assertCountEquals(1)
    }

    @Test
    fun `the other player controls keep their names and actions`() {
        render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_play_pause").assertHasClickAction()
        compose.onNodeWithTag("btn_player_audio").assertHasClickAction()
        compose.onNodeWithTag("player_timeline").assertExists()
        compose.onNodeWithTag("player_timeline_rail").assertExists()

        val pause = compose.activity.getString(R.string.player_pause_description)
        compose.onAllNodesWithContentDescription(pause).assertCountEquals(1)
    }

    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun `the television keeps its control bar beside the close button`() {
        render(PlaybackRequests.movie(movie), touchFirst = false)

        listOf(
            "btn_play_pause",
            "btn_seek_back",
            "btn_seek_forward",
            "btn_player_tracks",
            "player_seek_rail",
        ).forEach { tag -> compose.onNodeWithTag(tag).assertExists() }

        compose.onAllNodesWithContentDescription(closeDescription).assertCountEquals(1)
        compose.onNodeWithContentDescription(closeDescription).assertHasClickAction()
    }

    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun `the close button takes the remote focus when the control bar hides`() {
        render(PlaybackRequests.movie(movie), touchFirst = false)

        // The bar owns the focus while it is up; when it fades out the close button takes over, so
        // the remote always has a focused node in the player.
        advanceOverlayClock(CONTROLS_HIDE_DELAY_MS)

        compose.onNodeWithTag("btn_close_player").assertIsFocused()

        // The focused node is the named, clickable node itself, so OK/Enter on the remote reaches
        // the button and not an unnamed focus node beside it. Robolectric runs in touch mode, where
        // Compose does not deliver the remote's keys to `clickable`; the key itself is pressed on
        // the television and on the emulator (docs/phase-12.9.2-report.md).
        compose.onAllNodesWithContentDescription(closeDescription).assertCountEquals(1)
        compose.onNodeWithContentDescription(closeDescription).assertHasClickAction()
    }

    // --- the X beside a playback failure ---------------------------------------

    @Test
    fun `the close button outlives the auto-hide while a failure is up`() {
        val engine = renderFailing()

        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_close_player").assertIsDisplayed()

        // Far past the 6.5 second auto-hide: the error panel is still what the viewer sees, so the
        // X must still be there beside it.
        advanceOverlayClock(CONTROLS_HIDE_DELAY_MS + 3_500L)

        compose.onNodeWithTag("btn_close_player")
            .assertIsDisplayed()
            .assertHasClickAction()
        compose.onAllNodesWithContentDescription(closeDescription).assertCountEquals(1)
    }

    @Test
    fun `the close button comes back when the failure arrives after the auto-hide`() {
        val engine = renderFailing()

        // The ordinary player first: no error, and the auto-hide is allowed to run out.
        advanceOverlayClock(CONTROLS_HIDE_DELAY_MS + 1_000L)
        compose.onNodeWithTag("btn_close_player").assertDoesNotExist()

        // The stream then fails without any touch. The X must come back at once: the error panel is
        // now what the viewer sees, even though the timer had already hidden the overlay.
        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_close_player")
            .assertIsDisplayed()
            .assertHasClickAction()
        compose.onAllNodesWithContentDescription(closeDescription).assertCountEquals(1)

        // And it stays for as long as the error does.
        advanceOverlayClock(CONTROLS_HIDE_DELAY_MS + 3_500L)
        compose.onNodeWithTag("btn_close_player")
            .assertIsDisplayed()
            .assertHasClickAction()
    }

    @Test
    fun `the close button still closes the player during a failure`() {
        val engine = renderFailing()

        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()
        advanceOverlayClock(CONTROLS_HIDE_DELAY_MS + 3_500L)

        compose.onNodeWithTag("btn_close_player").performClick()
        compose.waitForIdle()

        compose.runOnIdle {
            assertEquals(1, backCount)
            assertEquals("the X must release the player", 1, engine.releaseCalls)
        }
    }

    @Test
    fun `retry and back keep working while the failure is up`() {
        val engine = renderFailing()

        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()
        advanceOverlayClock(CONTROLS_HIDE_DELAY_MS + 3_500L)

        compose.onNodeWithTag("btn_retry_playback").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("Try again must retry the same stream", 1, engine.retries) }
        compose.runOnIdle { assertEquals("a retry must not close the player", 0, backCount) }

        // The stream fails again: Back is still the way out, and it still closes.
        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_playback_back").assertIsDisplayed().performClick()
        compose.waitForIdle()

        compose.runOnIdle { assertEquals(1, backCount) }
    }

    @Test
    fun `the auto-hide comes back when the failure clears`() {
        val engine = renderFailing()

        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_close_player").assertIsDisplayed()

        // The stream recovers: the player is back to its normal life, overlay up at first.
        compose.runOnIdle { engine.ready() }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_close_player").assertExists()

        advanceOverlayClock(CONTROLS_HIDE_DELAY_MS + 1_000L)

        // The ordinary auto-hide is what hides the overlay again, exactly as before the error.
        compose.onNodeWithTag("btn_close_player").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun `the television keeps its failure panel and its focus`() {
        val engine = renderFailing(touchFirst = false)

        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()

        // Unchanged on the television: the panel owns the focus, the X is still in the corner.
        compose.onNodeWithTag("btn_retry_playback").assertExists().assertIsFocused()
        compose.onNodeWithTag("btn_playback_back").assertExists()
        compose.onNodeWithTag("btn_close_player").assertHasClickAction()
    }

    // --- the D-pad in the failure panel (12.9.3C, V4) --------------------------

    /**
     * The panel is the only thing on screen while the error is up, so the remote must land in it.
     * It used to be possible to walk out of the two buttons and into nothing: the geometric search
     * fell through to the video surface, the player was left without a focused node, and neither
     * Try again nor Back could be reached again.
     */
    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun `down from try again reaches back and up comes back`() {
        val engine = renderFailing(touchFirst = false)
        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_retry_playback")
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_playback_back").assertIsFocused()

        compose.onNodeWithTag("btn_playback_back")
            .performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_retry_playback").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun `left and right stay on the focused panel button`() {
        val engine = renderFailing(touchFirst = false)
        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_retry_playback")
            .performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_retry_playback").assertIsFocused()

        compose.onNodeWithTag("btn_retry_playback")
            .performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_retry_playback").assertIsFocused()
    }

    /** The X keeps its place in the corner and stays one DOWN press away from the panel. */
    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun `the close button leads into the panel and the panel leads back`() {
        val engine = renderFailing(touchFirst = false)
        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_close_player").requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag("btn_close_player").assertIsFocused()

        compose.onNodeWithTag("btn_close_player")
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_retry_playback").assertIsFocused()

        compose.onNodeWithTag("btn_retry_playback")
            .performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_close_player").assertIsFocused()
    }

    /**
     * The error status changes while the viewer is on Back (a worse report of the same failure).
     * The panel takes the focus back instead of leaving the remote with no focused node.
     */
    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun `the focus stays in the panel when the error is reported again`() {
        val engine = renderFailing(touchFirst = false)
        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_retry_playback")
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_playback_back").assertIsFocused()

        compose.runOnIdle { engine.fail(candidateCount = 2) }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_retry_playback").assertIsFocused()
        compose.onNodeWithTag("btn_playback_back").assertIsDisplayed()
    }

    /** OK on Try again, then the same failure again: the panel still owns a visible focus. */
    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun `a failed retry keeps the panel focused`() {
        val engine = renderFailing(touchFirst = false)
        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_retry_playback").performClick()
        compose.waitForIdle()
        compose.runOnIdle { engine.fail() }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_retry_playback").assertIsFocused()
        compose.onNodeWithTag("btn_playback_back").assertExists().assertIsDisplayed()
    }

    private fun advanceOverlayClock(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    /**
     * An engine whose stream fails on command and starts over on retry, so the error panel can be
     * held on screen for as long as a test needs and then cleared again.
     */
    private class FailingEngine : PlaybackEngine {

        private val mutable = MutableStateFlow(
            PlaybackState(status = PlaybackStatus.READY, isPlaying = true, playWhenReady = true),
        )
        override val state: StateFlow<PlaybackState> = mutable
        override val positionMs: Long = 0L
        override val durationMs: Long = DURATION_MS

        var retries = 0
            private set

        var releaseCalls = 0
            private set

        override fun prepare(request: PlaybackRequest, startPositionMs: Long) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun selectAudioTrack(trackId: String) = Unit
        override fun selectTextTrack(trackId: String?) = Unit
        override fun onNetworkStatusChanged(availability: NetworkAvailability) = Unit

        override fun retry() {
            retries++
            ready()
        }

        override fun clearNotice() = Unit

        override fun release() {
            releaseCalls++
        }

        fun ready() {
            mutable.value = PlaybackState(
                status = PlaybackStatus.READY,
                isPlaying = true,
                playWhenReady = true,
            )
        }

        fun fail(candidateCount: Int = 1) {
            mutable.value = PlaybackState(
                status = PlaybackStatus.BUFFERING,
                failure = PlaybackFailure(
                    reason = PlaybackFailureReason.NETWORK,
                    codeName = "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED",
                    candidateCount = candidateCount,
                ),
            )
        }
    }
}
