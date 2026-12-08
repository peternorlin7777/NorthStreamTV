package com.northstream.tv.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Episode
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.NetworkAvailability
import com.northstream.tv.playback.PlaybackController
import com.northstream.tv.playback.PlaybackEngine
import com.northstream.tv.playback.PlaybackFailure
import com.northstream.tv.playback.PlaybackFailureReason
import com.northstream.tv.playback.PlaybackState
import com.northstream.tv.playback.PlaybackStatus
import com.northstream.tv.ui.player.Media3PlayerScreen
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
 * Phase 12.4: what happens when a film or an episode plays to its end.
 *
 * A normal finish is not a closing the viewer made, so the player returns to the screen it came
 * from through the one closing path the X and the back gesture already use. Everything that path
 * carries - the saved position, the single release, the focus restoration in the library behind the
 * player - comes for free; this file is about the trigger and its limits:
 *
 * - only VOD (film and episode) ever returns, live never does,
 * - the return happens exactly once per playback, however many ENDED updates arrive,
 * - a failure, a superseded end or an end from a previous stream closes nothing,
 * - the position is still saved as finished, so the item leaves "Fortsätt titta".
 *
 * The trigger is verified on the overlay, not through the app root: the shells build
 * `Media3PlayerScreen` without an injectable `playerFactory`, so an ENDED cannot be driven through
 * `NorthStreamApp` in Robolectric. The restoration itself hangs on `playbackClosedToken`, which is
 * the existing, separately tested BACK path.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class PlayerEndOfPlaybackTest {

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

    private val secondMovie = movie.copy(id = "vod_502", name = "Andra filmen")

    /** The interface the player reports when it is closed, once per test. */
    private var backCount = 0

    /** Everything the overlay handed to `onProgress`, in order. */
    private val savedPositions = mutableListOf<Pair<Long, Long>>()

    /** Renders the real host around a recording player, as the player tests do. */
    private fun render(request: PlaybackRequest, durationMs: Long = DURATION_MS): RecordingPlayer {
        val player = RecordingPlayer(Looper.getMainLooper()).apply { this.durationMs = durationMs }
        backCount = 0
        savedPositions.clear()
        compose.setContent {
            NorthStreamTheme {
                Media3PlayerScreen(
                    request = request,
                    onBack = { backCount++ },
                    onProgress = { positionMs, durationMsValue -> savedPositions += positionMs to durationMsValue },
                    playerFactory = { player },
                    videoSurface = { },
                )
            }
        }
        compose.waitForIdle()
        return player
    }

    /**
     * Renders the overlay around a scripted engine, for the cases a real player cannot produce on
     * demand: an end followed by a new stream, and a failure state.
     */
    private fun renderScripted(request: PlaybackRequest, engine: ScriptedEngine): PlaybackController {
        backCount = 0
        val controller = PlaybackController(engine)
        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = request,
                    onBack = { backCount++ },
                    controller = controller,
                    videoSurface = { },
                )
            }
        }
        compose.waitForIdle()
        return controller
    }

    // --- the return itself -----------------------------------------------------

    @Test
    fun `a film that plays to the end returns to where it came from`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.runOnIdle { player.moveTo(DURATION_MS) }
        compose.runOnIdle { player.finish() }
        compose.waitForIdle()

        assertEquals("the end of a film returns to the library", 1, backCount)
        assertEquals("the player is released exactly once", 1, player.releaseCalls)
    }

    @Test
    fun `an episode that plays to the end returns to its series`() {
        val player = render(PlaybackRequests.episode(series, episode))

        compose.runOnIdle { player.finish() }
        compose.waitForIdle()

        assertEquals("the end of an episode returns to the series", 1, backCount)
        assertEquals(1, player.releaseCalls)
    }

    @Test
    fun `a live stream that ends leaves the player open`() {
        val player = render(PlaybackRequests.live(source, channel), durationMs = 0L)

        compose.runOnIdle { player.finish() }
        compose.waitForIdle()

        assertEquals("live must never be closed by the end of its stream", 0, backCount)
        assertTrue("the live player keeps running", !player.releaseCalled)
        compose.onNodeWithTag("btn_close_player").assertExists()
    }

    @Test
    fun `the end of a film saves a finished position`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.runOnIdle { player.moveTo(DURATION_MS) }
        compose.runOnIdle { player.finish() }
        compose.waitForIdle()

        val saved = savedPositions.last()
        assertEquals("the position is saved where the film ended", DURATION_MS, saved.first)
        assertEquals(DURATION_MS, saved.second)
        assertTrue(
            "the saved entry counts as finished, so it leaves Fortsätt titta",
            ContinueWatchingEntry(
                key = "vod:vod_501",
                title = "Testfilm",
                positionMs = saved.first,
                durationMs = saved.second,
            ).isFinished,
        )
    }

    // --- exactly once ----------------------------------------------------------

    @Test
    fun `repeated end updates close the player exactly once`() {
        val engine = ScriptedEngine()
        renderScripted(PlaybackRequests.movie(movie), engine)

        compose.runOnIdle { engine.ready() }
        compose.runOnIdle { engine.end() }
        compose.waitForIdle()
        assertEquals("the first end returns", 1, backCount)

        // The same playback reports its end again (a repeated update, or a seek back followed by
        // the credits): the player must not be closed twice.
        compose.runOnIdle { engine.ready() }
        compose.runOnIdle { engine.end() }
        compose.waitForIdle()

        assertEquals("a second end must not close the player again", 1, backCount)
        assertEquals("and must not release it again", 1, engine.releaseCalls)
    }

    @Test
    fun `back still closes playback exactly once`() {
        val player = render(PlaybackRequests.movie(movie))

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertEquals("back is unchanged", 1, backCount)
        assertEquals(1, player.releaseCalls)
    }

    // --- what must never close the player --------------------------------------

    @Test
    fun `a failure never closes the player`() {
        val engine = ScriptedEngine()
        renderScripted(PlaybackRequests.movie(movie), engine)

        compose.runOnIdle { engine.ready() }
        compose.runOnIdle { engine.fail(PlaybackFailureReason.START_TIMEOUT) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_retry_playback").assertExists()

        compose.runOnIdle { engine.fail(PlaybackFailureReason.STALLED) }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_retry_playback").assertExists()

        compose.runOnIdle { engine.fail(PlaybackFailureReason.NETWORK) }
        compose.waitForIdle()

        assertEquals("a failure is retried, not closed", 0, backCount)
        assertEquals("the player is kept for the retry", 0, engine.releaseCalls)
    }

    @Test
    fun `an end that is gone before the overlay reacts closes nothing`() {
        val engine = ScriptedEngine()
        renderScripted(PlaybackRequests.movie(movie), engine)

        // Both updates land in one frame, so composition only ever sees the stream after the end:
        // the superseded end must not close the player, and no close may be left scheduled.
        compose.runOnIdle { engine.ready() }
        compose.runOnIdle { engine.end(); engine.ready() }
        compose.waitForIdle()

        assertEquals("a superseded end must not close the player", 0, backCount)
        assertEquals(0, engine.releaseCalls)

        compose.runOnIdle { engine.end() }
        compose.waitForIdle()

        assertEquals("the stream still returns at its own end", 1, backCount)
    }

    @Test
    fun `a stale end can never close the next playback`() {
        val engine = ScriptedEngine()
        var request by mutableStateOf(PlaybackRequests.movie(movie))
        val controller = PlaybackController(engine)
        backCount = 0

        compose.setContent {
            NorthStreamTheme {
                PlayerScreen(
                    request = request,
                    onBack = { backCount++ },
                    controller = controller,
                    videoSurface = { },
                )
            }
        }
        compose.waitForIdle()

        compose.runOnIdle { engine.ready() }
        compose.runOnIdle { engine.end() }
        compose.waitForIdle()
        assertEquals(1, backCount)

        // The screen is reused for the next film while the engine still reports the old end.
        compose.runOnIdle { request = PlaybackRequests.movie(secondMovie) }
        compose.waitForIdle()
        assertEquals("an end from the previous stream must not close the new one", 1, backCount)

        compose.runOnIdle { engine.ready() }
        compose.runOnIdle { engine.end() }
        compose.waitForIdle()

        assertEquals("the new playback still returns at its own end", 2, backCount)
    }

    /**
     * An engine whose state a test sets directly, so the overlay can be driven through statuses a
     * real player cannot be made to produce on demand. It counts releases, which is what the
     * closing path is observed through.
     */
    private class ScriptedEngine : PlaybackEngine {

        private val mutable = MutableStateFlow(PlaybackState())
        override val state: StateFlow<PlaybackState> = mutable
        override val positionMs: Long = 120_000L
        override val durationMs: Long = DURATION_MS

        var releaseCalls = 0
            private set

        override fun prepare(request: PlaybackRequest, startPositionMs: Long) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun selectAudioTrack(trackId: String) = Unit
        override fun selectTextTrack(trackId: String?) = Unit
        override fun onNetworkStatusChanged(availability: NetworkAvailability) = Unit
        override fun retry() = Unit
        override fun clearNotice() = Unit

        override fun release() {
            releaseCalls++
        }

        fun ready() {
            mutable.value = PlaybackState(
                status = PlaybackStatus.READY,
                isPlaying = true,
                playWhenReady = true,
            )
        }

        fun end() {
            mutable.value = PlaybackState(status = PlaybackStatus.ENDED)
        }

        fun fail(reason: PlaybackFailureReason) {
            mutable.value = PlaybackState(
                status = PlaybackStatus.BUFFERING,
                failure = PlaybackFailure(
                    reason = reason,
                    codeName = reason.name.lowercase(),
                    candidateCount = 1,
                ),
            )
        }
    }

}

/** The length of the film in these tests: long enough that a saved end is never a resume point. */
private const val DURATION_MS = 7_200_000L
