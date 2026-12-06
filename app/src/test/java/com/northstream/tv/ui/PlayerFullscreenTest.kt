package com.northstream.tv.ui

import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.northstream.tv.ui.player.PlayerFullscreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The orientation policy of fullscreen playback: landscape while playing, the activity's own
 * orientation afterwards, and nothing at all on a television.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class PlayerFullscreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `touch playback locks the screen to landscape`() {
        compose.setContent { PlayerFullscreen(enabled = true) }
        compose.waitForIdle()

        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            compose.activity.requestedOrientation,
        )
    }

    @Test
    fun `leaving playback restores the previous orientation`() {
        var playing by mutableStateOf(true)
        compose.setContent { if (playing) PlayerFullscreen(enabled = true) }
        compose.waitForIdle()

        compose.runOnUiThread { playing = false }
        compose.waitForIdle()

        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            compose.activity.requestedOrientation,
        )
    }

    @Test
    fun `tearing the player down while the activity is recreated leaves the window unlocked`() {
        compose.setContent { PlayerFullscreen(enabled = true) }
        compose.waitForIdle()

        // The window is destroyed with the player still open. Tearing the fullscreen down must not
        // throw, and the new activity must not be left locked to landscape.
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()

        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            compose.activity.requestedOrientation,
        )
    }

    @Test
    fun `a television is left untouched`() {
        compose.setContent { PlayerFullscreen(enabled = false) }
        compose.waitForIdle()

        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            compose.activity.requestedOrientation,
        )
    }
}
