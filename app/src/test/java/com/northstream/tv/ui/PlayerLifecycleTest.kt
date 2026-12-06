package com.northstream.tv.ui

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import com.northstream.tv.MainActivity
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.player.Media3PlayerScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What happens when the viewer leaves the app mid-stream: audio stops, and returning resumes only
 * what the system paused.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class PlayerLifecycleTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val movie = Movie(
        id = "vod_501",
        name = "Testfilm",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
        groupTitle = "Action",
    )

    private fun render(): RecordingPlayer {
        val player = RecordingPlayer(Looper.getMainLooper())
        compose.setContent {
            NorthStreamTheme {
                Media3PlayerScreen(
                    request = PlaybackRequests.movie(movie),
                    onBack = {},
                    playerFactory = { player },
                    videoSurface = { },
                )
            }
        }
        compose.waitForIdle()
        return player
    }

    private fun background() {
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.waitForIdle()
    }

    private fun foreground() {
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
    }

    @Test
    fun `playback pauses when the app goes to the background`() {
        val player = render()
        assertTrue("playback should start", player.playWhenReadyCalls.lastOrNull() == true)

        background()

        assertEquals(false, player.playWhenReadyCalls.last())
    }

    @Test
    fun `returning to the app resumes what the system paused`() {
        val player = render()
        background()

        foreground()

        assertEquals(true, player.playWhenReadyCalls.last())
    }

    @Test
    fun `a pause the viewer made is not undone by returning`() {
        val player = render()
        compose.onNodeWithTag("btn_play_pause").performClick()
        compose.waitForIdle()
        assertEquals("the tap should pause", false, player.playWhenReadyCalls.last())

        background()
        foreground()

        assertEquals(false, player.playWhenReadyCalls.last())
    }

    @Test
    fun `a call that already paused playback still gets paused in the background`() {
        val player = render()
        compose.runOnIdle { player.startCall() }
        compose.waitForIdle()
        assertEquals("the call should stop the picture", false, player.isPlaying)

        background()

        // Without this explicit pause the player would keep its play intent and start audio by
        // itself the moment the call ends - while the app sits in the background.
        assertEquals(false, player.playWhenReadyCalls.last())

        compose.runOnIdle { player.endCall() }
        compose.waitForIdle()
        assertEquals("audio must not start in the background", false, player.isPlaying)
    }

    @Test
    fun `returning after the call ended resumes playback`() {
        val player = render()
        compose.runOnIdle { player.startCall() }
        background()
        compose.runOnIdle { player.endCall() }
        compose.waitForIdle()

        foreground()

        assertEquals(true, player.isPlaying)
    }

    @Test
    fun `returning while the call is still active keeps the audio off`() {
        val player = render()
        compose.runOnIdle { player.startCall() }
        background()

        foreground()

        // The play request is made, but the platform denies it while the call holds the focus.
        assertEquals(false, player.isPlaying)

        compose.runOnIdle { player.endCall() }
        compose.waitForIdle()
        assertEquals("playback resumes when the focus comes back", true, player.isPlaying)
    }

    @Test
    fun `the engine asks the platform for audio focus`() {
        val player = render()

        compose.runOnIdle { assertEquals(true, player.audioFocusHandled) }
    }

    @Test
    fun `rotation does not recreate the activity that owns the player`() {
        val context = compose.activity
        val info = context.packageManager.getActivityInfo(
            ComponentName(context, MainActivity::class.java),
            0,
        )
        val rotationRelevant = ActivityInfo.CONFIG_ORIENTATION or
            ActivityInfo.CONFIG_SCREEN_SIZE or
            ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or
            ActivityInfo.CONFIG_SCREEN_LAYOUT

        // Handling these in the manifest is what keeps the same activity - and therefore the same
        // engine instance and playback position - when the phone turns.
        assertEquals(rotationRelevant, info.configChanges and rotationRelevant)
    }
}
