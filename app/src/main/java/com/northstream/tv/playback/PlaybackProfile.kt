package com.northstream.tv.playback

import com.northstream.tv.data.playback.PlaybackRequest

/**
 * Buffering policy for a stream.
 *
 * ExoPlayer's own defaults are tuned for video on demand: it waits for 2.5 s of media before the
 * first frame, which is half a permanent delay when a viewer is flicking through live channels.
 * A live zap has the opposite requirement - show a picture immediately, because the stream cannot
 * be "behind" anyway - while a movie must not trade stability for a few hundred milliseconds.
 *
 * The values are reasoned from HLS segment sizes and from Media3's documented defaults, **not**
 * measured on a device; see the phase-3 report for what that means.
 */
enum class PlaybackProfile(
    /** Media kept buffered at all times. */
    val minBufferMs: Int,
    /** Upper limit for how far ahead the player keeps loading. */
    val maxBufferMs: Int,
    /** Buffered media required before playback starts after a user action such as a seek. */
    val bufferForPlaybackMs: Int,
    /** Buffered media required before playback resumes after a stall. */
    val bufferForPlaybackAfterRebufferMs: Int,
) {

    /**
     * Live channel switching.
     *
     * - `bufferForPlaybackMs = 800` is below the shortest realistic HLS segment (2 s), so the
     *   player starts on the first segment it can decode instead of waiting for a second one.
     * - `bufferForPlaybackAfterRebufferMs = 1_500` resumes after about half a segment; above 1 s so
     *   a momentary gap does not cause start/stop flapping, far below the 5 s default.
     * - `minBufferMs = 6_000` is two typical 3 s segments: enough to survive one lost segment.
     * - `maxBufferMs = 20_000` because buffering 50 s of a live channel only pushes playback
     *   further behind the live edge, which is the one thing live TV cannot afford.
     */
    ZAP(
        minBufferMs = 6_000,
        maxBufferMs = 20_000,
        bufferForPlaybackMs = 800,
        bufferForPlaybackAfterRebufferMs = 1_500,
    ),

    /**
     * Movies, episodes and anything that is not live.
     *
     * These are Media3's own defaults (50 s / 50 s / 2 500 ms / 5 000 ms), kept unchanged on
     * purpose: nothing in this environment can measure whether a different value would be better,
     * and guessing here would trade smooth playback for an unverified gain.
     */
    STABLE(
        minBufferMs = 50_000,
        maxBufferMs = 50_000,
        bufferForPlaybackMs = 2_500,
        bufferForPlaybackAfterRebufferMs = 5_000,
    ),
}

/**
 * The profile a stream is played with. Live television is zapped between channels, so it gets the
 * zap profile; everything else keeps the stable one.
 */
internal fun PlaybackRequest.playbackProfile(): PlaybackProfile =
    if (isLive) PlaybackProfile.ZAP else PlaybackProfile.STABLE
