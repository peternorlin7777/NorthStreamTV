package com.northstream.tv.playback.internal

/**
 * One pending deadline for "playback is making no progress", and the means to take it back.
 *
 * It is deliberately dumb: it holds a single timer, remembers which stream and which media item it
 * belongs to, and calls back once. It never touches the player, never releases anything and never
 * decides whether the timeout still applies - that is [ExoPlaybackEngine]'s job, because only the
 * engine knows the current request, the generation and the network. Keeping the decision there is
 * also what makes a late firing harmless: the engine re-checks everything before it acts.
 *
 * [scheduler] must be a *separate* instance from the reconnect scheduler. A stalled picture and a
 * scheduled reconnect are two different jobs, and sharing one slot would let either cancel the
 * other.
 *
 * @param scheduler one-shot timer, injected so tests drive it without a clock.
 */
internal class PlaybackWatchdog(
    private val scheduler: ReconnectScheduler,
) {

    /** Which wait is running. The two never run at the same time. */
    enum class Phase {
        /** A new stream has not produced a picture yet. */
        START,

        /** A stream that already showed a picture has stopped making progress. */
        STALL,
    }

    /** Called on the timer's thread, once per [arm]. Never called after [disarm]. */
    var onTimeout: ((requestToken: Int, mediaId: String, phase: Phase) -> Unit)? = null

    /** True while a deadline is outstanding. Tests read it; production does not need to. */
    val isArmed: Boolean get() = armedPhase != null

    private var armedToken: Int = -1
    private var armedMediaId: String? = null
    private var armedPhase: Phase? = null

    /**
     * Starts (or restarts) the deadline for one media item.
     *
     * Any previous deadline is dropped first, so arming for a new channel can never leave the old
     * timer running beside it. [timeoutMs] is decided by the engine, which owns the per-request
     * budget; the watchdog only measures the wait it is given.
     */
    fun arm(requestToken: Int, mediaId: String, phase: Phase, timeoutMs: Long) {
        scheduler.cancelPending()
        armedToken = requestToken
        armedMediaId = mediaId
        armedPhase = phase
        // The closure captures *its own* deadline, so a task that was already dispatched when the
        // stream changed can never act - or fire - on behalf of the stream that replaced it.
        scheduler.postDelayed(timeoutMs.coerceAtLeast(0L)) {
            if (armedToken != requestToken || armedMediaId != mediaId || armedPhase != phase) {
                return@postDelayed
            }
            // Clear first: a timeout is single-shot, and a listener that reacts by arming again
            // must not find this firing still registered.
            armedPhase = null
            armedToken = -1
            armedMediaId = null
            onTimeout?.invoke(requestToken, mediaId, phase)
        }
    }

    /** Drops the pending deadline, if any. Safe to call at any time, any number of times. */
    fun disarm() {
        armedPhase = null
        armedToken = -1
        armedMediaId = null
        scheduler.cancelPending()
    }
}
