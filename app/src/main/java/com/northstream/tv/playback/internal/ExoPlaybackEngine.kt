package com.northstream.tv.playback.internal

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.SubtitleSource
import com.northstream.tv.playback.NetworkAvailability
import com.northstream.tv.playback.PlaybackEngine
import com.northstream.tv.playback.PlaybackFailure
import com.northstream.tv.playback.PlaybackFailureReason
import com.northstream.tv.playback.PlaybackNotice
import com.northstream.tv.playback.PlaybackProfile
import com.northstream.tv.playback.PlaybackState
import com.northstream.tv.playback.PlaybackTimeouts
import com.northstream.tv.playback.PlaybackStatus
import com.northstream.tv.playback.PlaybackTrack
import com.northstream.tv.playback.TrackKind
import com.northstream.tv.playback.playbackProfile
import kotlin.math.min
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Media3/ExoPlayer implementation of [PlaybackEngine].
 *
 * This class is the **only** place in the player that touches `ExoPlayer`. Everything the previous
 * inline implementation did is preserved here, moved one layer down:
 *
 * - one player instance per playback screen; a channel change replaces the media item,
 * - the provider's ordered candidate list, with the next format tried on failure,
 * - the resume position applied once, after the first READY, never for live streams,
 * - stop + release exactly once.
 *
 * @param playerFactory injection point for tests. Production uses a plain `ExoPlayer`.
 */
