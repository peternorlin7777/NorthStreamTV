package com.northstream.tv.playback

/**
 * The three waits a viewer is never left in, in one place.
 *
 * Every value is a *ceiling*, not a target: the watchdog only fires when playback has made no
 * progress at all, which is why they sit well above the buffering the stream normally needs.
 *
 * - **Live start 25 s.** The zap profile starts on 800 ms of buffer and the first HLS segment is
 *   2–6 s, so a healthy channel shows a picture long before this. It leaves room for Media3's own
 *   read timeout and for the reconnect the engine already attempts.
 * - **On-demand start 30 s.** The stable profile waits for 2 500 ms by design, and a film's first
 *   segment can be large; 30 s covers a slow mobile line without turning into an endless spinner.
 * - **Stalled 45 s.** Only reached after a picture has already been shown, so nothing legitimate
 *   is expected to last that long: Media3 resumes after 1,5–5 s of rebuffering, and the engine's
 *   whole reconnect chain is shorter than this.
 *
 * [minCandidateMs] is the single extension a request gets when a format candidate that has never
 * been tried starts with less than that left: a slow but working alternative must not be cut off
 * the instant it starts loading. It is handed out once, never to a reconnect, so the start can
 * never exceed the base budget plus one extension. See `ExoPlaybackEngine`'s start budget.
 *
 * Injectable so tests can use milliseconds instead of waiting half a minute.
 */
data class PlaybackTimeouts(
    /** A live channel that has never produced a picture. */
    val liveStartMs: Long = 25_000L,

    /** A film or an episode that has never produced a picture. */
    val vodStartMs: Long = 30_000L,

    /** A stream that had a picture and then stopped making progress. */
    val stallMs: Long = 45_000L,

    /** The one extension an untried format candidate may add, once per request. */
    val minCandidateMs: Long = 8_000L,
) {

    /** The start ceiling for a stream: a live channel and a film do not wait equally long. */
    fun startMs(isLive: Boolean): Long = if (isLive) liveStartMs else vodStartMs

    companion object {
        /** The values the app ships with. */
        val DEFAULT = PlaybackTimeouts()
    }
}
