package com.northstream.tv.playback

import com.northstream.tv.data.playback.PlaybackRequest
import kotlinx.coroutines.flow.StateFlow

/**
 * The playback engine contract.
 *
 * This is the only thing the player UI knows about playback, and the only thing an engine
 * implementation has to satisfy. It contains no Compose, no Android view types and no Media3
 * types, so a second engine (for example a libVLC fallback) can be dropped in behind it without
 * touching [com.northstream.tv.ui.player.PlayerScreen].
 *
 * Swapping engines is a one-line change where the engine is created
 * ([com.northstream.tv.ui.player.Media3PlayerScreen] today); the video *surface* is supplied by
 * the same host, because only the engine knows how to render into a view.
 *
 * Implementations must be idempotent on [release] and safe to call from the main thread.
 */
interface PlaybackEngine {

    /** Asynchronous state: buffering, playing, failures and transient notices. */
    val state: StateFlow<PlaybackState>

    /** Current position in milliseconds; 0 before the first media item is prepared. */
    val positionMs: Long

    /** Duration in milliseconds, or a non-positive value when unknown (a live stream). */
    val durationMs: Long

    /**
     * Whether the item that is loaded right now can actually be seeked.
     *
     * The controller asks before it applies an absolute seek, so a stream the engine reports as
     * unseekable (a live window without catch-up, an item Media3 still cannot search) is refused
     * instead of guessed from the duration. Engines that cannot say keep this default, which is the
     * rule the player already used: a known length is searchable.
     */
    val isSeekable: Boolean get() = durationMs > 0

    /**
     * Loads [request] and starts playback.
     *
     * The engine owns the candidate chain in [PlaybackRequest.sources]: when a format fails it
     * moves to the next one and only reports a [PlaybackFailure] once every candidate failed.
     * [startPositionMs] is applied once, after the first successful READY, and never for live
     * streams.
     */
    fun prepare(request: PlaybackRequest, startPositionMs: Long = 0L)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    /**
     * Switches to the audio track [trackId] of the stream that is loaded right now.
     *
     * Ids come from [PlaybackState.audioTracks]. An id that no longer exists (the viewer zapped
     * while the panel was open) is ignored instead of being remembered, so a choice can never leak
     * into the next channel. Selecting a track must not restart the stream.
     */
    fun selectAudioTrack(trackId: String)

    /**
     * Selects the subtitle track [trackId], or turns subtitles **off** when [trackId] is null.
     *
     * Same id rules as [selectAudioTrack]: unknown ids are ignored. Turning subtitles off disables
     * the text track type in the engine's track selection, which also keeps a forced/default
     * subtitle from reappearing on the next segment.
     */
    fun selectTextTrack(trackId: String?)

    /**
     * Reports a change in the device's network state.
     *
     * The engine stops reconnecting while there is nothing to reach, keeps the stream and the
     * position, and starts a single reconnect when a validated network returns - unless the viewer
     * paused in the meantime. Implementations must treat repeated values as no-ops.
     */
    fun onNetworkStatusChanged(availability: NetworkAvailability)

    /**
     * Mutes or unmutes this engine's own audio output. The device's music volume is never touched.
     * Engines without audio output keep the default no-op.
     */
    fun setMuted(muted: Boolean) {}

    /** Tries the current request again from the first candidate. */
    fun retry()

    /** Dismisses the current transient notice. */
    fun clearNotice()

    /** Stops and releases the engine. Safe to call more than once. */
    fun release()
}
