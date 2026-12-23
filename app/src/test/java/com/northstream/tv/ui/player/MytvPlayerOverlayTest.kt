package com.northstream.tv.ui.player

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.VideoScale
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The MYTV player overlay after the review fixes: one volume button (no duplicate), its label
 * follows the muted state, and pressing it asks the controller to toggle the player's own mute.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class MytvPlayerOverlayTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val source = PlaylistSource(
        id = "xt_player",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val movie = Movie(
        id = "vod_1",
        name = "Testfilm",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mp4",
        groupTitle = "Action",
    )

    private fun showOverlay(muted: Boolean, onToggleMute: () -> Unit = {}) {
        compose.setContent {
            NorthStreamMobileTheme {
                MytvPlayerOverlay(
                    request = PlaybackRequests.movie(source, movie),
                    playing = true,
                    buffering = false,
                    failureMessage = null,
                    statusMessage = null,
                    controlsVisible = true,
                    settingsOpen = false,
                    positionMs = 0L,
                    durationMs = 3_600_000L,
                    seekable = true,
                    audioTracks = emptyList(),
                    textTracks = emptyList(),
                    videoScale = VideoScale.FIT,
                    muted = muted,
                    onTogglePlay = {},
                    onSeekBy = {},
                    onSeekTo = {},
                    onRetry = {},
                    onClose = {},
                    onToggleSettings = {},
                    onCloseSettings = {},
                    onSelectAudio = {},
                    onSelectText = {},
                    onSelectScale = {},
                    onToggleMute = onToggleMute,
                    onInteraction = {},
                    safePadding = PaddingValues(0.dp),
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `only one volume button is drawn and pressing it toggles mute`() {
        var toggles = 0
        showOverlay(muted = false, onToggleMute = { toggles++ })

        compose.onNodeWithTag("mytv_player_volume_center").assertExists()
        assertTrue(
            "the duplicate top-bar volume button must be gone",
            compose.onAllNodesWithTag("mytv_player_volume").fetchSemanticsNodes().isEmpty(),
        )
        compose.onNodeWithContentDescription(context.getString(R.string.mytv_player_volume_off))
            .assertExists()

        compose.onNodeWithTag("mytv_player_volume_center").performClick()
        compose.waitForIdle()
        assertEquals(1, toggles)
    }

    @Test
    fun `a muted player shows the turn-sound-on label`() {
        var toggles = 0
        showOverlay(muted = true, onToggleMute = { toggles++ })

        compose.onNodeWithContentDescription(context.getString(R.string.mytv_player_volume_on))
            .assertExists()
        compose.onNodeWithTag("mytv_player_volume_center").performClick()
        compose.waitForIdle()
        assertEquals(1, toggles)
    }
}
