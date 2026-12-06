package com.northstream.tv.playback

import android.os.Looper
import androidx.media3.common.PlaybackException
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.internal.ExoPlaybackEngine
import com.northstream.tv.playback.internal.ReconnectScheduler
import com.northstream.tv.ui.RecordingPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Network-aware reconnection (fas 8.3).
 *
 * The reconnect policy itself is untouched: these tests only verify what the device's network state
 * adds to it - no attempts while there is nothing to reach, one attempt when a validated connection
 * returns, and no attempt ever on behalf of a viewer who paused, zapped or left.
 *
 * The network is a plain `onNetworkStatusChanged` call, so every test is deterministic and does not
 * depend on the machine running it having - or not having - internet.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NetworkReconnectTest {

    private class FakeScheduler : ReconnectScheduler {
        var pending: (() -> Unit)? = null

        /** How many timers were posted; more than one for one reconnect would be a duplicate. */
        var posts = 0
        var lastDelayMs = -1L

        override fun postDelayed(delayMs: Long, block: () -> Unit) {
            posts++
            lastDelayMs = delayMs
            pending = block
        }

        override fun cancelPending() {
            pending = null
        }

        fun fire() {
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

    private val scheduler = FakeScheduler()
    private var player = RecordingPlayer(Looper.getMainLooper())

    private fun start(
        request: PlaybackRequest,
        scheduler: ReconnectScheduler = this.scheduler,
    ): ExoPlaybackEngine {
        player = RecordingPlayer(Looper.getMainLooper())
        return ExoPlaybackEngine(
            RuntimeEnvironment.getApplication(),
            scheduler = scheduler,
            playerFactory = { player },
        ).also { it.prepare(request, 0L) }
    }

    private fun networkError() = PlaybackException(
        "connection lost",
        null,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    )

    @Test
    fun `losing the network stops the reconnect and keeps the stream`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))

        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        engine.handleFatalError(networkError())

        assertEquals(
            "the viewer must be told that the internet is gone, not that the channel failed",
            PlaybackNotice.Kind.NETWORK_OFFLINE,
            engine.state.value.notice?.kind,
        )
        assertNull("no reconnect may be scheduled without a network", scheduler.pending)
        assertNull("and the stream must not be reported as failed", engine.state.value.failure)
        assertEquals("nothing may be reloaded", 1, player.setMediaItemCalls)
    }

    @Test
    fun `losing the network during a reconnect cancels it`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        engine.handleFatalError(networkError())
        assertNotNull("a transient error still schedules a reconnect", scheduler.pending)

        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)

        assertNull("the pending reconnect must be cancelled", scheduler.pending)
        assertEquals(1, player.setMediaItemCalls)
    }

    @Test
    fun `playback resumes when a validated network returns`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        engine.handleFatalError(networkError())

        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)
        assertNotNull("the connection coming back must start one reconnect", scheduler.pending)
        scheduler.fire()

        assertEquals(2, player.setMediaItemCalls)
        assertEquals(channel(1).streamUrl, player.mediaUris.last())
        assertNull(engine.state.value.failure)
    }

    @Test
    fun `a network without validation is treated as no usable internet`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))

        engine.onNetworkStatusChanged(NetworkAvailability.UNVALIDATED)
        engine.handleFatalError(networkError())

        assertEquals(
            PlaybackNotice.Kind.NETWORK_WAITING,
            engine.state.value.notice?.kind,
        )
        assertNull("an unvalidated network cannot play a stream either", scheduler.pending)

        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)
        assertNotNull("validation finishing is what starts the reconnect", scheduler.pending)
    }

    @Test
    fun `the waiting message is removed when the network returns without an interruption`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))

        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        assertEquals(
            PlaybackNotice.Kind.NETWORK_OFFLINE,
            engine.state.value.notice?.kind,
        )

        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)

        assertNull("a message about a connection that works again must go away", engine.state.value.notice)
        assertNull("and nothing may be reloaded: playback never stopped", scheduler.pending)
        assertEquals(1, player.setMediaItemCalls)
    }

    @Test
    fun `a network switch does not duplicate the reconnect`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))

        engine.handleFatalError(networkError())
        assertEquals(1, scheduler.posts)

        // Wi-Fi to mobile: same state repeated, then the handover events in either order.
        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)
        engine.onNetworkStatusChanged(NetworkAvailability.UNVALIDATED)
        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)

        assertNotNull(scheduler.pending)
        scheduler.fire()
        assertEquals("exactly one extra load, no parallel process", 2, player.setMediaItemCalls)
        assertNull(scheduler.pending)
    }

    @Test
    fun `rapid network changes keep a single reconnect process`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        engine.handleFatalError(networkError())

        repeat(5) {
            engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)
            engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        }
        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)

        assertNotNull(scheduler.pending)
        assertEquals("nothing may be loaded before the timer fires", 1, player.setMediaItemCalls)
        scheduler.fire()
        assertEquals("one reconnect, however many events arrived", 2, player.setMediaItemCalls)
        assertNull("and nothing stays scheduled", scheduler.pending)
    }

    @Test
    fun `a viewer's pause is not undone by the network coming back`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        engine.pause()

        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        engine.handleFatalError(networkError())
        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)

        assertNull("a resumed network must not start playback behind a paused viewer", scheduler.pending)
        assertEquals(1, player.setMediaItemCalls)
        assertNull(engine.state.value.failure)
    }

    @Test
    fun `changing channel while offline never reconnects the old channel`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        engine.handleFatalError(networkError())

        engine.prepare(PlaybackRequests.live(source, channel(2)), 0L)
        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)

        assertNull(scheduler.pending)
        assertEquals(channel(2).streamUrl, player.mediaUris.last())
        assertEquals("only the new channel was loaded", 2, player.setMediaItemCalls)
    }

    @Test
    fun `leaving the player while offline starts nothing`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        engine.handleFatalError(networkError())

        engine.release()
        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)
        engine.handleFatalError(networkError())

        assertNull(scheduler.pending)
        assertEquals(1, player.setMediaItemCalls)
        assertTrue(player.releaseCalled)
    }

    @Test
    fun `a cancelled load never starts another retry`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        engine.release()

        // The load Media3 aborts because the player went away reports a network-shaped error; it
        // must not be mistaken for a provider failure and start a retry loop.
        engine.handleFatalError(networkError())
        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)

        assertNull(scheduler.pending)
        assertEquals(1, player.setMediaItemCalls)
    }

    @Test
    fun `a timer that fires after the network went away does not load`() {
        // A timer can already be on its way to the main thread when the loss arrives; the engine
        // cannot rely on cancelPending() having removed it.
        val stubborn = object : ReconnectScheduler {
            var pending: (() -> Unit)? = null
            override fun postDelayed(delayMs: Long, block: () -> Unit) {
                pending = block
            }

            override fun cancelPending() = Unit
        }
        val engine = start(PlaybackRequests.live(source, channel(1)), stubborn)
        engine.handleFatalError(networkError())
        val alreadyPosted = stubborn.pending ?: error("expected a scheduled reconnect")

        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        alreadyPosted()

        assertEquals("a stale timer must not load without a network", 1, player.setMediaItemCalls)
        assertEquals(
            PlaybackNotice.Kind.NETWORK_OFFLINE,
            engine.state.value.notice?.kind,
        )
        assertNull(engine.state.value.failure)
    }

    @Test
    fun `a pause during the backoff is honoured and play resumes the retry`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        engine.handleFatalError(networkError())

        engine.pause()
        scheduler.fire()

        assertEquals("a retry must not undo a pause", 1, player.setMediaItemCalls)

        engine.play()
        assertNotNull("the viewer's play press resumes the retry", scheduler.pending)
        scheduler.fire()

        assertEquals(2, player.setMediaItemCalls)
    }

    @Test
    fun `a stale error cannot add a second reconnect`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        engine.handleFatalError(networkError())

        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)
        val postsAfterOnline = scheduler.posts

        // The load that died while the network was away reports its error late.
        engine.handleFatalError(networkError())

        assertEquals("the outstanding reconnect is the only one", postsAfterOnline, scheduler.posts)
        scheduler.fire()
        assertEquals(2, player.setMediaItemCalls)
        assertNull(scheduler.pending)
    }

    @Test
    fun `an outage never refills the retry budget of a candidate`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))

        engine.handleFatalError(networkError())
        scheduler.fire()
        engine.handleFatalError(networkError())
        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)
        scheduler.fire()

        assertEquals("initial load plus two reconnects, not three", 3, player.setMediaItemCalls)

        // The budget for this format is spent, so the next format is tried instead of a third
        // reconnect - regardless of how many network events arrived in between.
        engine.handleFatalError(networkError())
        assertEquals(1, engine.state.value.candidateIndex)
        assertNull(scheduler.pending)
    }

    @Test
    fun `an outage does not spend the reconnect budget`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))

        engine.handleFatalError(networkError())
        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)

        val notice = engine.state.value.notice
        assertEquals(
            "the cancelled attempt is handed back, so the retry is attempt 1 again",
            1,
            notice?.attempt,
        )
        scheduler.fire()
        assertEquals("a live channel still has its full budget", 2, player.setMediaItemCalls)
    }
}
