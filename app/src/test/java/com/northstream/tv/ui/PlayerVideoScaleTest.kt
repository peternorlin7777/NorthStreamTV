package com.northstream.tv.ui

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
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
 * The picture formats, through the real Media3 surface: every choice must land on the video view,
 * and none of them may touch the stream.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class PlayerVideoScaleTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val movie = Movie(
        id = "vod_501",
        name = "Testfilm",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
        groupTitle = "Action",
    )

    @Test
    fun `each picture format resizes the view without reloading the stream`() {
        val player = RecordingPlayer(Looper.getMainLooper())
        compose.setContent {
            NorthStreamTheme {
                Media3PlayerScreen(
                    request = PlaybackRequests.movie(movie),
                    onBack = {},
                    playerFactory = { player },
                )
            }
        }
        compose.waitForIdle()

        assertEquals(
            "the default must stay Media3's own fit",
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            playerView().resizeMode,
        )

        compose.onNodeWithTag("btn_player_tracks").performClick()

        compose.onNodeWithTag("scale_fill").performClick()
        compose.waitForIdle()
        assertEquals(
            "Fill must stretch the picture to the screen",
            AspectRatioFrameLayout.RESIZE_MODE_FILL,
            playerView().resizeMode,
        )

        compose.onNodeWithTag("scale_zoom").performClick()
        compose.waitForIdle()
        assertEquals(
            "Zoom must crop the picture",
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            playerView().resizeMode,
        )

        compose.onNodeWithTag("scale_fit").performClick()
        compose.waitForIdle()
        assertEquals(
            "Fit must go back to the whole picture",
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            playerView().resizeMode,
        )

        assertEquals("changing the picture format must not reload the stream", 1, player.setMediaItemCalls)
        assertTrue("changing the picture format must not seek", player.seekPositions.isEmpty())
        assertTrue("playback must not be restarted", !player.releaseCalled)
    }

    /** The Media3 view is created by the host, so the test looks it up in the activity's hierarchy. */
    private fun playerView(): PlayerView {
        var found: PlayerView? = null
        compose.activityRule.scenario.onActivity { activity ->
            found = activity.window.decorView.findPlayerView()
        }
        return found ?: error("no PlayerView was attached")
    }

    private fun View.findPlayerView(): PlayerView? = when (this) {
        is PlayerView -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findPlayerView() }
        else -> null
    }
}
