package com.northstream.tv.playback

import android.os.Looper
import androidx.media3.common.PlaybackException
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.data.playback.PlaybackSource
import com.northstream.tv.playback.internal.ExoPlaybackEngine
import com.northstream.tv.playback.internal.PlaybackWatchdog
import com.northstream.tv.playback.internal.ReconnectScheduler
import com.northstream.tv.ui.RecordingPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The start and stall ceilings of the player.
 *
 * Everything here is driven through the *player's* state, not through a flag on the engine: the
 * fake reports `STATE_BUFFERING`/`STATE_READY` the way `ExoPlayer` does, the engine reacts through
 * its `Player.Listener`, and the watchdog reads `player.playbackState` when its deadline expires.
 * The timers are fake and the timeouts are milliseconds, so nothing waits 25 seconds.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackWatchdogTest {

    /**
     * A one-shot timer a test fires by hand.
     *
     * It keeps every task it was given, so a test can also run a task whose deadline the engine has
     * already cancelled - which is exactly the "late timeout" a real `Handler` may still deliver.
     */
    private class FakeScheduler : ReconnectScheduler {
        val posted = mutableListOf<() -> Unit>()
        var pending: (() -> Unit)? = null
        var lastDelayMs = -1L
        var cancels = 0

        override fun postDelayed(delayMs: Long, block: () -> Unit) {
            lastDelayMs = delayMs
            posted += block
            pending = block
        }

        override fun cancelPending() {
            if (pending != null) cancels++
            pending = null
        }

        fun firePending() {
            val task = pending ?: error("nothing was scheduled")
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

    /** Two candidates, so a format fallback can be driven. */
    private val twoCandidateLive = PlaybackRequest(
        title = "Zappkanal",
        subtitle = "Sport",
        sources = listOf(
            PlaybackSource("http://panel.example:8080/live/a.m3u8"),
            PlaybackSource("http://panel.example:8080/live/a.ts"),
        ),
        contentKey = "live:zapp",
        isLive = true,
    )

    private val reconnect = FakeScheduler()
    private val watchdogScheduler = FakeScheduler()
    private var player = RecordingPlayer(Looper.getMainLooper())
    private lateinit var watchdog: PlaybackWatchdog

    /** A clock the start budget is measured against; tests move it instead of sleeping. */
    private var now = 1_000L

    private val timeouts = PlaybackTimeouts(
        liveStartMs = LIVE_MS,
        vodStartMs = VOD_MS,
        stallMs = STALL_MS,
        minCandidateMs = CANDIDATE_MS,
    )

    /**
     * Builds an engine around a fresh fake player.
     *
     * [buffering] makes the player report `STATE_BUFFERING` from the start, which is what a real
     * player does between `prepare()` and the first picture. Without it the fake reports READY as
     * soon as an item is loaded, the way it always has.
     */
    private fun start(request: PlaybackRequest, buffering: Boolean = false): ExoPlaybackEngine {
        player = RecordingPlayer(Looper.getMainLooper())
        if (buffering) player.reportBuffering()
        watchdog = PlaybackWatchdog(watchdogScheduler)
        val engine = ExoPlaybackEngine(
            RuntimeEnvironment.getApplication(),
            scheduler = reconnect,
            watchdog = watchdog,
            timeouts = timeouts,
            nowMillis = { now },
            playerFactory = { player },
        )
        engine.prepare(request, 0L)
        return engine
    }

    private fun networkError() = PlaybackException(
        "connection lost",
        null,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    )

    private fun parseError() = PlaybackException(
        "bad manifest",
        null,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
    )

    // 1
    @Test
    fun `a live channel that never shows a picture fails after the live ceiling`() {
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)

        assertEquals("the live ceiling is the one for a channel", LIVE_MS, watchdogScheduler.lastDelayMs)

        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertEquals("only one candidate was loaded", 1, player.setMediaItemCalls)
    }

    // 2
    @Test
    fun `a film that never shows a picture fails after the on-demand ceiling`() {
        val engine = start(PlaybackRequests.movie(movie), buffering = true)

        assertEquals("a film waits longer than a channel", VOD_MS, watchdogScheduler.lastDelayMs)

        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
    }

    // 3
    @Test
    fun `a stream that had a picture and then stalls fails after the stall ceiling`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        assertNull("a stream that reached READY owns no deadline", watchdogScheduler.pending)

        player.reportBuffering()

        assertEquals(STALL_MS, watchdogScheduler.lastDelayMs)
        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.STALLED, engine.state.value.failure?.reason)
    }

    // 4
    @Test
    fun `buffering that returns to READY before the deadline is not a failure`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        player.reportBuffering()
        assertNotNull(watchdogScheduler.pending)

        player.reportReady()

        assertNull("the picture came back, so the deadline is gone", watchdogScheduler.pending)
        assertNull(engine.state.value.failure)
        assertEquals(PlaybackStatus.READY, engine.state.value.status)
    }

    // 5
    @Test
    fun `a pause during buffering cancels the deadline and resuming starts a new one`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        player.reportBuffering()
        assertNotNull(watchdogScheduler.pending)

        engine.pause()

        assertNull("a paused stream may stay paused as long as the viewer likes", watchdogScheduler.pending)
        assertNull(engine.state.value.failure)

        engine.play()

        assertEquals("the resume earns a full wait", STALL_MS, watchdogScheduler.lastDelayMs)
        assertNotNull(watchdogScheduler.pending)
    }

    // 6
    @Test
    fun `a channel chosen during a deadline is not failed by the old one`() {
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)
        val oldDeadline = watchdogScheduler.pending ?: error("the first channel should be waiting")

        engine.prepare(PlaybackRequests.live(source, channel(2)), 0L)
        oldDeadline.invoke()

        assertNull("the previous channel's deadline must not fail this one", engine.state.value.failure)
        assertEquals(channel(2).streamUrl, player.mediaUris.last())
    }

    // 7
    @Test
    fun `leaving the player cancels the deadline and nothing fires afterwards`() {
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)
        val deadline = watchdogScheduler.pending ?: error("a deadline should be pending")

        engine.release()
        deadline.invoke()

        assertNull(watchdogScheduler.pending)
        assertNull("a released engine reports nothing", engine.state.value.failure)
    }

    // 8
    @Test
    fun `a deadline armed for an older request is rejected by the engine`() {
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)

        // What the watchdog would deliver for a stream the viewer has already left: an older
        // request token and an older media item.
        watchdog.onTimeout?.invoke(-999, "stream-0", PlaybackWatchdog.Phase.START)

        assertNull(engine.state.value.failure)
    }

    // 9
    @Test
    fun `repeated firings produce exactly one timeout`() {
        val engine = start(PlaybackRequests.movie(movie), buffering = true)
        val deadline = watchdogScheduler.pending ?: error("a deadline should be pending")

        deadline.invoke()
        val failure = engine.state.value.failure
        assertNotNull(failure)

        // The same task delivered twice, as a careless timer or a second listener would.
        deadline.invoke()

        assertSame("the same failure, not a second one", failure, engine.state.value.failure)
    }

    // 10
    @Test
    fun `the timeout never releases the player itself`() {
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)

        watchdogScheduler.firePending()

        assertNotNull(engine.state.value.failure)
        assertEquals("a timeout only reports; the lifecycle still releases", 0, player.releaseCalls)

        engine.release()
        engine.release()

        assertEquals(1, player.releaseCalls)
    }

    // 11
    @Test
    fun `an offline network cancels the deadline instead of failing the stream`() {
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)
        assertNotNull(watchdogScheduler.pending)

        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)

        assertNull("waiting for the network is not a stall", watchdogScheduler.pending)
        assertNull(engine.state.value.failure)
        assertEquals(PlaybackNotice.Kind.NETWORK_OFFLINE, engine.state.value.notice?.kind)
    }

    // 12
    @Test
    fun `the deadline is armed again when the network comes back`() {
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)
        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        assertNull(watchdogScheduler.pending)

        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)

        assertNotNull("there is something to wait for again", watchdogScheduler.pending)
        assertEquals(LIVE_MS, watchdogScheduler.lastDelayMs)

        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
    }

    // 13
    @Test
    fun `normal playback never schedules a deadline`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))

        assertNull(watchdogScheduler.pending)
        assertNull(engine.state.value.failure)
        assertEquals(PlaybackStatus.READY, engine.state.value.status)
    }

    // 14
    @Test
    fun `a reconnect owns the wait and the watchdog takes over again after it`() {
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)
        assertNotNull(watchdogScheduler.pending)

        engine.handleFatalError(networkError())

        assertNull("the reconnect decides the timing now", watchdogScheduler.pending)
        assertNotNull("the reconnect must still be scheduled", reconnect.pending)

        reconnect.firePending()

        assertNull(reconnect.pending)
        assertNotNull("the reconnected load gets its own deadline", watchdogScheduler.pending)

        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertNull("a timeout must not schedule another reconnect", reconnect.pending)
    }

    // 15
    @Test
    fun `a late format candidate gets its own floor and the old deadline cannot fire it`() {
        val engine = start(twoCandidateLive, buffering = true)
        assertEquals(LIVE_MS, watchdogScheduler.lastDelayMs)

        // Most of the start budget is spent when the first format fails.
        now += LIVE_MS - 10
        engine.handleFatalError(parseError())

        assertEquals("the second format loads", "http://panel.example:8080/live/a.ts", player.mediaUris.last())
        assertEquals(
            "a candidate that starts late still gets the floor, not an instant failure",
            CANDIDATE_MS,
            watchdogScheduler.lastDelayMs,
        )

        // The first candidate's deadline, delivered late.
        watchdog.onTimeout?.invoke(-999, "stream-1", PlaybackWatchdog.Phase.START)
        assertNull(engine.state.value.failure)

        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertEquals("the failure counts both candidates", 2, engine.state.value.failure?.candidateCount)
    }

    // 16
    @Test
    fun `seeking and resuming do not turn into a permanent failure`() {
        val engine = start(PlaybackRequests.live(source, channel(1)))
        player.reportBuffering()
        assertEquals(STALL_MS, watchdogScheduler.lastDelayMs)

        engine.seekTo(5_000L)

        assertEquals("the seek gets a full wait of its own", STALL_MS, watchdogScheduler.lastDelayMs)
        assertNotNull(watchdogScheduler.pending)

        player.reportReady()

        assertNull(watchdogScheduler.pending)
        assertNull(engine.state.value.failure)
    }

    /** A request with [count] format candidates, so a fallback chain can be driven by hand. */
    private fun liveCandidates(count: Int) = PlaybackRequest(
        title = "Zappkanal",
        subtitle = "Sport",
        sources = (1..count).map { PlaybackSource("http://panel.example:8080/live/a$it.m3u8") },
        contentKey = "live:zapp",
        isLive = true,
    )

    /** The same, as a film: the on-demand ceiling is the one that applies. */
    private fun vodCandidates(count: Int) = PlaybackRequest(
        title = "Film",
        subtitle = "Action",
        sources = (1..count).map { PlaybackSource("http://panel.example:8080/movie/a$it.mp4") },
        contentKey = "vod:film",
        isLive = false,
    )

    // 17
    @Test
    fun `a live start can never exceed the active ceiling`() {
        val began = now
        val engine = start(liveCandidates(3), buffering = true)
        assertEquals(LIVE_MS, watchdogScheduler.lastDelayMs)

        // The first format spends the whole base budget and then fails.
        now += LIVE_MS
        engine.handleFatalError(parseError())

        assertEquals(
            "the untried format gets the one extension",
            CANDIDATE_MS,
            watchdogScheduler.lastDelayMs,
        )
        assertEquals("the second format is loaded", 2, player.setMediaItemCalls)

        // The extension is spent as well: a third format would need a deadline that cannot be met,
        // so the timeout is reported at once instead of arming another wait.
        now += CANDIDATE_MS
        engine.handleFatalError(parseError())

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertEquals("all three formats are counted", 3, engine.state.value.failure?.candidateCount)
        assertNull("no deadline is left beyond the ceiling", watchdogScheduler.pending)
        assertEquals(
            "33 seconds of active start, never more",
            LIVE_MS + CANDIDATE_MS,
            now - began,
        )
    }

    // 18
    @Test
    fun `a film start can never exceed the on-demand ceiling`() {
        val began = now
        val engine = start(vodCandidates(3), buffering = true)
        assertEquals(VOD_MS, watchdogScheduler.lastDelayMs)

        now += VOD_MS
        engine.handleFatalError(parseError())

        assertEquals(CANDIDATE_MS, watchdogScheduler.lastDelayMs)

        now += CANDIDATE_MS
        engine.handleFatalError(parseError())

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertNull(watchdogScheduler.pending)
        assertEquals(
            "38 seconds of active start, never more",
            VOD_MS + CANDIDATE_MS,
            now - began,
        )
    }

    // 19
    @Test
    fun `an untried format candidate may use the one extension`() {
        val engine = start(twoCandidateLive, buffering = true)

        now += LIVE_MS - 10
        engine.handleFatalError(parseError())

        assertEquals(
            "a candidate that starts with 10 ms left still gets the full extension",
            CANDIDATE_MS,
            watchdogScheduler.lastDelayMs,
        )
        assertNull("the stream is still being given its chance", engine.state.value.failure)
        assertNotNull(watchdogScheduler.pending)
    }

    // 20
    @Test
    fun `a reconnect can neither use nor reset the one extension`() {
        val engine = start(twoCandidateLive, buffering = true)

        now += LIVE_MS - 10
        engine.handleFatalError(networkError())
        reconnect.firePending()

        assertEquals(
            "a reconnect only gets what is left of the budget",
            LIVE_MS - (LIVE_MS - 10),
            watchdogScheduler.lastDelayMs,
        )

        // The same candidate failing again must still leave the extension for the untried format.
        now += 10
        engine.handleFatalError(parseError())

        assertEquals("the untried format still gets it", CANDIDATE_MS, watchdogScheduler.lastDelayMs)
        assertEquals(
            "the second format is the one loading",
            "http://panel.example:8080/live/a.ts",
            player.mediaUris.last(),
        )
    }

    // 21
    @Test
    fun `no number of candidates can buy more than the ceiling`() {
        val began = now
        val engine = start(liveCandidates(6), buffering = true)

        repeat(5) { engine.handleFatalError(parseError()) }

        assertEquals("every format is tried", 6, player.setMediaItemCalls)
        assertEquals(
            "candidates that never load long do not spend the budget",
            LIVE_MS,
            watchdogScheduler.lastDelayMs,
        )

        now += LIVE_MS + CANDIDATE_MS - 1
        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertEquals(
            "six formats never exceed the ceiling",
            LIVE_MS + CANDIDATE_MS - 1,
            now - began,
        )
    }

    // 22
    @Test
    fun `an outage during the start keeps the remaining budget`() {
        val began = now
        val engine = start(twoCandidateLive, buffering = true)

        now += 40
        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        assertNull(watchdogScheduler.pending)

        // A long outage in test milliseconds: none of it is charged to the stream.
        now += 600
        assertNull(engine.state.value.failure)
        assertNull(watchdogScheduler.pending)

        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)

        assertEquals(
            "the budget continues where the outage froze it",
            LIVE_MS - 40,
            watchdogScheduler.lastDelayMs,
        )

        now += LIVE_MS - 40
        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertEquals(
            "700 ms of wall clock, 100 ms of active start",
            LIVE_MS,
            (now - began) - 600,
        )
    }

    // 23
    @Test
    fun `the load after an outage is watched again with the preserved budget`() {
        val engine = start(twoCandidateLive, buffering = true)

        now += 30
        engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
        engine.handleFatalError(networkError())
        assertNull("an offline error waits for the network", watchdogScheduler.pending)
        assertEquals(PlaybackNotice.Kind.NETWORK_OFFLINE, engine.state.value.notice?.kind)

        now += 500
        engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)
        assertNotNull("the reconnect is scheduled", reconnect.pending)

        reconnect.firePending()

        assertNotNull("the reconnected load is watched again", watchdogScheduler.pending)
        assertEquals(
            "and it gets what the outage left, not a new budget",
            LIVE_MS - 30,
            watchdogScheduler.lastDelayMs,
        )

        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
    }

    // 24
    @Test
    fun `repeated outages never hand out a new budget or a new extension`() {
        val began = now
        val engine = start(liveCandidates(3), buffering = true)

        // 60 of the 100 ms budget is spent before the first outage; 40 ms is left.
        now += 60
        repeat(3) {
            engine.onNetworkStatusChanged(NetworkAvailability.OFFLINE)
            now += 300
            engine.onNetworkStatusChanged(NetworkAvailability.ONLINE)
        }

        assertEquals(
            "three outages leave the same 40 ms; they never refill anything",
            LIVE_MS - 60,
            watchdogScheduler.lastDelayMs,
        )

        now += LIVE_MS - 60
        engine.handleFatalError(parseError())
        assertEquals(
            "the untried format gets its one extension",
            CANDIDATE_MS,
            watchdogScheduler.lastDelayMs,
        )

        now += CANDIDATE_MS
        engine.handleFatalError(parseError())

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertEquals(
            "900 ms of outages are wall clock, not active start",
            LIVE_MS + CANDIDATE_MS,
            (now - began) - 3 * 300,
        )
    }

    // 25
    @Test
    fun `a picture after a timeout clears the report and the flag behind it`() {
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)

        watchdogScheduler.firePending()
        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)

        player.reportReady()

        assertNull("the error panel goes away when the picture arrives", engine.state.value.failure)
        assertEquals(PlaybackStatus.READY, engine.state.value.status)

        // The recovery re-arms the watch: a later stall must not spin without a timer.
        player.reportBuffering()

        assertEquals(STALL_MS, watchdogScheduler.lastDelayMs)
        assertNotNull(watchdogScheduler.pending)
    }

    // 26
    @Test
    fun `the buffering after a recovery can time out again`() {
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)
        val startDeadline = watchdogScheduler.pending ?: error("a deadline should be pending")

        startDeadline()
        val first = engine.state.value.failure
        assertNotNull(first)

        player.reportReady()
        player.reportBuffering()
        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.STALLED, engine.state.value.failure?.reason)
        assertNotSame("a second, genuine stall is a new failure", first, engine.state.value.failure)
    }

    // 27
    @Test
    fun `two signals for the same waiting period still give one failure`() {
        val engine = start(PlaybackRequests.movie(movie), buffering = true)
        val deadline = watchdogScheduler.pending ?: error("a deadline should be pending")

        deadline()
        val failure = engine.state.value.failure
        assertNotNull(failure)

        // Everything that could try to start a second watch inside the same failure period.
        engine.play()
        player.reportBuffering()
        engine.seekTo(1_000L)
        deadline()

        assertSame("the same failure, never a second one", failure, engine.state.value.failure)
        assertNull("and no deadline is alive behind the panel", watchdogScheduler.pending)
    }

    // 28
    @Test
    fun `a cancelled deadline cannot disturb the playback that recovered`() {
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)
        val oldDeadline = watchdogScheduler.pending ?: error("a deadline should be pending")

        player.reportReady()
        assertNull("the picture cancelled the deadline", watchdogScheduler.pending)

        player.reportBuffering()
        assertEquals(STALL_MS, watchdogScheduler.lastDelayMs)
        val stallDeadline = watchdogScheduler.pending

        // A real Handler can still deliver a task that was cancelled a moment ago.
        oldDeadline()

        assertNull("it must not fail a stream that already had a picture", engine.state.value.failure)
        assertSame("and it must not take the new wait with it", stallDeadline, watchdogScheduler.pending)

        stallDeadline!!()
        assertEquals(PlaybackFailureReason.STALLED, engine.state.value.failure?.reason)
    }

    // 29
    @Test
    fun `a pause freezes the start budget and the resume continues with the remainder`() {
        val began = now
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)
        assertEquals(LIVE_MS, watchdogScheduler.lastDelayMs)

        // 30 of the 100 ms are spent waiting when the viewer pauses.
        now += 30
        engine.pause()
        assertNull("nothing is watched while the viewer has paused", watchdogScheduler.pending)

        // Ten minutes of test pause cost the stream nothing.
        now += 600_000
        engine.play()

        assertEquals(
            "the resume continues with exactly what the pause froze",
            LIVE_MS - 30,
            watchdogScheduler.lastDelayMs,
        )
        assertNotNull(watchdogScheduler.pending)

        now += LIVE_MS - 30
        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertEquals(
            "30 + 70 ms of active start: one budget, not one per resume",
            LIVE_MS,
            (now - began) - 600_000,
        )
    }

    // 30
    @Test
    fun `repeated pause and play can never extend the active start time`() {
        val began = now
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)
        assertEquals(LIVE_MS, watchdogScheduler.lastDelayMs)

        var spent = 0L
        var pausedFor = 0L
        repeat(4) { cycle ->
            now += 20
            spent += 20
            engine.pause()
            now += 500
            pausedFor += 500
            engine.play()

            assertEquals(
                "cycle ${cycle + 1} resumes a smaller remainder, never a full budget",
                LIVE_MS - spent,
                watchdogScheduler.lastDelayMs,
            )
            assertNull(engine.state.value.failure)
        }

        // The fifth cycle spends the last 20 ms, so the resume that follows has nothing left.
        now += 20
        spent += 20
        engine.pause()
        engine.play()

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertNull("no deadline can be armed past the ceiling", watchdogScheduler.pending)
        assertEquals(
            "2 s of wall clock, 100 ms of active start, however often the viewer tapped",
            LIVE_MS,
            (now - began) - pausedFor,
        )
    }

    // 31
    @Test
    fun `a play press while the stream is already buffering buys no new budget`() {
        val began = now
        val engine = start(PlaybackRequests.live(source, channel(1)), buffering = true)

        // The way an impatient viewer reaches `play()` without pausing first: a press on a stream
        // that is still waiting for its first picture.
        now += 40
        engine.play()

        assertEquals(
            "the same budget, minus what has already been spent",
            LIVE_MS - 40,
            watchdogScheduler.lastDelayMs,
        )

        repeat(3) {
            now += 10
            engine.play()
        }

        assertEquals(LIVE_MS - 70, watchdogScheduler.lastDelayMs)

        now += LIVE_MS - 70
        watchdogScheduler.firePending()

        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertEquals("one press more or less does not move the ceiling", LIVE_MS, now - began)
    }

    // 32
    @Test
    fun `the one extension stays spent across a pause and a play`() {
        val began = now
        val engine = start(twoCandidateLive, buffering = true)

        // 90 of the 100 ms are spent when the first format fails: the untried second one gets the
        // request's single extension, not a new budget.
        now += LIVE_MS - 10
        engine.handleFatalError(parseError())
        assertEquals(CANDIDATE_MS, watchdogScheduler.lastDelayMs)

        // The last 10 ms run out while the viewer pauses and resumes.
        now += 10
        engine.pause()
        now += 500
        engine.play()

        assertNull("a spent budget arms nothing at all", watchdogScheduler.pending)
        assertEquals("and no second extension is handed out", CANDIDATE_MS, watchdogScheduler.lastDelayMs)
        assertEquals(PlaybackFailureReason.START_TIMEOUT, engine.state.value.failure?.reason)
        assertEquals(
            "90 + 10 ms of active start: the extension was already spent",
            LIVE_MS,
            (now - began) - 500,
        )
    }

    private companion object {
        const val LIVE_MS = 100L
        const val VOD_MS = 200L
        const val STALL_MS = 300L
        const val CANDIDATE_MS = 50L
    }
}