// The session factory takes an internal type, so the constructor is internal to the app module;
// nothing outside it creates an engine anyway.
class ExoPlaybackEngine internal constructor(
    context: Context,
    /**
     * Buffer policy holder. It is swapped per stream instead of rebuilding the player, because a new
     * player would lose the surface, the audio focus and the position.
     */
    internal val loadControl: ProfileLoadControl = ProfileLoadControl(),
    private val scheduler: ReconnectScheduler = HandlerReconnectScheduler(),
    private val reconnectPolicy: ReconnectPolicy = ReconnectPolicy(),
    private val playerFactory: (Context) -> Player = { c ->
        ExoPlayer.Builder(c).setLoadControl(loadControl).build()
    },
    /**
     * Advertises [player] to the system through a [MediaSessionBridge].
     *
     * Production passes the bridge factory from [com.northstream.tv.ui.player.Media3PlayerScreen];
     * engine-only tests leave it null and get no session at all.
     */
    private val sessionFactory: ((Player) -> MediaSessionBridge)? = null,
    /**
     * The start/stall watchdog. It owns its own timer so a scheduled reconnect (a different job,
     * on the reconnect scheduler above) can never cancel it or be cancelled by it.
     */
    private val watchdog: PlaybackWatchdog = PlaybackWatchdog(HandlerReconnectScheduler()),
    /** The three ceilings; injected so tests never wait 25 seconds of real time. */
    private val timeouts: PlaybackTimeouts = PlaybackTimeouts.DEFAULT,
    /** Clock for the per-request start budget. Tests move it instead of sleeping. */
    private val nowMillis: () -> Long = SystemClock::uptimeMillis,
) : PlaybackEngine {

    /**
     * The player behind the engine, handed **only** to the Media3 video surface
     * (`Media3VideoSurface`). No other UI code receives it, which is what keeps the overlay
     * engine-agnostic.
     */
    val player: Player = playerFactory(context)

    /** The system-facing session around [player]. Null when the host did not ask for one. */
    private val session: MediaSessionBridge? = sessionFactory?.invoke(player)

    private val mutableState = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = mutableState.asStateFlow()

    private var request: PlaybackRequest? = null
    private var candidateIndex = 0
    private var startPositionMs = 0L
    private var resumeApplied = false
    private var released = false
    private var noticeId = 0

    /**
     * Identifies the current playback request. Every timer carries the token it was armed with, so
     * a deadline that outlived its request can never touch the one that replaced it.
     */
    private var requestToken = 0

    /**
     * True once *this* request has produced a picture. It is what separates "never started" (the
     * start ceiling) from "stopped making progress" (the stall ceiling), and it is cleared by every
     * new prepare, so a previous channel's picture can never excuse a new channel's silence.
     */
    private var hasBeenReady = false

    /** A timeout is reported once per waiting period; a new stream, a retry or a recovery allows one more. */
    private var timeoutReported = false

    /**
     * What is left of the current request's start budget, measured in **active** time.
     *
     * It is not a wall-clock deadline: the clock can be frozen (see [startCountedAt]), so an outage
     * does not spend the time the viewer still needs. Candidates and reconnects share the same
     * budget, which is what keeps three formats from turning a 25-second wait into 75.
     */
    private var startRemainingMs = 0L

    /**
     * When the active start clock last began running, or 0 while it is frozen: before the first
     * budget is set, during an outage, or once the budget is spent.
     */
    private var startCountedAt = 0L

    /**
     * The one extension a request gets.
     *
     * [PlaybackTimeouts.minCandidateMs] is handed out at most once, and only to a format candidate
     * that has never been tried. A reconnect can neither use it nor buy a new one, so the number of
     * candidates and retries can never lengthen the start beyond base + extension.
     */
    private var startExtensionUsed = false

    /**
     * Identifies the stream the engine currently expects callbacks for. A media item carries this
     * id, so a callback from a channel the viewer has already left can never move, pause or fail the
     * channel that replaced it.
     */
    private var activeMediaId: String? = null
    private var loadGeneration = 0

    /** Reconnects already spent on the current candidate. Reset by a new stream or a new format. */
    private var reconnectAttempt = 0

    /**
     * Where a film stood when it failed, so a retry or the next format can start there instead of
     * at 0:00. Captured in [handleFatalError], while Media3 still reports the place, because every
     * reload below replaces the media item and would take the viewer back to the start.
     *
     * Live streams never use it, and a new stream clears it in [prepare].
     */
    private var failedPositionMs = 0L

    /** The device's network as last reported by the host; online until told otherwise. */
    private var network = NetworkAvailability.ONLINE

    /**
     * True when playback stopped because there was no usable network. Only this state may resume
     * playback by itself when the connection returns; a stream that failed for other reasons, or a
     * viewer who paused, must not be started behind their back.
     */
    private var awaitingNetwork = false

    /** True while a reconnect timer is outstanding, so a second one cannot run beside it. */
    private var reconnectScheduled = false

    /**
     * The newest track list Media3 reported, keyed by the id the overlay sees.
     *
     * Rebuilt on every `onTracksChanged`, so it always describes the stream that is loaded *now*: an
     * id from the previous channel simply is not in here, which is what makes a late choice from
     * the panel a no-op instead of a silent track switch.
     */
    private val trackEntries = LinkedHashMap<String, TrackEntry>()

    /** One selectable track: which group it belongs to and its index inside that group. */
    private class TrackEntry(
        val kind: TrackKind,
        val group: Tracks.Group,
        val trackIndex: Int,
    )

    private val listener = object : Player.Listener {

        override fun onPlayerError(error: PlaybackException) = handleFatalError(error)

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_IDLE -> {
                    mutableState.update { it.copy(status = PlaybackStatus.IDLE) }
                    watchdog.disarm()
                }

                Player.STATE_BUFFERING -> {
                    mutableState.update { it.copy(status = PlaybackStatus.BUFFERING) }
                    // Only a stream that has already shown a picture can *stall*; before that the
                    // start budget is the one that applies, and it is already running.
                    val current = mutableState.value
                    if (hasBeenReady && isActiveLoad() && player.playWhenReady &&
                        !current.suppressedByAudioFocus && network.canReachProvider()
                    ) {
                        armWatchdog(PlaybackWatchdog.Phase.STALL)
                    }
                }

                Player.STATE_READY -> {
                    if (!isActiveLoad()) return
                    // A picture is back: the reconnect budget and the waiting state are restored
                    // here, and only here, so network flapping cannot refill it on its own.
                    reconnectAttempt = 0
                    awaitingNetwork = false
                    reconnectScheduled = false
                    // A picture after a reported timeout is a real recovery, not the same failure
                    // seen twice: the rest of this request must be watched again, or a later stall
                    // would spin with no timer at all. The flag is cleared with the failure it
                    // belongs to, so the pair can never disagree.
                    val recoveredFromTimeout = mutableState.value.failure?.reason.isTimeout()
                    mutableState.update {
                        it.copy(status = PlaybackStatus.READY, failure = null, notice = null)
                    }
                    if (recoveredFromTimeout) timeoutReported = false
                    // A picture is the one thing a timeout waits for.
                    hasBeenReady = true
                    watchdog.disarm()
                    applyResumeOnce()
                }

                // The film ended: that is a normal finish, not a stall.
                Player.STATE_ENDED -> {
                    mutableState.update { it.copy(status = PlaybackStatus.ENDED) }
                    watchdog.disarm()
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            mutableState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onTracksChanged(tracks: Tracks) = publishTracks(tracks)

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            mutableState.update { it.copy(playWhenReady = playWhenReady) }
        }

        override fun onPlaybackSuppressionReasonChanged(suppressionReason: Int) {
            val suppressed = suppressionReason ==
                Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
            mutableState.update { it.copy(suppressedByAudioFocus = suppressed) }
            // A call paused playback; the platform owns the wait now, so no stall may be counted.
            if (suppressed) {
                watchdog.disarm()
            } else if (mutableState.value.status == PlaybackStatus.BUFFERING &&
                player.playWhenReady && !timeoutReported
            ) {
                armWatchdog(if (hasBeenReady) PlaybackWatchdog.Phase.STALL else PlaybackWatchdog.Phase.START)
            }
        }
    }

    /**
     * A stream failed after Media3's own load retries. Network-shaped failures get a bounded number
     * of reconnects before the provider's next format is tried; everything else is permanent.
     *
     * `internal` so tests can drive the exact code path Media3 triggers, without depending on a
     * framework detail of how a fake player surfaces errors.
     */
    internal fun handleFatalError(error: PlaybackException) {
        if (released || !isActiveLoad()) return
        val active = request ?: return
        val reason = error.toReason()
        // Kept before anything is reloaded: the retry the viewer may press later, and the next
        // format, must both start where this one stopped.
        if (!active.isLive) failedPositionMs = player.currentPosition.coerceAtLeast(0L)
        if (reason.isRetryable() && !network.canReachProvider()) {
            // There is nothing to reconnect to: wait for the network instead of spending the
            // budget on attempts that cannot succeed and telling the viewer the stream failed.
            awaitingNetwork = true
            // The wait belongs to the network, so it must not be charged to the stream's budget.
            pauseStartClock(nowMillis())
            publishWaitingForNetwork()
            return
        }
        if (reason.isRetryable() && reconnectAttempt < reconnectPolicy.maxAttempts(active.isLive)) {
            scheduleReconnect(active)
            return
        }
        fallBackOrFail(error, active, reason)
    }

    private fun scheduleReconnect(active: PlaybackRequest) {
        // A request that has already reported a timeout is over: a reconnect would clear the panel
        // and leave a loading stream with no deadline behind it.
        if (timeoutReported) return
        // One process at a time: rapid network events must not stack timers or attempts.
        if (reconnectScheduled) return
        // The reconnect is the active attempt now: it gets its own time instead of racing the
        // watchdog, which would otherwise fail the stream while the retry was still loading.
        watchdog.disarm()
        val attempt = ++reconnectAttempt
        val maxAttempts = reconnectPolicy.maxAttempts(active.isLive)
        // Live has nothing to lose by starting again at the live edge; a film keeps the second it
        // had reached, so a reconnect never costs the viewer their place.
        var resumeAtMs = if (active.isLive) 0L else player.currentPosition.coerceAtLeast(0L)
        val scheduledFor = activeMediaId
        mutableState.update {
            it.copy(
                status = PlaybackStatus.BUFFERING,
                failure = null,
                notice = PlaybackNotice(
                    id = ++noticeId,
                    kind = PlaybackNotice.Kind.RECONNECTING,
                    attempt = attempt,
                    maxAttempts = maxAttempts,
                ),
            )
        }
        reconnectScheduled = true
        scheduler.postDelayed(reconnectPolicy.delayFor(attempt)) {
            reconnectScheduled = false
            // The viewer may have zapped, closed the player or moved on while the timer ran.
            if (released || activeMediaId != scheduledFor || !isActiveLoad()) return@postDelayed
            // The network may have gone away after this attempt was scheduled: loading now would
            // fail immediately and show the viewer an error for a known outage.
            if (!network.canReachProvider()) {
                waitForNetwork()
                reconnectAttempt = (reconnectAttempt - 1).coerceAtLeast(0)
                return@postDelayed
            }
            // A pause made during the backoff outranks the retry; the viewer's play press
            // resumes it through [play].
            if (!player.playWhenReady) {
                waitForNetwork()
                reconnectAttempt = (reconnectAttempt - 1).coerceAtLeast(0)
                return@postDelayed
            }
            // The position is handed to the load itself, so no second seek is needed after READY.
            // A seek the viewer made during the backoff is the newest intent and wins: the item is
            // still the one this attempt belongs to, so the player reports that position.
            if (!active.isLive) {
                val atFireMs = player.currentPosition
                if (atFireMs > 0) resumeAtMs = atFireMs
            }
            resumeApplied = true
            loadCandidate(resumeAtMs)
        }
    }

    private fun fallBackOrFail(
        error: PlaybackException,
        active: PlaybackRequest,
        reason: PlaybackFailureReason,
    ) {
        val next = candidateIndex + 1
        if (next < active.sources.size) {
            candidateIndex = next
            // The next format gets its own (small) reconnect budget.
            reconnectAttempt = 0
            mutableState.update {
                it.copy(
                    candidateIndex = next,
                    notice = PlaybackNotice(
                        id = ++noticeId,
                        kind = PlaybackNotice.Kind.TRYING_NEXT_FORMAT,
                    ),
                )
            }
            // The next format has never been tried, so it is the only load that may spend the
            // request's one extension.
            loadCandidate(resumeFor(active), untriedCandidate = true)
        } else {
            mutableState.update {
                it.copy(
                    failure = PlaybackFailure(
                        reason = reason,
                        codeName = error.errorCodeName,
                        candidateCount = active.sources.size,
                    ),
                )
            }
        }
    }

    /** Drops any scheduled reconnect: the stream it belonged to is no longer wanted. */
    private fun cancelPendingReconnect() {
        reconnectAttempt = 0
        reconnectScheduled = false
        awaitingNetwork = false
        scheduler.cancelPending()
        // Every caller (new stream, retry, release) also ends the wait the watchdog was measuring.
        watchdog.disarm()
    }

    /**
     * Reacts to the device's network state without replacing the reconnect policy.
     *
     * Losing the network cancels the pending timer but keeps the attempts already spent, so an
     * outage is not charged to the viewer's reconnect budget. A validated connection coming back
     * starts one reconnect, and only for playback that was actually interrupted.
     */
    override fun onNetworkStatusChanged(availability: NetworkAvailability) {
        if (released) return
        val changed = network != availability
        network = availability
        if (!availability.canReachProvider()) {
            onNetworkUnusable()
        } else if (changed) {
            onNetworkUsable()
        }
    }

    private fun onNetworkUnusable() {
        // A timer that fires without a network only spends the budget and shows the viewer an
        // error for a problem the engine already knows about.
        val cancelledAttempt = reconnectScheduled
        scheduler.cancelPending()
        reconnectScheduled = false
        // Waiting for the network is a deliberate pause, not a stalled stream.
        watchdog.disarm()
        // The outage is not the stream's fault: freeze the start budget here, so what is left of it
        // is still there when the connection comes back.
        pauseStartClock(nowMillis())
        // An attempt that never reached the provider does not count against the viewer, so the
        // reconnect that runs when the network is back gets the same budget as before the outage.
        if (cancelledAttempt) reconnectAttempt = (reconnectAttempt - 1).coerceAtLeast(0)
        if (request == null) return
        val interrupted = awaitingNetwork ||
            cancelledAttempt ||
            reconnectAttempt > 0 ||
            mutableState.value.failure?.reason?.isRetryable() == true
        awaitingNetwork = interrupted
        // Even a stream that is still playing from its buffer is worth telling about, but only
        // once per state: the notice is replaced, never stacked.
        publishWaitingForNetwork()
    }

    private fun onNetworkUsable() {
        // The budget continues from where the outage froze it; it never starts over.
        resumeStartClock(nowMillis())
        if (!awaitingNetwork) {
            // Playback never stopped, so there is nothing to resume - but the waiting message has
            // done its job and must not stay on screen once the connection works again.
            if (mutableState.value.notice?.kind.isWaitingForNetwork()) {
                mutableState.update { it.copy(notice = null) }
            }
            // Playback never stopped but may still be buffering: the wait starts again now that
            // there is something to wait for, with the phase the stream is actually in.
            if (mutableState.value.status == PlaybackStatus.BUFFERING && !timeoutReported) {
                armWatchdog(
                    if (hasBeenReady) PlaybackWatchdog.Phase.STALL else PlaybackWatchdog.Phase.START,
                )
            }
            return
        }
        val active = request ?: return
        // The viewer's own pause outranks a network recovery; when playback was interrupted, Media3
        // still intends to play, so this also keeps a failed stream resumable.
        if (!player.playWhenReady) return
        awaitingNetwork = false
        scheduleReconnect(active)
    }

    /** Marks the stream as waiting and publishes the one waiting message for the whole outage. */
    private fun waitForNetwork() {
        awaitingNetwork = true
        publishWaitingForNetwork()
    }

    /** One waiting message for the whole outage, not one per failed attempt. */
    private fun publishWaitingForNetwork() {
        val kind = if (network == NetworkAvailability.OFFLINE) {
            PlaybackNotice.Kind.NETWORK_OFFLINE
        } else {
            PlaybackNotice.Kind.NETWORK_WAITING
        }
        val current = mutableState.value
        // A failure that has nothing to do with the network stays on screen; a network-shaped one
        // is replaced by the waiting message, because the app will resume it by itself.
        val keepFailure = current.failure?.takeIf { !it.reason.isRetryable() }
        if (current.notice?.kind == kind && current.failure == keepFailure) return
        mutableState.update {
            it.copy(
                // Buffering only while playback is actually waiting to resume; a stream that is
                // still playing from its buffer keeps its status and only gets the message.
                status = if (keepFailure == null && awaitingNetwork) {
                    PlaybackStatus.BUFFERING
                } else {
                    it.status
                },
                failure = keepFailure,
                notice = PlaybackNotice(id = ++noticeId, kind = kind),
            )
        }
    }

    /** Only a validated connection can reach a provider. */
    private fun NetworkAvailability.canReachProvider(): Boolean = this == NetworkAvailability.ONLINE

    private fun PlaybackNotice.Kind?.isWaitingForNetwork(): Boolean =
        this == PlaybackNotice.Kind.NETWORK_OFFLINE || this == PlaybackNotice.Kind.NETWORK_WAITING

    private fun PlaybackFailureReason.isRetryable(): Boolean =
        this == PlaybackFailureReason.NETWORK || this == PlaybackFailureReason.TIMEOUT

    /** The two reasons the watchdog itself produces, as opposed to a Media3 error. */
    private fun PlaybackFailureReason?.isTimeout(): Boolean =
        this == PlaybackFailureReason.START_TIMEOUT || this == PlaybackFailureReason.STALLED

    init {
        watchdog.onTimeout = ::onWatchdogTimeout
        player.addListener(listener)
        // Declare the stream as media so the platform can duck/pause it for calls and other apps,
        // and stop when headphones are unplugged. ExoPlayer pauses on AUDIOFOCUS_LOSS (and for a
        // transient loss), resumes when the focus comes back, and never resumes after a permanent
        // loss - which is exactly the behaviour a television receiver should have.
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .setUsage(C.USAGE_MEDIA)
                .build(),
            /* handleAudioFocus = */ true,
        )
        // Pausing when the headphones are unplugged lives on `ExoPlayer`, not on `Player`, so it is
        // applied through a safe cast: an injected test player simply does not get this call.
        (player as? ExoPlayer)?.setHandleAudioBecomingNoisy(true)
    }

    override val positionMs: Long
        get() = if (released) 0L else player.currentPosition

    override val durationMs: Long
        get() = if (released) 0L else player.duration

    /**
     * Media3's own answer for the item that is loaded right now.
     *
     * This is the platform's verdict, not a guess from the duration: a live window without DVR, and
     * an item that is not ready yet, both report `false`, and the controller then refuses an
     * absolute seek instead of sending one that would be dropped or clamped by the engine.
     */
    override val isSeekable: Boolean
        get() = !released && request != null && player.currentMediaItem != null &&
            player.isCurrentMediaItemSeekable

    override fun prepare(request: PlaybackRequest, startPositionMs: Long) {
        if (released) return
        cancelPendingReconnect()
        this.request = request
        this.startPositionMs = startPositionMs
        // A new stream is a new generation: older deadlines are dead from here on, and the start
        // budget begins now rather than at whatever the previous channel had left.
        requestToken++
        hasBeenReady = false
        timeoutReported = false
        startExtensionUsed = false
        beginStartBudget(timeouts.startMs(request.isLive))
        candidateIndex = 0
        resumeApplied = false
        // A new stream has no failed position of its own; the previous stream's may never follow it.
        failedPositionMs = 0L
        // A new stream starts from Media3's own selection: neither the audio override nor a
        // "subtitles off" choice from the channel the viewer just left may follow it.
        resetTrackSelection()
        // The policy belongs to the stream, not to the player: a zap gets the fast one, a movie the
        // stable one, and the running player is never rebuilt for it.
        loadControl.profile = request.playbackProfile()
        mutableState.value = PlaybackState(
            status = PlaybackStatus.BUFFERING,
            candidateIndex = 0,
        )
        loadCandidate()
    }

    override fun play() {
        if (released) return
        player.play()
        // Resuming never buys more waiting: the start budget belongs to the request, so a play press
        // continues it from where the pause froze it. [armWatchdog] resumes the frozen clock and arms
        // what is left, which is also why a redundant press - the viewer tapping play on a stream that
        // is already buffering, or the app coming back to the foreground - cannot postpone the timeout.
        if (mutableState.value.status == PlaybackStatus.BUFFERING && !timeoutReported) {
            armWatchdog(
                if (hasBeenReady) PlaybackWatchdog.Phase.STALL else PlaybackWatchdog.Phase.START,
            )
        }
        // A retry that was held back because the viewer paused (or because the network was gone)
        // runs when the viewer asks for the picture again - never on its own.
        if (awaitingNetwork) {
            awaitingNetwork = false
            request?.let(::scheduleReconnect)
        }
    }

    override fun pause() {
        if (released) return
        player.pause()
        // The pause freezes the start budget instead of dropping it: the time the viewer spends
        // paused is not time the stream spent failing to start, so the resume continues with exactly
        // what was left. A stream that already showed a picture has no start phase left to freeze
        // (START is never armed again for the request), and STALL is timed on its own, so this is a
        // no-op after READY.
        pauseStartClock(nowMillis())
        // The viewer decides how long a paused stream may stay paused.
        watchdog.disarm()
    }

    override fun setMuted(muted: Boolean) {
        if (released) return
        runCatching { player.volume = if (muted) 0f else 1f }
    }

    override fun seekTo(positionMs: Long) {
        if (released) return
        player.seekTo(positionMs)
        // Seeking into an unbuffered part legitimately buffers; the seek gets its own full wait
        // instead of the remainder of the wait it interrupted.
        if (hasBeenReady && !timeoutReported) {
            armWatchdog(PlaybackWatchdog.Phase.STALL)
        }
    }

    /**
     * Retry deliberately keeps [resumeApplied] as it is, so a stream that already resumed is not
     * seeked back to the stored position and shows no "resumed from" notice. The place it failed
     * on is handed to the load itself instead, which is why a retried film continues rather than
     * starting over.
     */
    override fun retry() {
        if (released) return
        val active = request ?: return
        cancelPendingReconnect()
        // A deliberate retry is a new attempt, so it may report one timeout again.
        requestToken++
        hasBeenReady = false
        timeoutReported = false
        startExtensionUsed = false
        beginStartBudget(timeouts.startMs(active.isLive))
        candidateIndex = 0
        mutableState.update {
            it.copy(
                status = PlaybackStatus.BUFFERING,
                candidateIndex = 0,
                failure = null,
                notice = null,
            )
        }
        loadCandidate(resumeFor(active))
    }

    override fun clearNotice() {
        mutableState.update { it.copy(notice = null) }
    }

    override fun release() {
        if (released) return
        cancelPendingReconnect()
        released = true
        // The system-facing session goes first: Media3 requires it to be released before the player
        // it wraps, so no controller is left talking to a player that no longer exists.
        session?.release()
        player.stop()
        player.release()
    }

    /**
     * Rebuilds the selectable track list from Media3's own snapshot.
     *
     * Only audio and text tracks are published: video track selection belongs to the engine's
     * adaptive logic, and exposing it would let a viewer pin a quality the network cannot carry.
     * Unsupported tracks (a codec this device has no decoder for) are left out, because offering a
     * choice that cannot be played is worse than not offering it.
     *
     * `internal` so tests can drive the exact snapshot Media3 delivers, the same way
     * [handleFatalError] is driven, instead of having to fake a decoder setup.
     */
    internal fun publishTracks(tracks: Tracks) {
        if (released) return
        val externalIds = request?.externalSubtitles?.indices
            ?.map { "$EXTERNAL_SUBTITLE_ID_PREFIX$it" }
            ?.toSet()
            .orEmpty()

        val audio = mutableListOf<PlaybackTrack>()
        val text = mutableListOf<PlaybackTrack>()
        val entries = LinkedHashMap<String, TrackEntry>()

        tracks.groups.forEachIndexed { groupIndex, group ->
            val kind = when (group.type) {
                C.TRACK_TYPE_AUDIO -> TrackKind.AUDIO
                C.TRACK_TYPE_TEXT -> TrackKind.TEXT
                else -> null
            } ?: return@forEachIndexed

            for (trackIndex in 0 until group.length) {
                if (!group.isTrackSupported(trackIndex)) continue
                val format = group.getTrackFormat(trackIndex)
                val id = uniqueTrackId(format, kind, groupIndex, trackIndex, entries)
                val track = format.toPlaybackTrack(
                    id = id,
                    kind = kind,
                    selected = group.isTrackSelected(trackIndex),
                    external = externalIds.isNotEmpty() &&
                        (format.id in externalIds || group.mediaTrackGroup.id in externalIds),
                )
                entries[id] = TrackEntry(kind, group, trackIndex)
                if (kind == TrackKind.AUDIO) audio += track else text += track
            }
        }

        trackEntries.clear()
        trackEntries.putAll(entries)
        mutableState.update { it.copy(audioTracks = audio, textTracks = text) }
    }

    override fun selectAudioTrack(trackId: String) {
        if (released) return
        val entry = trackEntries[trackId] ?: return
        if (entry.kind != TrackKind.AUDIO) return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setOverrideForType(TrackSelectionOverride(entry.group.mediaTrackGroup, entry.trackIndex))
            .build()
    }

    override fun selectTextTrack(trackId: String?) {
        if (released) return
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (trackId == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val entry = trackEntries[trackId] ?: return
            if (entry.kind != TrackKind.TEXT) return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(entry.group.mediaTrackGroup, entry.trackIndex))
        }
        player.trackSelectionParameters = builder.build()
    }

    /**
     * Puts track selection back to the engine's defaults before a new stream is loaded.
     *
     * Media3 already ignores an override whose track group is not in the new stream, but the
     * "text disabled" flag would survive a channel change - and a viewer who turned subtitles off on
     * a film does not expect silence about them forever. Clearing both here keeps every stream
     * starting from exactly the same state the app had before this phase.
     */
    private fun resetTrackSelection() {
        trackEntries.clear()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
    }

    /** Media3 needs a unique id per track; containers may repeat or omit `Format.id`. */
    private fun uniqueTrackId(
        format: Format,
        kind: TrackKind,
        groupIndex: Int,
        trackIndex: Int,
        taken: Map<String, TrackEntry>,
    ): String {
        val base = format.id?.takeIf { it.isNotBlank() }
            ?: "${kind.name.lowercase()}-$groupIndex-$trackIndex"
        return if (base in taken) "$base#$groupIndex-$trackIndex" else base
    }

    private fun Format.toPlaybackTrack(
        id: String,
        kind: TrackKind,
        selected: Boolean,
        external: Boolean,
    ): PlaybackTrack = PlaybackTrack(
        id = id,
        kind = kind,
        language = language?.takeIf { it.isNotBlank() },
        label = label?.takeIf { it.isNotBlank() },
        codec = sampleMimeType,
        channelCount = if (kind == TrackKind.AUDIO) channelCount else 0,
        isSelected = selected,
        isForced = (selectionFlags and C.SELECTION_FLAG_FORCED) != 0,
        isExternal = external,
    )

    /**
     * Side-loaded subtitle files, as Media3's `SubtitleConfiguration` list.
     *
     * The explicit id is what later lets the overlay mark these tracks as external, instead of
     * guessing from a Media3-generated name.
     */
    /**
     * What the platform shows for this stream: lock-screen/assistant title, subtitle and artwork.
     *
     * Deliberately resource-free. The engine never composes localised text: a season/episode label
     * ("S1 · E2" in English, "S1 · A2" in Swedish) is built by whoever renders it, from
     * [PlaybackRequest.seasonNumber] and [PlaybackRequest.episodeNumber], so nothing here can go
     * stale when the UI language changes. An episode additionally carries its series as the album
     * and its numbers as disc/track, which is what lets a controller show the episode information
     * without parsing a title.
     */
    private fun PlaybackRequest.toMediaMetadata(): MediaMetadata =
        MediaMetadata.Builder()
            .setTitle(title)
            // Also the display title, so a controller that only reads that field shows the name.
            .setDisplayTitle(title)
            // "—" is the provider's "no category" placeholder; it must not become an artist line.
            .setArtist(subtitle.takeIf { it.isNotBlank() && it != PlaylistDefaults.UNCATEGORIZED_GROUP })
            .setArtworkUri(posterUrl?.takeIf { it.isNotBlank() }?.let(Uri::parse))
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .apply {
                seriesName?.takeIf { it.isNotBlank() }?.let { setAlbumTitle(it) }
                episodeNumber?.let { setTrackNumber(it) }
                seasonNumber?.let { setDiscNumber(it) }
            }
            .build()

    private fun PlaybackRequest.subtitleConfigurations(): List<MediaItem.SubtitleConfiguration> =
        externalSubtitles.mapIndexed { index, subtitle -> subtitle.toConfiguration(index) }

    private fun SubtitleSource.toConfiguration(index: Int): MediaItem.SubtitleConfiguration =
        MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
            .setId("$EXTERNAL_SUBTITLE_ID_PREFIX$index")
            .setMimeType(mimeType ?: subtitleMimeType(url))
            .setSelectionFlags(if (isDefault) C.SELECTION_FLAG_DEFAULT else 0)
            .apply { language?.let { setLanguage(it) } }
            .apply { label?.let { setLabel(it) } }
            .build()

    /**
     * Where a failed stream starts again.
     *
     * A film that had already resumed continues where it failed. A film that failed before its
     * first READY is loaded at 0 and still gets its stored resume position from [applyResumeOnce]
     * when READY arrives, so the two positions never compete and the viewer is never seeked twice.
     * Live always returns to the live edge.
     */
    private fun resumeFor(active: PlaybackRequest): Long =
        if (!active.isLive && resumeApplied) failedPositionMs else 0L

    private fun loadCandidate(startPositionMs: Long = 0L, untriedCandidate: Boolean = false) {
        val active = request ?: return
        val candidate = active.sources.getOrNull(candidateIndex) ?: return
        val mediaId = "stream-${++loadGeneration}"
        activeMediaId = mediaId
        val mediaItem = MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri(candidate.url)
            .apply { candidate.mimeType?.let { setMimeType(it) } }
            .apply {
                val subtitles = active.subtitleConfigurations()
                if (subtitles.isNotEmpty()) setSubtitleConfigurations(subtitles)
            }
            .setMediaMetadata(active.toMediaMetadata())
            .build()
        // One command chain only: replace the item on the running player, then prepare and play. No
        // stop() in between - stopping would also tear down the surface and delay the next picture.
        player.setMediaItem(mediaItem, startPositionMs)
        player.prepare()
        player.play()
        // Every load - first candidate, reconnect or next format - gets a deadline of its own, and
        // it carries this item's id so a firing from an earlier one is recognised as stale.
        if (!hasBeenReady && !timeoutReported) {
            armWatchdog(PlaybackWatchdog.Phase.START, untriedCandidate)
        }
    }

    /**
     * Arms the watchdog for the phase the stream is in, with the budget that phase has left.
     *
     * START is measured in **active** time: [startRemaining] only runs while the engine is really
     * waiting for a picture, so an outage does not spend it. Every request also gets exactly one
     * extension of [PlaybackTimeouts.minCandidateMs], and only when an [untriedCandidate] starts
     * with less than that left - a reconnect can neither use it nor reset it. Once both are spent
     * the timeout is reported at once, because arming a deadline that cannot be met would only
     * lengthen the wait past the ceiling.
     */
    private fun armWatchdog(phase: PlaybackWatchdog.Phase, untriedCandidate: Boolean = false) {
        val mediaId = activeMediaId ?: return
        if (mutableState.value.failure != null || timeoutReported) return
        val budget = when (phase) {
            PlaybackWatchdog.Phase.STALL -> timeouts.stallMs

            PlaybackWatchdog.Phase.START -> {
                val now = nowMillis()
                resumeStartClock(now)
                val remaining = startRemaining(now)
                if (untriedCandidate && !startExtensionUsed && remaining < timeouts.minCandidateMs) {
                    startExtensionUsed = true
                    maxOf(remaining, timeouts.minCandidateMs)
                } else {
                    remaining
                }
            }
        }
        if (budget <= 0L) {
            publishTimeout(PlaybackWatchdog.Phase.START)
            return
        }
        watchdog.arm(requestToken, mediaId, phase, budget)
    }

    /**
     * Starts the active start clock with [budgetMs] of playback-relevant waiting.
     *
     * The clock only runs while the engine is waiting for a picture and the device can reach the
     * provider; [pauseStartClock] freezes it, so the total *wall clock* time can be longer than the
     * ceiling while the *active* start time still never is.
     */
    private fun beginStartBudget(budgetMs: Long) {
        startRemainingMs = budgetMs
        startCountedAt = 0L
        resumeStartClock(nowMillis())
    }

    /** What is left of the budget, counting only the time the engine was really waiting. */
    private fun startRemaining(now: Long): Long =
        if (startCountedAt <= 0L) {
            startRemainingMs
        } else {
            (startRemainingMs - (now - startCountedAt)).coerceAtLeast(0L)
        }

    /** Freezes the start budget: time spent waiting for the network is not the stream's fault. */
    private fun pauseStartClock(now: Long) {
        if (startCountedAt <= 0L) return
        startRemainingMs = startRemaining(now)
        startCountedAt = 0L
    }

    /**
     * Unfreezes the start clock: the remaining budget continues from here instead of starting over.
     *
     * A clock is never started while the device cannot reach the provider, because that wait belongs
     * to the network and must not be charged to the stream.
     */
    private fun resumeStartClock(now: Long) {
        if (startCountedAt > 0L || !network.canReachProvider()) return
        startCountedAt = now
    }

    /**
     * Publishes the one timeout this waiting period may report.
     *
     * Any deadline still outstanding belongs to the wait that has just ended, so it is dropped
     * first: a failure on screen must never coexist with a timer that could fire behind it.
     */
    private fun publishTimeout(phase: PlaybackWatchdog.Phase) {
        if (released || timeoutReported) return
        val active = request ?: return
        timeoutReported = true
        watchdog.disarm()
        mutableState.update {
            it.copy(
                status = PlaybackStatus.BUFFERING,
                failure = PlaybackFailure(
                    reason = if (phase == PlaybackWatchdog.Phase.START) {
                        PlaybackFailureReason.START_TIMEOUT
                    } else {
                        PlaybackFailureReason.STALLED
                    },
                    codeName = if (phase == PlaybackWatchdog.Phase.START) {
                        "start-timeout"
                    } else {
                        "stall-timeout"
                    },
                    candidateCount = active.sources.size,
                ),
                notice = null,
            )
        }
    }

    /**
     * The watchdog fired. Everything is re-checked here, on the main thread, because the deadline
     * may have belonged to a stream the viewer has already left: a released engine, another
     * generation, another media item, a picture that came back, a pause, a known network outage or
     * an error that is already on screen all mean "this timeout no longer applies".
     */
    private fun onWatchdogTimeout(
        requestToken: Int,
        mediaId: String,
        phase: PlaybackWatchdog.Phase,
    ) {
        if (released || timeoutReported) return
        if (requestToken != this.requestToken) return
        if (activeMediaId != mediaId || !isActiveLoad()) return
        if (player.playbackState != Player.STATE_BUFFERING) return
        if (!player.playWhenReady) return
        if (!network.canReachProvider()) return
        if (mutableState.value.failure != null) return
        publishTimeout(phase)
    }

    /** False once the player has moved on to a newer stream than the callback belongs to. */
    private fun isActiveLoad(): Boolean =
        activeMediaId != null && player.currentMediaItem?.mediaId == activeMediaId

    /** Applies the stored position once, after the first READY. Live streams never resume. */
    private fun applyResumeOnce() {
        if (resumeApplied) return
        resumeApplied = true
        val active = request ?: return
        val duration = player.duration
        val target = if (duration > 0) {
            min(startPositionMs, duration - RESUME_GUARD_MS)
        } else {
            startPositionMs
        }
        if (!active.isLive && target > RESUME_MIN_MS) {
            player.seekTo(target)
            mutableState.update {
                it.copy(
                    notice = PlaybackNotice(
                        id = ++noticeId,
                        kind = PlaybackNotice.Kind.RESUMED_FROM,
                        positionMs = target,
                    ),
                )
            }
        }
    }

    private fun PlaybackException.toReason(): PlaybackFailureReason = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        -> PlaybackFailureReason.HTTP

        PlaybackException.ERROR_CODE_TIMEOUT -> PlaybackFailureReason.TIMEOUT

        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        -> PlaybackFailureReason.NETWORK

        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> PlaybackFailureReason.NOT_FOUND

        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        -> PlaybackFailureReason.PARSE

        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        -> PlaybackFailureReason.DECODER

        else -> PlaybackFailureReason.OTHER
    }

    private companion object {
        const val RESUME_MIN_MS = 5_000L
        const val RESUME_GUARD_MS = 10_000L

        /** Prefix of the ids given to side-loaded subtitle tracks. */
        const val EXTERNAL_SUBTITLE_ID_PREFIX = "external-sub-"
    }
}

/** MIME type for a subtitle file whose extension is all the provider gave us. */
internal fun subtitleMimeType(url: String): String {
    val extension = url.substringBefore('?')
        .substringAfterLast('/')
        .substringAfterLast('.', "")
        .lowercase()
    return when (extension) {
        "vtt", "webvtt" -> MimeTypes.TEXT_VTT
        "ssa", "ass" -> MimeTypes.TEXT_SSA
        "ttml", "dfxp", "xml" -> MimeTypes.APPLICATION_TTML
        else -> MimeTypes.APPLICATION_SUBRIP
    }
}
