package com.northstream.tv.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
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
 * Phase 12.6e: the touch player's own controls.
 *
 * The phone has no control bar at all: one round pause/play in the bottom-left corner, and the
 * close and audio buttons in the top-right one. They follow the overlay's auto-hide, they are real
 * touch targets, and the television keeps exactly the bar it had.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class PlayerTouchUiTest {

    private companion object {
        const val DURATION_MS = 7_200_000L

        /** Past the overlay's six second auto-hide. */
        const val CONTROLS_HIDE_DELAY_MS = 6_500L

        /** The three buttons that exist on a touch player. */
        val PHONE_BUTTONS = listOf("btn_close_player", "btn_player_audio", "btn_play_pause")

        /** The bar's controls; none of them may exist on a touch player. */
        val BAR_CONTROLS = listOf(
            "btn_seek_back",
            "btn_seek_forward",
            "btn_player_tracks",
            "player_seek_rail",
            "btn_channel_prev",
            "btn_channel_next",
        )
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

    private var backCount = 0

    private fun render(
        request: PlaybackRequest,
        durationMs: Long = DURATION_MS,
        onZap: ((Int) -> Unit)? = null,
        touchFirst: Boolean = true,
    ): RecordingPlayer {
        backCount = 0
        val player = RecordingPlayer(Looper.getMainLooper()).apply { this.durationMs = durationMs }
        compose.setContent {
            NorthStreamTheme {
                Media3PlayerScreen(
                    request = request,
                    onBack = { backCount++ },
                    playerFactory = { player },
                    videoSurface = { },
                    onZap = onZap,
                    touchFirst = touchFirst,
                )
            }
        }
        compose.waitForIdle()
        // The overlay reads the duration once a second; the rail and the time readout need that
        // read on the television.
        advanceOverlayClock(1_500L)
        return player
    }

    /**
     * Moves both clocks the overlay depends on: Compose's frame clock for the fade and Robolectric's
     * main looper for the auto-hide delay.
     */
    private fun advanceOverlayClock(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    // --- the bar is gone -------------------------------------------------------

    @Test
    fun `the phone has no bottom control bar`() {
        render(PlaybackRequests.movie(movie))

        BAR_CONTROLS.forEach { tag -> compose.onNodeWithTag(tag).assertDoesNotExist() }
        // The three buttons that replace it are there instead.
        PHONE_BUTTONS.forEach { tag -> compose.onNodeWithTag(tag).assertExists() }
    }

    @Test
    fun `the phone has no channel buttons even where the shell offers zapping`() {
        render(PlaybackRequests.live(source, channel), durationMs = 0L, onZap = { })

        compose.onNodeWithTag("btn_channel_prev").assertDoesNotExist()
        compose.onNodeWithTag("btn_channel_next").assertDoesNotExist()
        compose.onNodeWithTag("btn_player_tracks").assertDoesNotExist()
    }

    // --- the three buttons -----------------------------------------------------

    @Test
    fun `the audio and close buttons share the top corner`() {
        render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_close_player")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(52.dp)
            .assertHeightIsEqualTo(52.dp)
            .assertHasClickAction()
        compose.onNodeWithTag("btn_player_audio")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(52.dp)
            .assertHeightIsEqualTo(52.dp)
            .assertHasClickAction()

        val close = compose.onNodeWithTag("btn_close_player").getUnclippedBoundsInRoot()
        val audio = compose.onNodeWithTag("btn_player_audio").getUnclippedBoundsInRoot()
        val title = compose.onNodeWithText(movie.name).getUnclippedBoundsInRoot()

        assertTrue("the audio button sits to the left of the close button", audio.right <= close.left)
        assertTrue("neither button overlaps the title", title.right <= audio.left)
    }

    @Test
    fun `the timeline shares the bottom row with the play button`() {
        render(PlaybackRequests.movie(movie))

        val surface = compose.onNodeWithTag("player_surface").getUnclippedBoundsInRoot()
        val play = compose.onNodeWithTag("btn_play_pause").getUnclippedBoundsInRoot()
        val timeline = compose.onNodeWithTag("player_timeline").getUnclippedBoundsInRoot()

        assertTrue("the play button sits left of the timeline", play.right <= timeline.left)
        assertTrue(
            "the row keeps 16 dp above the bottom edge",
            timeline.bottom <= surface.bottom - 16.dp,
        )
        assertTrue(
            "the whole row is anchored to the bottom",
            timeline.top >= surface.bottom - 120.dp,
        )
        assertTrue(
            "the play button shares the row's bottom inset",
            play.bottom <= surface.bottom - 16.dp,
        )
    }

    @Test
    fun `the audio button opens and closes the track panel`() {
        render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("player_settings_panel").assertDoesNotExist()
        compose.onNodeWithTag("btn_player_audio").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("player_settings_panel").assertExists()

        compose.onNodeWithTag("btn_close_player_settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("player_settings_panel").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals("closing the panel must not close playback", 0, backCount)
        }

        // The note is a toggle: a second press opens the same panel again.
        compose.onNodeWithTag("btn_player_audio").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("player_settings_panel").assertExists()
    }

    @Test
    fun `the round play button pauses and plays`() {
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
    fun `the button shows pause while playing and play when paused`() {
        render(PlaybackRequests.movie(movie))

        compose.onNodeWithContentDescription(
            compose.activity.getString(R.string.player_pause_description),
        ).assertExists()

        compose.onNodeWithTag("btn_play_pause").performClick()
        compose.waitForIdle()

        compose.onNodeWithContentDescription(
            compose.activity.getString(R.string.player_play_description),
        ).assertExists()

        compose.onNodeWithTag("btn_play_pause").performClick()
        compose.waitForIdle()

        compose.onNodeWithContentDescription(
            compose.activity.getString(R.string.player_pause_description),
        ).assertExists()
    }

    @Test
    fun `a double tap on the round play button never seeks`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_play_pause").performTouchInput { doubleClick(center) }
        compose.waitForIdle()

        assertTrue("the button owns its presses", player.seekPositions.isEmpty())
        compose.onNodeWithTag("seek_feedback").assertDoesNotExist()
    }

    // --- auto-hide -------------------------------------------------------------

    @Test
    fun `the three buttons hide with the overlay and come back on a tap`() {
        render(PlaybackRequests.movie(movie))

        PHONE_BUTTONS.forEach { tag -> compose.onNodeWithTag(tag).assertExists() }

        advanceOverlayClock(CONTROLS_HIDE_DELAY_MS)

        // A hidden overlay must leave no invisible touch targets behind.
        PHONE_BUTTONS.forEach { tag -> compose.onNodeWithTag(tag).assertDoesNotExist() }

        compose.onNodeWithTag("player_surface").performTouchInput { click() }
        compose.waitForIdle()

        PHONE_BUTTONS.forEach { tag ->
            compose.onNodeWithTag(tag).assertExists().assertHasClickAction()
        }
    }

    // --- live ------------------------------------------------------------------

    @Test
    fun `live on the phone has no rail and the tap seek stays blocked`() {
        val player = render(PlaybackRequests.live(source, channel), durationMs = 0L, onZap = { })

        compose.onNodeWithTag("player_seek_rail").assertDoesNotExist()
        compose.onNodeWithTag("btn_play_pause").assertExists()
        compose.onNodeWithTag("btn_player_audio").assertExists()

        compose.onNodeWithTag("player_surface").performTouchInput {
            down(center)
            up()
            advanceEventTime(80L)
            down(center)
            up()
        }
        compose.waitForIdle()

        assertTrue("live must never take a seek", player.seekPositions.isEmpty())
        compose.onNodeWithTag("seek_feedback").assertDoesNotExist()
    }

    // --- the television is untouched -------------------------------------------

    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun `the television keeps its control bar`() {
        render(PlaybackRequests.movie(movie), touchFirst = false)

        listOf(
            "btn_play_pause",
            "btn_seek_back",
            "btn_seek_forward",
            "btn_player_tracks",
            "player_seek_rail",
        ).forEach { tag -> compose.onNodeWithTag(tag).assertExists() }

        compose.onNodeWithTag("btn_player_audio").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "sv-w1280dp-h720dp")
    fun `the television keeps its channel buttons on live`() {
        render(
            PlaybackRequests.live(source, channel),
            durationMs = 0L,
            onZap = { },
            touchFirst = false,
        )

        compose.onNodeWithTag("btn_channel_prev").assertExists()
        compose.onNodeWithTag("btn_channel_next").assertExists()
        compose.onNodeWithTag("btn_player_audio").assertDoesNotExist()
    }
}
