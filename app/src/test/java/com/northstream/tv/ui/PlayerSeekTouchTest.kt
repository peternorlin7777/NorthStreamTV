package com.northstream.tv.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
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
 * The seek rail's touch path (phase 10.14, moved to the television in phase 12.6e).
 *
 * The rail is only composed by the television's control bar now: the phone has the round buttons and
 * the tap seek instead. These tests keep guarding the component that television still uses - a tap
 * seeks where it lands, a drag previews and seeks exactly once on release, a cancelled drag seeks
 * nothing, and none of it exists on a live channel.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class PlayerSeekTouchTest {

    private companion object {
        const val DURATION_MS = 7_200_000L

        /** One percent of the film: the gesture is pixel based, so the target is not exact. */
        const val TOLERANCE_MS = DURATION_MS / 100
    }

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

    private fun render(request: PlaybackRequest, durationMs: Long): RecordingPlayer {
        val player = RecordingPlayer(Looper.getMainLooper()).apply { this.durationMs = durationMs }
        compose.setContent {
            NorthStreamTheme {
                Media3PlayerScreen(
                    request = request,
                    onBack = { },
                    playerFactory = { player },
                    videoSurface = { },
                )
            }
        }
        compose.waitForIdle()
        return player
    }

    /** The overlay reads the duration once a second; the rail appears after that read. */
    private fun readDuration(extraMs: Long = 1_500L) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(extraMs))
        compose.mainClock.advanceTimeBy(extraMs)
        compose.waitForIdle()
    }

    private fun assertNear(expected: Long, actual: Long) {
        assertTrue(
            "expected $expected ms (±$TOLERANCE_MS) but the seek went to $actual ms",
            kotlin.math.abs(expected - actual) <= TOLERANCE_MS,
        )
    }

    @Test
    fun `a tap on the rail seeks there`() {
        val player = render(PlaybackRequests.movie(movie), DURATION_MS)
        readDuration()

        compose.onNodeWithTag("player_seek_rail").performTouchInput { click(center) }
        compose.waitForIdle()

        assertEquals("one tap is one seek", 1, player.seekPositions.size)
        assertNear(DURATION_MS / 2, player.seekPositions.single())
    }

    @Test
    fun `a drag previews and seeks once on release`() {
        val player = render(PlaybackRequests.movie(movie), DURATION_MS)
        readDuration()

        compose.onNodeWithTag("player_seek_rail").performTouchInput {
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
    fun `the overlay stays visible while the finger is down`() {
        val player = render(PlaybackRequests.movie(movie), DURATION_MS)
        readDuration()

        compose.onNodeWithTag("player_seek_rail").performTouchInput {
            down(Offset(width * 0.3f, height / 2f))
            moveTo(Offset(width * 0.5f, height / 2f))
        }
        compose.waitForIdle()

        // Longer than the overlay's auto-hide delay: a drag must outlive it.
        readDuration(extraMs = 7_000L)
        compose.onNodeWithTag("player_seek_rail").assertExists()

        compose.onNodeWithTag("player_seek_rail").performTouchInput { up() }
        compose.waitForIdle()

        assertEquals("the released drag seeks once", 1, player.seekPositions.size)
    }

    @Test
    fun `a cancelled drag seeks nothing`() {
        val player = render(PlaybackRequests.movie(movie), DURATION_MS)
        readDuration()

        compose.onNodeWithTag("player_seek_rail").performTouchInput {
            down(Offset(width * 0.3f, height / 2f))
            moveTo(Offset(width * 0.7f, height / 2f))
            cancel()
        }
        compose.waitForIdle()

        assertTrue("an aborted gesture must not seek", player.seekPositions.isEmpty())
    }

    @Test
    fun `live playback has no rail and a tap does not seek`() {
        val player = render(PlaybackRequests.live(source, channel), durationMs = 0L)
        readDuration()

        compose.onNodeWithTag("player_seek_rail").assertDoesNotExist()
        compose.onNodeWithTag("player_surface").performTouchInput { click() }
        compose.waitForIdle()

        assertTrue("live must never take a seek", player.seekPositions.isEmpty())
    }
}
