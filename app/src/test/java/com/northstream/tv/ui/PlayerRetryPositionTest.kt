package com.northstream.tv.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackSource
import com.northstream.tv.playback.NetworkAvailability
import com.northstream.tv.playback.PlaybackController
import com.northstream.tv.playback.PlaybackEngine
import com.northstream.tv.playback.PlaybackFailure
import com.northstream.tv.playback.PlaybackFailureReason
import com.northstream.tv.playback.PlaybackState
import com.northstream.tv.playback.PlaybackStatus
import com.northstream.tv.ui.player.PlayerScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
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
 * The overlay side of phase 10.3: "Försök igen" asks the engine to retry and never touches the
 * position itself, and the failure panel gives way once the retry is running.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class PlayerRetryPositionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val movieRequest = PlaybackRequest(
        title = "Testfilm",
        subtitle = "Action",
        sources = listOf(PlaybackSource("http://panel.example:8080/movie/testuser/synthetic-pass/1.mp4")),
        contentKey = "vod:1",
    )

    @Test
    fun `retrying from the failure panel keeps the position and asks the engine once`() {
        val engine = StubEngine()
        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = movieRequest,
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

        compose.onNodeWithTag("btn_retry_playback").performClick()
        compose.waitForIdle()

        assertEquals("one retry per press", 1, engine.retryCalls)
        assertTrue("the overlay never seeks by itself", engine.seeks.isEmpty())
        assertEquals("the position is left to the engine", 120_000L, engine.positionMs)

        engine.recovering()
        compose.waitForIdle()

        assertTrue(
            "the failure panel must give way to the retry",
            compose.onAllNodesWithTag("btn_retry_playback").fetchSemanticsNodes().isEmpty(),
        )
    }

    /** An engine at 2:00 that fails on demand; the retry is what the test watches. */
    private class StubEngine : PlaybackEngine {
        private val mutable = MutableStateFlow(PlaybackState(status = PlaybackStatus.READY, isPlaying = true))
        override val state: StateFlow<PlaybackState> = mutable
        override val positionMs: Long = 120_000L
        override val durationMs: Long = 7_200_000L

        var retryCalls = 0
        val seeks = mutableListOf<Long>()

        override fun prepare(request: PlaybackRequest, startPositionMs: Long) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) {
            seeks += positionMs
        }

        override fun selectAudioTrack(trackId: String) = Unit
        override fun selectTextTrack(trackId: String?) = Unit
        override fun onNetworkStatusChanged(availability: NetworkAvailability) = Unit

        override fun retry() {
            retryCalls++
            recovering()
        }

        override fun clearNotice() = Unit
        override fun release() = Unit

        fun fail() {
            mutable.value = PlaybackState(
                status = PlaybackStatus.IDLE,
                failure = PlaybackFailure(
                    reason = PlaybackFailureReason.NETWORK,
                    codeName = "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED",
                    candidateCount = 1,
                ),
            )
        }

        fun recovering() {
            mutable.value = PlaybackState(status = PlaybackStatus.BUFFERING, playWhenReady = true)
        }
    }
}
