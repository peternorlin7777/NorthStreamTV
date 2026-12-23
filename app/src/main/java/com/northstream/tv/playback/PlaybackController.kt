package com.northstream.tv.playback

import com.northstream.tv.data.playback.PlaybackRequest
import kotlin.math.min
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the player overlay talks to.
 *
 * Today it holds the rules that used to live inside the overlay composable: clamping a seek to
 * the media, deciding when a position is worth saving, and the single closing path. What it does
 * *not* do is create or configure an engine — that is the host's job — so the same controller
 * works with any [PlaybackEngine].
 *
 * The reconnect policy, channel-switch coalescing and track preferences land here in later
 * phases; this version only carries what the UI already did.
 */
class PlaybackController(
    private val engine: PlaybackEngine,
    /**
     * Pauses the viewer made from Android's media system (lock screen, headset, notification). The
     * host that builds the media session hands in the same instance, so a pause made out there is
     * known here and is never undone by returning to the app.
     */
    private val viewerPauses: ViewerPauseRequests = ViewerPauseRequests(),
) {

    val state: StateFlow<PlaybackState> = engine.state

    val positionMs: Long get() = engine.positionMs

    val durationMs: Long get() = engine.durationMs

    /** Whether the loaded item can actually be seeked; see [PlaybackEngine.isSeekable]. */
    val isSeekable: Boolean get() = engine.isSeekable

    /**
     * How the picture is fitted into the screen.
     *
     * It lives on the controller, not on the engine, because it changes nothing about the media: the
     * host reads it and tells its surface how to scale. That keeps the engine's contract about
     * streams, and lets a second engine receive the same value without the overlay changing.
     */
    private val mutableVideoScale = MutableStateFlow(VideoScale.FIT)
    val videoScale: StateFlow<VideoScale> = mutableVideoScale.asStateFlow()

    private val mutableMuted = MutableStateFlow(false)

    /** True while the viewer has muted this player. The engine owns the actual audio level. */
    val muted: StateFlow<Boolean> = mutableMuted.asStateFlow()

    private var closed = false

    /** What the current request is: a live stream can never be searched, even when it reports a duration. */
    private var liveStream = false

    /**
     * True only when *the system* paused playback (the app went to the background). A viewer's own
     * pause must never be undone by returning to the app.
     */
    private var pausedBySystem = false

    /** [ViewerPauseRequests.count] as it was when the background pause was applied. */
    private var viewerPausesAtBackground = 0

    fun start(request: PlaybackRequest, resumePositionMs: Long) {
        liveStream = request.isLive
        engine.prepare(request, resumePositionMs)
    }

    fun retry() = engine.retry()

    /**
     * Forwards the device's network state to the engine, which owns the reconnect policy.
     *
     * A closed controller does nothing: the engine is released, and a late callback from the
     * monitor must not resurrect a player the viewer has already left.
     */
    fun onNetworkStatusChanged(availability: NetworkAvailability) {
        if (closed) return
        engine.onNetworkStatusChanged(availability)
    }

    /** Switches audio track on the running stream; see [PlaybackEngine.selectAudioTrack]. */
    fun selectAudioTrack(trackId: String) {
        if (closed) return
        engine.selectAudioTrack(trackId)
    }

    /** Selects a subtitle track, or turns subtitles off with `null`. Never restarts the stream. */
    fun selectTextTrack(trackId: String?) {
        if (closed) return
        engine.selectTextTrack(trackId)
    }

    /**
     * Changes how the video fills the screen. Kept across a channel change, because it is a property
     * of the viewer's screen rather than of the stream.
     */
    fun setVideoScale(scale: VideoScale) {
        if (closed) return
        mutableVideoScale.value = scale
    }

    /**
     * Mutes or unmutes this player only. The device's music volume is never touched, so leaving
     * the player cannot change the phone's sound.
     */
    fun setMuted(muted: Boolean) {
        if (closed) return
        mutableMuted.value = muted
        engine.setMuted(muted)
    }

    fun clearNotice() = engine.clearNotice()

    fun togglePlay() {
        // A deliberate play/pause always wins over the background pause bookkeeping.
        pausedBySystem = false
        if (state.value.isPlaying) engine.pause() else engine.play()
    }

    /**
     * The activity stopped: stop the audio.
     *
     * Two things count as "wants to play": `playWhenReady` (covers a stream that is still buffering,
     * where `isPlaying` is false) and [PlaybackState.suppressedByAudioFocus] (a call has already
     * paused playback, and the engine would resume by itself when the call ends). The second case is
     * why this cannot look at `playWhenReady` alone: pausing here is what turns that intent off, and
     * an explicit pause is also what makes the engine give up the focus request.
     */
    fun onBackground() {
        if (closed || pausedBySystem) return
        val state = state.value
        if (state.playWhenReady || state.suppressedByAudioFocus) {
            pausedBySystem = true
            // What the viewer had already asked for at this point is not "this went to the
            // background"; only a pause that arrives after this line may change the answer.
            viewerPausesAtBackground = viewerPauses.count
            engine.pause()
        }
    }

    /**
     * The activity is visible again: resume only what the system paused, and never while another app
     * still owns the audio focus. A play request made during a call is denied by the platform, so the
     * viewer hears nothing until the call ends - and only then does the engine play.
     *
     * "What the system paused" is narrower than "what was paused when the app left": a pause the
     * viewer made from the media controls during that time outranks the automatic resume.
     */
    fun onForeground() {
        if (closed || !pausedBySystem) return
        // A pause from the lock screen, a headset or the notification is the viewer's own pause,
        // exactly like tapping pause in the overlay: returning to the app must not undo it.
        if (viewerPauses.count != viewerPausesAtBackground) {
            pausedBySystem = false
            return
        }
        if (state.value.suppressedByAudioFocus) return
        pausedBySystem = false
        engine.play()
    }

    /** Seeks by [deltaMs], never before 0 and never past the media's duration. */
    fun seekBy(deltaMs: Long) {
        val duration = engine.durationMs
        val target = (engine.positionMs + deltaMs).coerceAtLeast(0L)
        engine.seekTo(if (duration > 0) min(target, duration) else target)
    }

    /**
     * Seeks straight to [positionMs] in the film - the seek rail's path.
     *
     * Only VOD with a known length can be searched: a live stream has no position to pick, and a
     * stream whose duration the engine does not know yet has nothing to clamp against. In both
     * cases nothing is sent to the engine and `false` is returned, so a caller can never turn a
     * stray value into a seek.
     *
     * The target is clamped to the media and stops [SEEK_END_GUARD_MS] before the end, so dragging
     * the rail to the edge cannot end the film (and write a finished position) by accident.
     */
    fun seekTo(positionMs: Long): Boolean {
        if (closed || liveStream) return false
        val duration = engine.durationMs
        if (duration <= 0) return false
        // A duration alone is not enough: the engine has the last word on whether this item can be
        // seeked at all (a live window the platform reports as unseekable, an item still loading).
        if (!engine.isSeekable) return false
        val lastAllowed = (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L)
        engine.seekTo(positionMs.coerceIn(0L, lastAllowed))
        return true
    }

    /**
     * Saves the position when it is worth saving. Live streams have no position, and a stream
     * that never reached READY has nothing meaningful to store.
     */
    fun saveProgress(isLive: Boolean, sink: (positionMs: Long, durationMs: Long) -> Unit) {
        if (closed || isLive) return
        val duration = engine.durationMs
        val position = engine.positionMs
        if (duration > 0 && position > 0) sink(position, duration)
    }

    /**
     * The single closing path: the X button, the back gesture and the error panel all use it.
     * Saves the position, releases the engine once, then the caller navigates back.
     */
    fun close(isLive: Boolean, sink: (positionMs: Long, durationMs: Long) -> Unit) {
        if (closed) return
        saveProgress(isLive, sink)
        closed = true
        pausedBySystem = false
        engine.release()
    }

    /** The composition left without the viewer pressing anything: keep the position, release. */
    fun dispose(isLive: Boolean, sink: (positionMs: Long, durationMs: Long) -> Unit) {
        if (closed) return
        saveProgress(isLive, sink)
        closed = true
        pausedBySystem = false
        engine.release()
    }
}

/**
 * Stop this far before the end so a seek to the edge cannot finish the film by accident.
 *
 * Internal because the player's double tap seek clamps its logical target with the same margin: two
 * copies of this number would let the acknowledgement and the seek disagree.
 */
internal const val SEEK_END_GUARD_MS = 1_000L
