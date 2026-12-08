package com.northstream.tv.ui.player

/**
 * Which half of the video a press landed in.
 *
 * The left side seeks back, the right side seeks forward. The wire between them is the middle of
 * the player surface, which is the whole screen in fullscreen playback.
 */
internal enum class SeekSide { LEFT, RIGHT }

/**
 * One completed double tap: where to seek, and how far that moves from the logical target the
 * current direction started at (which is what the feedback shows).
 */
internal data class DoubleTapSeek(val targetMs: Long, val deltaMs: Long)

/**
 * Turns the viewer's presses into a chain of double tap seeks.
 *
 * Two presses that follow each other within the framework's double tap window are one double tap;
 * further double taps within [windowMs] continue the same sequence instead of starting over. Every
 * step is measured from **the last logical target**, never from the player's reported position: a
 * seek the engine is still applying must not be counted twice or lost, which is exactly what would
 * happen if the position was read again between the taps of a sequence.
 *
 * The class owns no clock and no Compose state. Time arrives as a parameter (the pointer event's own
 * timestamp in the app), which is what makes the accumulation possible to test without any real
 * timer.
 *
 * At the start of a sequence the target is the player's position, clamped to the media. A direction
 * change keeps the target and starts counting the new direction from it, so a left double tap after
 * three right ones seeks one step back from `+45 s` and shows `−15 s`.
 *
 * A step that cannot move (already at the start, or clamped at the end) returns `null`: nothing is
 * sought and nothing is announced. The sequence stays alive, so the next double tap still grows the
 * jump instead of restarting it.
 */
internal class SeekTapAccumulator(
    private val stepMs: Long = SEEK_TAP_STEP_MS,
    private val windowMs: Long = SEEK_TAP_SEQUENCE_WINDOW_MS,
) {

    /** When the previous press happened, while a double tap may still complete. */
    private var previousPressAt: Long? = null

    /** When the last completed double tap happened; the sequence window is measured from it. */
    private var lastDoubleTapAt: Long? = null

    /** The logical seek target of the sequence: where the viewer is, as far as the sequence knows. */
    private var targetMs: Long? = null

    /** The target the current direction started from, which is what the feedback is relative to. */
    private var directionBaseMs: Long? = null

    private var side: SeekSide? = null

    /**
     * Records one physical press and, when it completes a double tap, returns the seek it means.
     *
     * A press that is the first of a pair returns `null` - the caller keeps its existing single tap
     * behaviour for it - and so does a press that arrives after the double tap window.
     *
     * @param nowMs the press's own timestamp, in the same clock as every other call.
     * @param positionMs the player's position, used only when a new sequence starts.
     * @param minMs lowest position the media allows, normally 0.
     * @param maxMs highest position the media allows, already short of the end.
     * @param doubleTapWindowMs how close two presses must be to be one double tap.
     */
    fun press(
        side: SeekSide,
        nowMs: Long,
        positionMs: Long,
        minMs: Long,
        maxMs: Long,
        doubleTapWindowMs: Long,
    ): DoubleTapSeek? {
        val previous = previousPressAt
        previousPressAt = nowMs
        if (previous == null || nowMs - previous > doubleTapWindowMs) return null
        // This press completed the pair: the next press starts a new one, whatever the sequence
        // window says.
        previousPressAt = null
        return seek(side, nowMs, positionMs, minMs, maxMs)
    }

    /** Forgets the whole sequence: a new request, a closed panel, a finished sequence. */
    fun reset() {
        previousPressAt = null
        lastDoubleTapAt = null
        targetMs = null
        directionBaseMs = null
        side = null
    }

    private fun seek(
        side: SeekSide,
        nowMs: Long,
        positionMs: Long,
        minMs: Long,
        maxMs: Long,
    ): DoubleTapSeek? {
        val last = lastDoubleTapAt
        val currentTarget = targetMs
        val continuing = last != null && currentTarget != null && nowMs - last <= windowMs

        val from: Long
        val base: Long
        if (continuing) {
            from = currentTarget
            // A direction change turns from the last logical target and starts counting the new
            // direction there; the same direction keeps its original base so the jump grows.
            base = if (this.side == side) directionBaseMs ?: currentTarget else currentTarget
        } else {
            from = positionMs.coerceIn(minMs, maxMs)
            base = from
            directionBaseMs = null
        }

        val step = if (side == SeekSide.RIGHT) stepMs else -stepMs
        val target = (from + step).coerceIn(minMs, maxMs)

        this.side = side
        this.directionBaseMs = base
        this.targetMs = target
        this.lastDoubleTapAt = nowMs

        if (target == from) return null
        return DoubleTapSeek(targetMs = target, deltaMs = target - base)
    }
}

/** How far one double tap moves playback. */
internal const val SEEK_TAP_STEP_MS = 15_000L

/** How long a sequence keeps accumulating after its last double tap. */
internal const val SEEK_TAP_SEQUENCE_WINDOW_MS = 1_000L
