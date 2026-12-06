package com.northstream.tv.playback

import android.os.Looper
import androidx.media3.common.PlaybackException
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackSource
import com.northstream.tv.playback.internal.ExoPlaybackEngine
import com.northstream.tv.playback.internal.ReconnectPolicy
import com.northstream.tv.playback.internal.ReconnectScheduler
import com.northstream.tv.ui.RecordingPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Where a stream continues after an absolute seek (phase 10.14).
 *
 * The seek rail only moves the running player; retry, a format fallback and a reconnect all read the
 * position the stream failed on. These tests prove that the position the viewer searched to is the
 * one every recovery path comes back to, and that a seek is what gets saved on close.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlayerSeekPositionTest {

    private companion object {
        const val DURATION_MS = 7_200_000L
        const val SOUGHT_MS = 300_000L
    }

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
    private var player = RecordingPlayer(Looper.getMainLooper()).apply { durationMs = DURATION_MS }

    private fun engine(): ExoPlaybackEngine = ExoPlaybackEngine(
        RuntimeEnvironment.getApplication(),
        scheduler = scheduler,
        reconnectPolicy = ReconnectPolicy(),
        playerFactory = { player },
    )

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun request(vararg urls: String, isLive: Boolean = false): PlaybackRequest = PlaybackRequest(
        title = "Film",
        subtitle = "Action",
        sources = urls.map { PlaybackSource(it) },
        contentKey = if (isLive) "live:1" else "vod:1",
        isLive = isLive,
    )

    private val first = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mp4"
    private val second = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mkv"

    private fun started(request: PlaybackRequest): ExoPlaybackEngine {
        val engine = engine()
        engine.prepare(request)
        player.publishState()
        idle()
        return engine
    }

    private fun parseError() = PlaybackException(
        "bad container",
        null,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    )

    private fun networkError() = PlaybackException(
        "connection lost",
        null,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    )

    /**
     * Seeks the running film and lets the player follow, the way a real player does. The fake only
     * records the seek, so the position has to be moved explicitly - the same pattern the older
     * position tests use.
     */
    private fun seek(engine: ExoPlaybackEngine): PlaybackController {
        val controller = PlaybackController(engine)
        assertTrue("a VOD film may be seeked", controller.seekTo(SOUGHT_MS))
        assertEquals(listOf(SOUGHT_MS), player.seekPositions)
        player.moveTo(SOUGHT_MS)
        idle()
        return controller
    }

    @Test
    fun `a retry after a seek resumes at the sought position`() {
        val engine = started(request(first))
        seek(engine)

        engine.handleFatalError(parseError())
        assertNotNull("the stream failed", engine.state.value.failure)

        engine.retry()

        assertEquals(SOUGHT_MS, player.mediaStartPositions.last())
    }

    @Test
    fun `a format fallback after a seek keeps the position`() {
        val engine = started(request(first, second))
        seek(engine)

        engine.handleFatalError(parseError())

        assertEquals(
            "the next format starts where the viewer searched to",
            SOUGHT_MS,
            player.mediaStartPositions.last(),
        )
        assertEquals("both formats were tried", 2, player.setMediaItemCalls)
    }

    @Test
    fun `a reconnect after a seek resumes at the sought position`() {
        val engine = started(request(first))
        seek(engine)

        engine.handleFatalError(networkError())
        assertNotNull("a reconnect is pending", scheduler.pending)
        scheduler.firePending()

        assertEquals(SOUGHT_MS, player.mediaStartPositions.last())
    }

    @Test
    fun `a seek is what gets saved when the player closes`() {
        val engine = started(request(first))
        val controller = seek(engine)
        var saved: Pair<Long, Long>? = null

        controller.close(isLive = false) { positionMs, durationMs -> saved = positionMs to durationMs }

        assertEquals(SOUGHT_MS, saved?.first)
        assertEquals(DURATION_MS, saved?.second)
        assertTrue("closing releases the player", player.releaseCalled)
    }

    @Test
    fun `a seek after the end is applied and leaves the ended state`() {
        val engine = started(request(first))
        val controller = PlaybackController(engine)
        player.finish()
        idle()
        assertTrue("the film has ended", player.isEnded)

        assertTrue(controller.seekTo(60_000L))

        assertFalse("a seek after the end must not stay ended", player.isEnded)
        assertEquals(listOf(60_000L), player.seekPositions)
    }

    @Test
    fun `a live stream with a dvr window is never seeked through the controller`() {
        val live = request(first, isLive = true)
        val engine = started(live)
        // A DVR channel reports a duration; only the request itself says it is live.
        val controller = PlaybackController(engine)
        controller.start(live, 0L)
        player.moveTo(42_000L)

        assertFalse(controller.seekTo(SOUGHT_MS))

        assertTrue("live has no position to search", player.seekPositions.isEmpty())
    }
}
