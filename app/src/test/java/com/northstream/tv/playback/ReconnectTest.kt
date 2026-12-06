package com.northstream.tv.playback

import android.os.Looper
import androidx.media3.common.PlaybackException
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.internal.ExoPlaybackEngine
import com.northstream.tv.playback.internal.ReconnectPolicy
import com.northstream.tv.playback.internal.ReconnectScheduler
import com.northstream.tv.ui.RecordingPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Reconnection behaviour at the engine level: temporary failures are retried a bounded number of
 * times, permanent ones are not, and nothing survives a channel change or a closed player.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReconnectTest {

    private class FakeScheduler : ReconnectScheduler {
        var pending: (() -> Unit)? = null
        var lastDelayMs = -1L
        var cancels = 0

        override fun postDelayed(delayMs: Long, block: () -> Unit) {
            lastDelayMs = delayMs
            pending = block
        }

        override fun cancelPending() {
            if (pending != null) cancels++
            pending = null
        }

        fun firePending() {
            val task = pending ?: error("no reconnect was scheduled")
            pending = null
            task()
        }
    }

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private fun channel(number: Int) = Channel(
        id = "xt_$number",
        name = "Kanal $number",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/$number.m3u8",
        groupTitle = "Sport",
        sourceId = "xt",
        providerId = "$number",
    )

    private val movie = Movie(
        id = "vod_1",
        name = "Film",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mp4",
        groupTitle = "Action",
    )

    private val scheduler = FakeScheduler()
    private var player = RecordingPlayer(Looper.getMainLooper())

    private fun start(request: PlaybackRequest): ExoPlaybackEngine {
        player = RecordingPlayer(Looper.getMainLooper())
        return ExoPlaybackEngine(
            RuntimeEnvironment.getApplication(),
            scheduler = scheduler,
            reconnectPolicy = ReconnectPolicy(),
            playerFactory = { player },
        ).also { it.prepare(request, 0L) }
    }

    private fun networkError() = PlaybackException(
        "connection lost",
        null,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    )

    private fun timeoutError() = PlaybackException(
        "timed out",
        null,
        PlaybackException.ERROR_CODE_TIMEOUT,
    )

    private fun parseError() = PlaybackException(
        "bad manifest",
        null,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
    )

    @Test
    fun `a temporary network error is retried instead of failing`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))

        engine.handleFatalError(networkError())

        val notice = engine.state.value.notice
        assertEquals(PlaybackNotice.Kind.RECONNECTING, notice?.kind)
        assertEquals(1, notice?.attempt)
        assertEquals("a live channel gets two attempts", 2, notice?.maxAttempts)
        assertNull("the viewer must not see a failure yet", engine.state.value.failure)
        assertTrue("a reconnect must be scheduled", scheduler.pending != null)
        assertTrue(
            "the delay must be the 1 s backoff plus or minus jitter, was ${scheduler.lastDelayMs}",
            scheduler.lastDelayMs in 800L..1_200L,
        )
    }

    @Test
    fun `a timeout is retried as well`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))

        engine.handleFatalError(timeoutError())

        assertEquals(PlaybackNotice.Kind.RECONNECTING, engine.state.value.notice?.kind)
    }

    @Test
    fun `the stream is loaded again when the network comes back`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        assertEquals(1, player.setMediaItemCalls)

        engine.handleFatalError(networkError())
        scheduler.firePending()

        assertEquals(2, player.setMediaItemCalls)
        assertEquals(channel(1).streamUrl, player.mediaUris.last())
        assertNull(engine.state.value.failure)
    }

    @Test
    fun `retries stop at the limit and end with a failure`() {
        val request = PlaybackRequests.live(source, channel(1))
        val engine = start(request)

        var guard = 0
        while (engine.state.value.failure == null && guard++ < 20) {
            engine.handleFatalError(networkError())
            if (scheduler.pending != null) scheduler.firePending()
        }

        assertNotNull("the viewer must eventually be told", engine.state.value.failure)
        assertEquals(PlaybackFailureReason.NETWORK, engine.state.value.failure?.reason)
        assertNull("nothing may stay scheduled", scheduler.pending)
        assertEquals(
            "each format gets one load plus two reconnects, and nothing more",
            request.sources.size * 3,
            player.setMediaItemCalls,
        )
    }

    @Test
    fun `a permanent error is not retried`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))

        engine.handleFatalError(parseError())

        assertNull("a parse error must never be retried", scheduler.pending)
        assertNotEquals(PlaybackNotice.Kind.RECONNECTING, engine.state.value.notice?.kind)
    }

    @Test
    fun `changing channel throws the pending reconnect away`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        engine.handleFatalError(networkError())
        val stale = scheduler.pending ?: error("expected a scheduled reconnect")

        engine.prepare(PlaybackRequests.live(source, channel(2)), 0L)
        val loadsAfterSwitch = player.setMediaItemCalls
        stale()

        assertNull(scheduler.pending)
        assertEquals("the old channel must not reload", loadsAfterSwitch, player.setMediaItemCalls)
        assertEquals(channel(2).streamUrl, player.mediaUris.last())
    }

    @Test
    fun `closing the player during a reconnect stops everything`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        engine.handleFatalError(networkError())
        val stale = scheduler.pending ?: error("expected a scheduled reconnect")

        engine.release()
        stale()

        assertTrue("the player must be released", player.releaseCalled)
        assertEquals("no stream may be loaded after release", 1, player.setMediaItemCalls)
    }

    @Test
    fun `live restarts at the live edge`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        player.moveTo(42_000L)

        engine.handleFatalError(networkError())
        scheduler.firePending()

        assertEquals(0L, player.mediaStartPositions.last())
    }

    @Test
    fun `a movie resumes where it stopped`() {
        val engine = start(PlaybackRequests.movie(movie))
        player.moveTo(42_000L)

        engine.handleFatalError(networkError())
        scheduler.firePending()

        assertEquals(42_000L, player.mediaStartPositions.last())
    }

    @Test
    fun `a movie gets fewer reconnects than a live channel`() {
        val policy = ReconnectPolicy()

        assertEquals(2, policy.maxAttempts(isLive = true))
        assertEquals(1, policy.maxAttempts(isLive = false))
    }

    @Test
    fun `the backoff doubles and stays inside its jitter window`() {
        val policy = ReconnectPolicy()

        repeat(20) { assertTrue(policy.delayFor(1) in 800L..1_200L) }
        repeat(20) { assertTrue(policy.delayFor(2) in 1_600L..2_400L) }
    }
}
