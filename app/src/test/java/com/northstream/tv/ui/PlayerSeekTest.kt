package com.northstream.tv.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The seek rail with a remote (phase 10.14).
 *
 * The rail is the only place a seek can start: `DOWN` from play/pause reaches it, `LEFT`/`RIGHT`
 * step 30 seconds, `BACK` leaves it without closing playback, and neither live nor an open panel
 * offers a searchable line at all.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class PlayerSeekTest {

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

    private fun render(request: PlaybackRequest, durationMs: Long): RecordingPlayer {
        val player = RecordingPlayer(Looper.getMainLooper()).apply { this.durationMs = durationMs }
        backCount = 0
        compose.setContent {
            NorthStreamTheme {
                Media3PlayerScreen(
                    request = request,
                    onBack = { backCount++ },
                    playerFactory = { player },
                    videoSurface = { },
                )
            }
        }
        compose.waitForIdle()
        return player
    }

    /**
     * The overlay reads the position and the duration once a second; a seek-rail test has to let
     * that first read happen before the rail exists.
     */
    private fun readDuration() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_500))
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
    }

    private fun focusRail() {
        compose.onNodeWithTag("player_seek_rail").requestFocus()
        compose.waitForIdle()
    }

    @Test
    fun `a movie offers the seek rail`() {
        render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()

        compose.onNodeWithTag("player_seek_rail").assertExists()
    }

    @Test
    fun `live playback has no searchable rail`() {
        render(PlaybackRequests.live(source, channel), durationMs = 0L)
        readDuration()

        compose.onNodeWithTag("player_seek_rail").assertDoesNotExist()
        compose.onNodeWithTag("btn_play_pause").assertExists()
    }

    @Test
    fun `a movie with an unknown duration has no searchable rail`() {
        render(PlaybackRequests.movie(movie), durationMs = 0L)
        readDuration()

        compose.onNodeWithTag("player_seek_rail").assertDoesNotExist()
    }

    @Test
    fun `down from play pause focuses the seek rail`() {
        render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()

        compose.onNodeWithTag("btn_play_pause").requestFocus()
        compose.onNodeWithTag("btn_play_pause").performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()

        compose.onNodeWithTag("player_seek_rail").assertIsFocused()
    }

    @Test
    fun `right and left on the rail seek thirty seconds`() {
        val player = render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()
        focusRail()

        compose.onNodeWithTag("player_seek_rail").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithTag("player_seek_rail").performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()

        // The player's own clock keeps running while the test advances time, so the base position
        // is not exactly 0; the two steps are what the rail owns.
        assertEquals(2, player.seekPositions.size)
        assertEquals(
            "left undoes the right step exactly",
            -30_000L,
            player.seekPositions[1] - player.seekPositions[0],
        )
        assertTrue(
            "the first step goes forward without going backwards past the start",
            player.seekPositions[0] >= 30_000L,
        )
    }

    @Test
    fun `repeated steps seek as many times as they are pressed`() {
        val player = render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()
        focusRail()

        repeat(5) {
            compose.onNodeWithTag("player_seek_rail").performKeyInput { pressKey(Key.DirectionRight) }
            compose.waitForIdle()
        }

        assertEquals(5, player.seekPositions.size)
        assertEquals(
            "every press moves exactly one step from the previous target",
            listOf(30_000L, 30_000L, 30_000L, 30_000L),
            player.seekPositions.zipWithNext { a, b -> b - a },
        )
    }

    @Test
    fun `a step close to the end stops one second before it`() {
        val player = render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()
        player.moveTo(7_198_000L)
        readDuration()
        focusRail()

        repeat(3) {
            compose.onNodeWithTag("player_seek_rail").performKeyInput { pressKey(Key.DirectionRight) }
            compose.waitForIdle()
        }

        assertEquals(7_199_000L, player.seekPositions.last())
        assertTrue(
            "no seek may reach the very end",
            player.seekPositions.all { it <= 7_199_000L },
        )
        assertFalse("seeking near the end must not finish the film", player.isEnded)
    }

    @Test
    fun `back on the rail returns the focus to play pause without seeking`() {
        val player = render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()
        focusRail()

        compose.onNodeWithTag("player_seek_rail").performKeyInput { pressKey(Key.Back) }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_play_pause").assertIsFocused()
        assertTrue("back must not seek", player.seekPositions.isEmpty())
        assertEquals("back must not close playback", 0, backCount)
    }

    @Test
    fun `arrows outside the rail never seek`() {
        val player = render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()

        compose.onNodeWithTag("btn_play_pause").requestFocus()
        compose.onNodeWithTag("btn_play_pause").performKeyInput { pressKey(Key.DirectionLeft) }
        compose.onNodeWithTag("btn_play_pause").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()

        assertTrue("navigating the bar must not seek", player.seekPositions.isEmpty())
    }

    @Test
    fun `the open track panel leaves no seekable rail`() {
        val player = render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()

        compose.onNodeWithTag("btn_player_tracks").performClick()
        compose.waitForIdle()

        // No rail at all while the panel owns the remote: there is nothing to focus and nothing to
        // seek with the arrows.
        compose.onNodeWithTag("player_seek_rail").assertDoesNotExist()
        assertTrue("a panel owns the remote; it must not seek behind it", player.seekPositions.isEmpty())
    }

    @Test
    fun `the seek thumb is a full size knob outside the line`() {
        render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()

        // The fill it sits on is only 5 dp tall; a thumb clipped to that height is the bug this
        // guards against.
        compose.onNodeWithTag("player_seek_thumb").assertWidthIsEqualTo(14.dp)
        compose.onNodeWithTag("player_seek_thumb").assertHeightIsEqualTo(14.dp)
    }

    @Test
    fun `the thumb follows the position from the start through the middle to the end`() {
        val player = render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()

        fun assertThumbAt(fraction: Float) {
            readDuration()
            // Advancing the clock can trip the overlay's auto-hide; a remote key brings it back.
            if (compose.onAllNodesWithTag("player_seek_rail").fetchSemanticsNodes().isEmpty()) {
                compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
                compose.waitForIdle()
            }
            val rail = compose.onNodeWithTag("player_seek_rail").getUnclippedBoundsInRoot()
            val thumb = compose.onNodeWithTag("player_seek_thumb").getUnclippedBoundsInRoot()
            val half = 7.dp
            val railWidth = rail.right - rail.left
            val expected = rail.left + (railWidth * fraction - half).coerceIn(
                0.dp,
                (railWidth - 14.dp).coerceAtLeast(0.dp),
            ) + half
            val actual = thumb.left + (thumb.right - thumb.left) / 2
            val delta = (actual - expected).value
            assertTrue(
                "thumb centre $actual should be $expected at ${fraction * 100} %",
                kotlin.math.abs(delta) <= 1.5f,
            )
        }

        player.moveTo(0L)
        assertThumbAt(0f)

        player.moveTo(3_600_000L)
        assertThumbAt(0.5f)

        player.moveTo(7_199_000L)
        assertThumbAt(1f)
    }

    @Test
    fun `right walks the bar from play pause to the tracks button`() {
        render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()

        compose.onNodeWithTag("btn_play_pause").requestFocus()
        compose.onNodeWithTag("btn_play_pause").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_seek_back").assertIsFocused()

        compose.onNodeWithTag("btn_seek_back").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_seek_forward").assertIsFocused()

        compose.onNodeWithTag("btn_seek_forward").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_player_tracks").assertIsFocused()
    }

    @Test
    fun `down from every bar button lands on the rail`() {
        render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()

        for (tag in listOf("btn_play_pause", "btn_seek_back", "btn_seek_forward", "btn_player_tracks")) {
            compose.onNodeWithTag(tag).requestFocus()
            compose.onNodeWithTag(tag).performKeyInput { pressKey(Key.DirectionDown) }
            compose.waitForIdle()
            compose.onNodeWithTag("player_seek_rail").assertIsFocused()
        }
    }

    @Test
    fun `on live the chain walks through the channel buttons to the tracks button`() {
        val zap = mutableListOf<Int>()
        val player = RecordingPlayer(Looper.getMainLooper()).apply { durationMs = 0L }
        compose.setContent {
            NorthStreamTheme {
                Media3PlayerScreen(
                    request = PlaybackRequests.live(source, channel),
                    onBack = { },
                    playerFactory = { player },
                    videoSurface = { },
                    onZap = { zap += it },
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_play_pause").requestFocus()
        compose.onNodeWithTag("btn_play_pause").performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithTag("btn_seek_back").assertIsFocused()

        compose.onNodeWithTag("btn_seek_back").performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithTag("btn_seek_forward").assertIsFocused()

        compose.onNodeWithTag("btn_seek_forward").performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithTag("btn_channel_prev").assertIsFocused()

        compose.onNodeWithTag("btn_channel_prev").performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithTag("btn_channel_next").assertIsFocused()

        compose.onNodeWithTag("btn_channel_next").performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithTag("btn_player_tracks").assertIsFocused()

        assertTrue("walking the bar must not change the channel", zap.isEmpty())
    }

    @Test
    fun `the track panel opens and closes with the remote and gives the focus back`() {
        render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()

        compose.onNodeWithTag("btn_player_tracks").requestFocus()
        compose.onNodeWithTag("btn_player_tracks").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()

        compose.onNodeWithTag("player_seek_rail").assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(com.northstream.tv.R.string.player_settings_title))
            .assertExists()

        // The remote's back button reaches the activity dispatcher, not the Compose key handler.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        compose.onNodeWithTag("player_seek_rail").assertExists()
        compose.onNodeWithTag("btn_player_tracks").assertIsFocused()
        assertEquals("closing the panel must not close playback", 0, backCount)
    }

    @Test
    fun `a film that reaches the end returns instead of leaving a rail to seek in`() {
        val player = render(PlaybackRequests.movie(movie), durationMs = 7_200_000L)
        readDuration()
        player.finish()
        compose.waitForIdle()

        // Since phase 12.4 a finished film goes back to the library, so the overlay - and with it
        // the rail - is on its way out. That a seek after the end leaves ENDED is still covered by
        // PlayerSeekPositionTest, which drives the controller directly.
        assertTrue("the film has ended", player.isEnded)
        assertEquals("the end of the film returns to the previous screen", 1, backCount)
    }
}
