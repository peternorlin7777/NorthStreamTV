package com.northstream.tv.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Episode
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.player.PlayerScreen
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
 * Player overlay behaviour: the X button exists for every playback type, closes playback through
 * the same path as the back gesture, and actually stops/releases the single player instance.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class PlayerScreenTest {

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

    private val series = SeriesDetail(
        id = "series_900",
        name = "Testserie",
        seasons = emptyList(),
    )

    private val episode = Episode(
        id = "ep_1",
        title = "Första avsnittet",
        season = 1,
        number = 1,
        streamUrl = "http://panel.example:8080/series/testuser/synthetic-pass/7001.mp4",
    )

    private var backCount = 0

    /** Minimal media3 player that records the calls the player screen makes. */
    private class RecordingPlayer(looper: Looper) : SimpleBasePlayer(looper) {
        var stopCalled = false
        var releaseCalled = false
        var prepared = false
        var lastMediaItems = 0
        private var playing = false
        private var hasMedia = false

        override fun getState(): State {
            val builder = State.Builder()
                .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
                .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaybackState(if (hasMedia) Player.STATE_READY else Player.STATE_IDLE)
            if (hasMedia) {
                // Media3 rejects a READY state without a playlist entry.
                builder.setPlaylist(
                    listOf(
                        MediaItemData.Builder("test-item")
                            .setMediaItem(MediaItem.fromUri("https://example.com/test.mp4"))
                            .build(),
                    ),
                )
                builder.setCurrentMediaItemIndex(0)
            }
            return builder.build()
        }

        override fun handleSetMediaItems(
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<*> {
            lastMediaItems = mediaItems.size
            hasMedia = true
            return Futures.immediateVoidFuture()
        }

        override fun handlePrepare(): ListenableFuture<*> {
            prepared = true
            return Futures.immediateVoidFuture()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            playing = playWhenReady
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            stopCalled = true
            return Futures.immediateVoidFuture()
        }

        override fun handleRelease(): ListenableFuture<*> {
            releaseCalled = true
            return Futures.immediateVoidFuture()
        }
    }

    private fun render(request: PlaybackRequest): RecordingPlayer {
        val player = RecordingPlayer(Looper.getMainLooper())
        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = request,
                    onBack = { backCount++ },
                    playerFactory = { player },
                    videoSurface = { },
                )
            }
        }
        return player
    }

    @Test
    fun `live playback shows a close button`() {
        render(PlaybackRequests.live(source, channel))

        compose.onNodeWithTag("btn_close_player").assertExists()
        compose.onNodeWithText("Sportkanalen").assertExists()
    }

    @Test
    fun `movie playback shows a close button`() {
        render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_close_player").assertExists()
        compose.onNodeWithText("Testfilm").assertExists()
    }

    @Test
    fun `episode playback shows a close button`() {
        render(PlaybackRequests.episode(series, episode))

        compose.onNodeWithTag("btn_close_player").assertExists()
        compose.onNodeWithText("Testserie").assertExists()
    }

    @Test
    fun `close button releases the player and returns to the previous screen`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_close_player").performClick()

        compose.runOnIdle {
            assertEquals(1, backCount)
            assertTrue("player should be released", player.releaseCalled)
        }
    }

    @Test
    fun `back gesture uses the same close path`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

        compose.runOnIdle {
            assertEquals(1, backCount)
            assertTrue("player should be released", player.releaseCalled)
        }
    }

    @Test
    fun `close button is reachable with the d-pad and closes on OK`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_play_pause").requestFocus()
        compose.onNodeWithTag("btn_play_pause").performKeyInput { pressKey(Key.DirectionUp) }

        compose.onNodeWithTag("btn_close_player").assertIsFocused()
        compose.onNodeWithTag("btn_close_player").performKeyInput { pressKey(Key.DirectionCenter) }

        compose.runOnIdle {
            assertEquals(1, backCount)
            assertTrue(player.releaseCalled)
        }
    }

    @Test
    fun `channel keys zap on the same player instance`() {
        var factoryCalls = 0
        var request by mutableStateOf(PlaybackRequests.live(source, channel))
        val zaps = mutableListOf<Int>()
        val player = RecordingPlayer(Looper.getMainLooper())

        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = request,
                    onBack = {},
                    onZap = { zaps += it },
                    playerFactory = {
                        factoryCalls++
                        player
                    },
                    videoSurface = { },
                )
            }
        }

        compose.onNodeWithTag("btn_close_player").performKeyInput { pressKey(Key.ChannelUp) }
        compose.onNodeWithTag("btn_close_player").performKeyInput { pressKey(Key.ChannelDown) }
        compose.runOnIdle { assertEquals(listOf(-1, 1), zaps) }

        // The parent swaps the channel; the existing player is reused for the new stream.
        compose.runOnIdle {
            request = PlaybackRequests.live(source, channel.copy(id = "xt_102", name = "Nyhetskanalen"))
        }
        compose.waitForIdle()

        compose.onNodeWithText("Nyhetskanalen").assertExists()
        assertEquals("a channel change must not create a second player", 1, factoryCalls)
        assertTrue(player.prepared)
    }

    @Test
    fun `rapid channel changes keep the last one on one player`() {
        var factoryCalls = 0
        var request by mutableStateOf(PlaybackRequests.live(source, channel))
        val player = RecordingPlayer(Looper.getMainLooper())

        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = request,
                    onBack = {},
                    onZap = { },
                    playerFactory = {
                        factoryCalls++
                        player
                    },
                    videoSurface = { },
                )
            }
        }

        compose.runOnIdle {
            request = PlaybackRequests.live(
                source,
                channel.copy(id = "xt_102", name = "Mellan"),
            )
        }
        compose.runOnIdle {
            request = PlaybackRequests.live(
                source,
                channel.copy(id = "xt_103", name = "Sist valda"),
            )
        }
        compose.waitForIdle()

        compose.onNodeWithText("Sist valda").assertExists()
        assertEquals("only the last selection may win", 1, factoryCalls)
    }

    @Test
    fun `on screen zap buttons are offered for live playback`() {
        val zaps = mutableListOf<Int>()
        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = PlaybackRequests.live(source, channel),
                    onBack = {},
                    onZap = { zaps += it },
                    playerFactory = { RecordingPlayer(Looper.getMainLooper()) },
                    videoSurface = { },
                )
            }
        }

        compose.onNodeWithTag("btn_channel_next").performClick()
        compose.onNodeWithTag("btn_channel_prev").performClick()

        compose.runOnIdle { assertEquals(listOf(1, -1), zaps) }
    }

    @Test
    fun `zap controls are hidden for movies`() {
        render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_channel_next").assertDoesNotExist()
        compose.onNodeWithTag("btn_channel_prev").assertDoesNotExist()
    }

    /**
     * Moves both clocks the player overlay depends on, without sleeping in real time: the Compose
     * frame clock drives the fade animation and Robolectric's main looper drives the hide delay.
     */
    private fun advanceOverlayClock(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    @Test
    @Config(qualifiers = "sv-w411dp-h891dp")
    fun `phone playback hides the overlay after the delay and a tap restarts it`() {
        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = PlaybackRequests.live(source, channel),
                    onBack = {},
                    playerFactory = { RecordingPlayer(Looper.getMainLooper()) },
                    videoSurface = { },
                    touchFirst = true,
                )
            }
        }

        compose.onNodeWithText("Sportkanalen").assertExists()

        // Just before the hide delay ends, the overlay must still be fully there.
        advanceOverlayClock(5_000)
        compose.onNodeWithText("Sportkanalen").assertExists()
        compose.onNodeWithTag("btn_play_pause").assertExists()

        // After the delay passes without interaction the whole overlay leaves the composition.
        advanceOverlayClock(1_500)
        compose.onNodeWithText("Sportkanalen").assertDoesNotExist()
        compose.onNodeWithTag("btn_close_player").assertDoesNotExist()
        compose.onNodeWithTag("btn_play_pause").assertDoesNotExist()

        // A tap brings the overlay back ...
        compose.onNodeWithTag("player_surface").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithText("Sportkanalen").assertExists()
        compose.onNodeWithTag("btn_play_pause").assertExists()

        // ... and re-arms the full delay instead of hiding straight away.
        advanceOverlayClock(5_000)
        compose.onNodeWithText("Sportkanalen").assertExists()

        advanceOverlayClock(1_500)
        compose.onNodeWithText("Sportkanalen").assertDoesNotExist()
        compose.onNodeWithTag("btn_close_player").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "sv-w411dp-h891dp")
    fun `phone playback hides the overlay on tap and shows it again`() {
        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = PlaybackRequests.live(source, channel),
                    onBack = {},
                    playerFactory = { RecordingPlayer(Looper.getMainLooper()) },
                    videoSurface = { },
                    touchFirst = true,
                )
            }
        }

        compose.onNodeWithText("Sportkanalen").assertExists()
        compose.onNodeWithTag("btn_close_player").assertExists()

        compose.onNodeWithTag("player_surface").performTouchInput { click() }
        compose.waitForIdle()

        compose.onNodeWithText("Sportkanalen").assertDoesNotExist()
        compose.onNodeWithTag("btn_close_player").assertDoesNotExist()
        compose.onNodeWithTag("btn_play_pause").assertDoesNotExist()

        compose.onNodeWithTag("player_surface").performTouchInput { click() }
        compose.waitForIdle()

        compose.onNodeWithText("Sportkanalen").assertExists()
        compose.onNodeWithTag("btn_close_player").assertExists()
    }

    @Test
    fun `play pause and skip controls are available`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.onNodeWithTag("btn_play_pause").assertExists()
        compose.onNodeWithTag("btn_seek_back").assertExists()
        compose.onNodeWithTag("btn_seek_forward").assertExists()

        compose.onNodeWithTag("btn_play_pause").performClick()
        compose.waitForIdle()
        assertTrue(player.prepared)
    }
}
