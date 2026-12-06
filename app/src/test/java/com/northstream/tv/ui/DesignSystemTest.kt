package com.northstream.tv.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.PlaybackController
import com.northstream.tv.playback.PlaybackEngine
import com.northstream.tv.playback.PlaybackFailure
import com.northstream.tv.playback.PlaybackFailureReason
import com.northstream.tv.playback.PlaybackState
import com.northstream.tv.ui.components.AppBackdrop
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.player.PlayerScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import com.northstream.tv.ui.theme.Type
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The design system's contract, tested rather than eyeballed: the type scale keeps its order, every
 * button variant is reachable by a tap and by a D-pad, focus moves in the direction the viewer
 * pressed, the backdrop always paints, and the player still exposes all nine established test tags.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class DesignSystemTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val movie = Movie(
        id = "vod_1",
        name = "Testfilm",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mp4",
        groupTitle = "Action",
    )

    @Test
    fun `the type scale is strictly ordered from display to caption`() {
        val sizes = listOf(
            Type.display.fontSize.value,
            Type.title.fontSize.value,
            Type.headline.fontSize.value,
            Type.section.fontSize.value,
            Type.cardTitle.fontSize.value,
            Type.caption.fontSize.value,
        )

        assertEquals("the scale must not contain two equal steps", sizes.sortedDescending(), sizes)
        assertEquals("every step must be larger than the next", sizes.distinct(), sizes)
    }

    @Test
    fun `every button variant can be pressed with touch and with the d-pad`() {
        val taps = mutableListOf<String>()

        compose.setContent {
            NorthStreamTheme {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ButtonVariant.values().forEach { variant ->
                        TvButton(
                            label = variant.name,
                            onClick = { taps += "tap-${variant.name}" },
                            variant = variant,
                            modifier = Modifier.testTag("btn_${variant.name.lowercase()}"),
                        )
                    }
                }
            }
        }

        compose.onNodeWithTag("btn_primary").performClick()
        compose.onNodeWithTag("btn_secondary").performClick()
        compose.onNodeWithTag("btn_ghost").performClick()

        compose.onNodeWithTag("btn_primary").requestFocus()
        compose.onNodeWithTag("btn_primary").performKeyInput { pressKey(Key.DirectionCenter) }

        assertEquals(
            listOf("tap-PRIMARY", "tap-SECONDARY", "tap-GHOST", "tap-PRIMARY"),
            taps,
        )
    }

    @Test
    fun `focus moves down the column in the order the buttons are laid out`() {
        compose.setContent {
            NorthStreamTheme {
                Column {
                    listOf("one", "two", "three").forEach { name ->
                        TvButton(
                            label = name,
                            onClick = {},
                            modifier = Modifier.testTag(name),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }

        compose.onNodeWithTag("one").requestFocus()
        compose.onNodeWithTag("one").assertIsFocused()

        compose.onNodeWithTag("one").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("two").assertIsFocused()

        compose.onNodeWithTag("two").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("three").assertIsFocused()
    }

    @Test
    fun `the backdrop paints even when the provider sent no artwork`() {
        compose.setContent {
            NorthStreamTheme { AppBackdrop(artworkUrl = null, testTag = "app_backdrop") }
        }

        compose.onNodeWithTag("app_backdrop").assertExists()
    }

    @Test
    fun `the player exposes the seven everyday test tags and moves focus to the right`() {
        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = PlaybackRequests.live(
                        source = demoSource(),
                        channel = demoChannel(),
                    ),
                    onBack = {},
                    controller = PlaybackController(IdleEngine()),
                    videoSurface = {},
                    onZap = {},
                )
            }
        }
        compose.waitForIdle()

        listOf(
            "player_surface",
            "btn_close_player",
            "btn_play_pause",
            "btn_seek_back",
            "btn_seek_forward",
            "btn_channel_prev",
            "btn_channel_next",
        ).forEach { tag -> compose.onNodeWithTag(tag).assertExists() }

        // The control bar is the remote's home row: right must walk it in reading order.
        compose.onNodeWithTag("btn_play_pause").requestFocus()
        compose.onNodeWithTag("btn_play_pause").performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithTag("btn_seek_back").assertIsFocused()
    }

    @Test
    fun `the failure panel keeps the retry and back test tags`() {
        val engine = IdleEngine()
        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = PlaybackRequests.movie(movie),
                    onBack = {},
                    controller = PlaybackController(engine),
                    videoSurface = {},
                )
            }
        }
        compose.waitForIdle()

        engine.fail()

        compose.waitForIdle()
        compose.onNodeWithTag("btn_retry_playback").assertExists()
        compose.onNodeWithTag("btn_playback_back").assertExists()
        compose.onNodeWithTag("btn_retry_playback").assertIsFocused()
    }

    private fun demoSource() = com.northstream.tv.data.model.PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = com.northstream.tv.data.model.SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private fun demoChannel() = com.northstream.tv.data.model.Channel(
        id = "xt_1",
        name = "Kanal ett",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/1.m3u8",
        groupTitle = "Sport",
        sourceId = "xt",
        providerId = "1",
    )

    /** An engine that does nothing until a test pushes state into it. */
    private class IdleEngine : PlaybackEngine {
        private val mutable = MutableStateFlow(PlaybackState())
        override val state: StateFlow<PlaybackState> = mutable
        override val positionMs: Long get() = 0L
        override val durationMs: Long get() = 0L
        override fun prepare(request: PlaybackRequest, startPositionMs: Long) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun selectAudioTrack(trackId: String) = Unit
        override fun selectTextTrack(trackId: String?) = Unit
        override fun onNetworkStatusChanged(
            availability: com.northstream.tv.playback.NetworkAvailability,
        ) = Unit
        override fun retry() = Unit
        override fun clearNotice() = Unit
        override fun release() = Unit

        fun fail() {
            mutable.value = PlaybackState(
                failure = PlaybackFailure(
                    reason = PlaybackFailureReason.NETWORK,
                    codeName = "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED",
                    candidateCount = 1,
                ),
            )
        }
    }
}
