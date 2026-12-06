package com.northstream.tv.playback

import android.os.Looper
import androidx.media3.common.PlaybackException
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackSource
import com.northstream.tv.playback.internal.ExoPlaybackEngine
import com.northstream.tv.playback.internal.ReconnectPolicy
import com.northstream.tv.playback.internal.ReconnectScheduler
import com.northstream.tv.ui.RecordingPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Where a stream starts again after it failed (phase 10.3).
 *
 * A film that already resumed must continue where it stopped when the viewer retries it or when the
 * next format is tried. Live must always go to the live edge, and a new stream may never inherit the
 * previous one's place. The tests drive the engine's real error path (the same entry point Media3
 * calls) against a player that records the start position of every load it is given.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackPositionTest {

    private class FakeScheduler : ReconnectScheduler {
        var pending: (() -> Unit)? = null

        override fun postDelayed(delayMs: Long, block: () -> Unit) {
            pending = block
        }

        override fun cancelPending() {
            pending = null
        }

        fun firePending() {
            val task = pending ?: error("no reconnect was scheduled")
            pending = null
            task()
        }
    }

    private val scheduler = FakeScheduler()
    private var player = RecordingPlayer(Looper.getMainLooper())

    private fun engine(): ExoPlaybackEngine = ExoPlaybackEngine(
        RuntimeEnvironment.getApplication(),
        scheduler = scheduler,
        reconnectPolicy = ReconnectPolicy(),
        playerFactory = { player },
    )

    /** Idles the main looper so the listener events Media3 queues for the engine are delivered. */
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun request(
        vararg urls: String,
        isLive: Boolean = false,
    ): PlaybackRequest = PlaybackRequest(
        title = "Film",
        subtitle = "Action",
        sources = urls.map { PlaybackSource(it) },
        contentKey = if (isLive) "live:1" else "vod:1",
        isLive = isLive,
    )

    private val first = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mp4"
    private val second = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mkv"
    private val third = "http://panel.example:8080/movie/testuser/synthetic-pass/1.avi"

    /**
     * Prepares [request] and lets the first READY arrive, which is what marks the resume as applied
     * — the state a stream is in when a viewer has been watching for a while.
     */
    private fun started(request: PlaybackRequest, startPositionMs: Long = 0L): ExoPlaybackEngine {
        val engine = engine()
        engine.prepare(request, startPositionMs)
        player.publishState()
        idle()
        return engine
    }

    private fun parseError() = PlaybackException(
        "bad container",
        null,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    )

    private fun httpError() = PlaybackException(
        "gone",
        null,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    )

    private fun networkError() = PlaybackException(
        "connection lost",
        null,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    )

    @Test
    fun `a movie retried after a failure resumes where it stopped`() {
        val engine = started(request(first))
        player.moveTo(120_000L)

        engine.handleFatalError(parseError())
        assertNotNull("the stream failed", engine.state.value.failure)

        engine.retry()

        assertEquals(120_000L, player.mediaStartPositions.last())
        assertNull("a retry must not announce a resume", engine.state.value.notice)
        assertTrue("nothing may be seeked twice", player.seekPositions.isEmpty())
    }

    @Test
    fun `a live channel retried after a failure returns to the live edge`() {
        val engine = started(request(first, isLive = true))
        player.moveTo(42_000L)

        engine.handleFatalError(parseError())
        engine.retry()

        assertEquals(0L, player.mediaStartPositions.last())
        assertTrue("live is never seeked", player.seekPositions.isEmpty())
    }

    @Test
    fun `the next format starts where the failed one stopped`() {
        val engine = started(request(first, second, third))
        player.moveTo(90_000L)

        engine.handleFatalError(httpError())

        assertEquals(second, player.mediaUris.last())
        assertEquals(90_000L, player.mediaStartPositions.last())
        assertNull("the second format has not failed", engine.state.value.failure)
        assertEquals(PlaybackNotice.Kind.TRYING_NEXT_FORMAT, engine.state.value.notice?.kind)
    }

    @Test
    fun `a live fallback starts at the live edge`() {
        val engine = started(request(first, second, isLive = true))
        player.moveTo(42_000L)

        engine.handleFatalError(httpError())

        assertEquals(second, player.mediaUris.last())
        assertEquals(0L, player.mediaStartPositions.last())
        assertTrue("live is never seeked", player.seekPositions.isEmpty())
    }

    @Test
    fun `a retry before the first READY starts from the stored resume`() {
        val engine = engine()
        // No READY yet: the viewer's stored resume position has not been applied.
        engine.prepare(request(first), startPositionMs = 60_000L)

        engine.handleFatalError(parseError())
        engine.retry()

        assertEquals("the reload itself starts at the beginning", 0L, player.mediaStartPositions.last())

        player.publishState()
        idle()

        assertEquals(
            "the stored resume position is applied once, when the stream is ready",
            listOf(60_000L),
            player.seekPositions,
        )
    }

    @Test
    fun `a channel change forgets the failed position`() {
        val engine = started(request(first))
        player.moveTo(90_000L)
        engine.handleFatalError(parseError())

        engine.prepare(request("http://panel.example:8080/movie/testuser/synthetic-pass/2.mp4"), 7_000L)

        assertTrue(
            "the failed stream's place may never be used for the next one",
            player.mediaStartPositions.none { it == 90_000L },
        )
        assertTrue(
            "the failed stream's place may never be seeked for the next one",
            player.seekPositions.none { it == 90_000L },
        )
        assertEquals("the new stream starts from its own beginning", 0L, player.mediaStartPositions.last())
    }

    @Test
    fun `each film applies its own stored resume position`() {
        started(request(first), startPositionMs = 90_000L)
        assertEquals(listOf(90_000L), player.seekPositions)

        // A second film opened on its own player, with its own stored resume position.
        player = RecordingPlayer(Looper.getMainLooper())
        started(
            request("http://panel.example:8080/movie/testuser/synthetic-pass/2.mp4"),
            startPositionMs = 7_000L,
        )

        assertEquals("only the new film's own position is applied", listOf(7_000L), player.seekPositions)
    }

    @Test
    fun `a seek made during the backoff is where the stream resumes`() {
        val engine = started(request(first))
        player.moveTo(120_000L)

        engine.handleFatalError(networkError())
        assertNotNull("a reconnect is pending", scheduler.pending)

        // The viewer skips forward while the engine waits to reconnect.
        engine.seekTo(150_000L)
        player.moveTo(150_000L)

        scheduler.firePending()

        assertEquals(150_000L, player.mediaStartPositions.last())
    }

    @Test
    fun `a reconnect without a seek keeps the position it failed on`() {
        val engine = started(request(first))
        player.moveTo(120_000L)

        engine.handleFatalError(networkError())
        scheduler.firePending()

        assertEquals(
            "a manual seek is not needed for the reconnect to keep the place",
            120_000L,
            player.mediaStartPositions.last(),
        )
    }

    @Test
    fun `duplicate failure callbacks restart only once`() {
        val engine = started(request(first))
        player.moveTo(120_000L)

        engine.handleFatalError(parseError())
        val loadsAfterFailure = player.setMediaItemCalls
        engine.handleFatalError(parseError())

        assertEquals("the stream may not be loaded twice", loadsAfterFailure, player.setMediaItemCalls)
        assertTrue(player.seekPositions.isEmpty())

        engine.retry()
        assertEquals(120_000L, player.mediaStartPositions.last())
    }

    @Test
    fun `a duplicate error during the backoff does not spend the budget twice`() {
        val engine = started(request(first))
        player.moveTo(120_000L)

        engine.handleFatalError(networkError())
        engine.handleFatalError(networkError())
        assertEquals("no second load before the timer fires", 1, player.setMediaItemCalls)

        scheduler.firePending()

        assertEquals(2, player.setMediaItemCalls)
        assertEquals(120_000L, player.mediaStartPositions.last())
    }

    @Test
    fun `a film that failed at the very start still restarts at the start`() {
        val engine = started(request(first))

        engine.handleFatalError(parseError())
        engine.retry()

        assertEquals(0L, player.mediaStartPositions.last())
        assertTrue(player.seekPositions.isEmpty())
    }

    @Test
    fun `a film that failed near its end keeps that position`() {
        val engine = started(request(first))
        player.moveTo(7_000_000L)

        engine.handleFatalError(parseError())
        engine.retry()

        assertEquals(7_000_000L, player.mediaStartPositions.last())
    }

    @Test
    fun `every format keeps the place, and the last failure still reports it`() {
        val engine = started(request(first, second, third))
        player.moveTo(90_000L)

        engine.handleFatalError(httpError())
        player.moveTo(95_000L)
        engine.handleFatalError(httpError())

        assertEquals(third, player.mediaUris.last())
        assertEquals(95_000L, player.mediaStartPositions.last())

        val loadsBeforeFailure = player.setMediaItemCalls
        engine.handleFatalError(httpError())

        assertNotNull("the viewer must be told when every format failed", engine.state.value.failure)
        assertEquals(3, engine.state.value.failure?.candidateCount)
        assertEquals("no format is left to load", loadsBeforeFailure, player.setMediaItemCalls)
    }

    @Test
    fun `a retried film reports the resumed position, so progress is not written down to zero`() {
        val engine = started(request(first))
        player.moveTo(120_000L)

        engine.handleFatalError(parseError())
        engine.retry()

        // The position the viewer is at after the retry - what closing the player stores. A stream
        // that had restarted at 0:00 would report 0 here and overwrite the continue-watching entry.
        assertEquals(120_000L, engine.positionMs)
    }

    @Test
    fun `the controller saves the current position of a retried film, never a reset zero`() {
        val engine = StubEngine(positionMs = 121_000L, durationMs = 7_200_000L)
        val controller = PlaybackController(engine)

        var savedAt: Long? = null
        controller.saveProgress(isLive = false) { position, _ -> savedAt = position }

        assertEquals(121_000L, savedAt)
    }

    @Test
    fun `the controller does not save a position for live or before anything played`() {
        val live = StubEngine(positionMs = 121_000L, durationMs = 7_200_000L)
        var liveSaved = false
        PlaybackController(live).saveProgress(isLive = true) { _, _ -> liveSaved = true }
        assertTrue("live has no position to store", !liveSaved)

        val idle = StubEngine(positionMs = 0L, durationMs = 7_200_000L)
        var idleSaved = false
        PlaybackController(idle).saveProgress(isLive = false) { _, _ -> idleSaved = true }
        assertTrue("nothing meaningful has been watched yet", !idleSaved)
    }

    /** An engine the controller can talk to without Media3. */
    private class StubEngine(
        override val positionMs: Long,
        override val durationMs: Long,
    ) : PlaybackEngine {
        private val mutable = MutableStateFlow(PlaybackState())
        override val state: StateFlow<PlaybackState> = mutable
        override fun prepare(request: PlaybackRequest, startPositionMs: Long) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun selectAudioTrack(trackId: String) = Unit
        override fun selectTextTrack(trackId: String?) = Unit
        override fun onNetworkStatusChanged(availability: NetworkAvailability) = Unit
        override fun retry() = Unit
        override fun clearNotice() = Unit
        override fun release() = Unit
    }
}
