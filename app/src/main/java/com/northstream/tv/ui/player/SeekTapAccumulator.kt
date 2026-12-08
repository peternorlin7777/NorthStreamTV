package com.northstream.tv.ui.player

/**
 * Which half of the video a press landed in.
 *
 * The left side seeks back, the right side seeks forward. The wire between them is the middle of
 * the player surface, which is the whole screen in fullscreen playback.
 */
internal enum class SeekSide { LEFT, RIGHT }

/**
 * One seek produced by a press: where to seek, and the series' net move once it has been applied.
 *
 * [deltaMs] is measured from where the series started, which is what the viewer is shown: after
 * `+45 s` a press on the left announces `+30 s`, not `-15 s`. It is 0 when the press moved the
 * player but the series is back where it began, and it is always the move that was actually
 * possible inside the media.
 */
internal data class TapSeek(val targetMs: Long, val deltaMs: Long)

/**
 * Turns the viewer's presses into one accumulating seek series.
 *
 * The accumulator has three phases:
 *
 * 1. **Waiting for a second press.** The first press of a pair changes nothing: its caller keeps
 *    its ordinary single tap behaviour (the overlay toggles immediately) and the press's release
 *    time is remembered, so the pair window can be measured from it.
 * 2. **Running series.** A second press within the framework's double tap window starts the series
 *    with one [stepMs] step. From then on **every** press is another step - no new double tap is
 *    needed - for as long as the viewer keeps tapping. Nothing is paired any more while the series
 *    runs.
 * 3. **Ended series.** A pause of more than [windowMs] without a press ends the series. The next
 *    press is an ordinary first press again, and the pair after it starts a new series from the
 *    position the video is at then.
 *
 * Every physical press advances the state exactly once and produces at most one [TapSeek].
 *
 * A step is measured from **the last logical target**, never from the player's reported position: a
 * seek the engine is still applying must not be counted twice or lost, which is exactly what would
 * happen if the position was read again between the presses of a series.
 *
 * A direction change keeps the target and steps from it, so a left press after four right ones
 * seeks one step back from `+45 s` and announces the `+30 s` the series is now at.
 *
 * A step that cannot move (already at the start, or clamped at the end) returns `null`: nothing is
 * sought and nothing is announced. The series stays alive, so the next press still counts instead
 * of starting a new series.
 *
 * The class owns no clock and no Compose state. Both times of a press arrive as parameters (the
 * pointer event's own timestamps in the app), which is what makes the whole machine possible to
 * test without a real timer.
 */
internal class SeekTapAccumulator(
    private val stepMs: Long = SEEK_TAP_STEP_MS,
    private val windowMs: Long = SEEK_TAP_SEQUENCE_WINDOW_MS,
) {

    /** When the last release happened, while the press may still be the first of a pair. */
    private var pendingUpAt: Long? = null

    /** Whether a seek series is running; while it is, every press is another step. */
    private var seriesActive = false

    /** When the last press of the running series was released. */
    private var lastPressUpAt: Long? = null

    /** The position the series started from; the acknowledgement is relative to it. */
    private var seriesStartMs: Long? = null

    /** The logical seek target of the series: where the viewer is, as far as the series knows. */
    private var targetMs: Long? = null

    /**
     * Records one physical press and returns the seek it means, or `null` when it is an ordinary
     * single tap (or a step that could not move).
     *
     * @param downMs when the finger went down; the pair window is measured to this moment, exactly
     *   as the platform measures its own double tap from the previous release.
     * @param upMs when the finger lifted, i.e. when the tap happened; the series window is measured
     *   from the previous release to the next press.
     * @param positionMs the player's position, used only when a new series starts.
     * @param minMs lowest position the media allows, normally 0.
     * @param maxMs highest position the media allows, already short of the end.
     * @param doubleTapWindowMs how close two presses must be to be one double tap.
     */
    fun press(
        side: SeekSide,
        downMs: Long,
        upMs: Long,
        positionMs: Long,
        minMs: Long,
        maxMs: Long,
        doubleTapWindowMs: Long,
    ): TapSeek? {
        // A running series takes every press as another step, however quickly it follows the last
        // one. Only a quiet window ends it.
        val lastUp = lastPressUpAt
        if (seriesActive && lastUp != null && downMs - lastUp <= windowMs) {
            pendingUpAt = null
            lastPressUpAt = upMs
            return step(side, minMs, maxMs)
        }

        // Too quiet to continue: the series is over and this press starts over as a new first press.
        seriesActive = false
        val previousUp = pendingUpAt
        pendingUpAt = upMs
        // The pair is measured from the previous release to this press's down, so a long second
        // press still completes it as long as it began inside the window.
        if (previousUp == null || downMs - previousUp > doubleTapWindowMs) return null
        pendingUpAt = null
        return start(side, upMs, positionMs, minMs, maxMs)
    }

    /** Forgets the whole series: a new request, a closed panel, a finished sequence. */
    fun reset() {
        pendingUpAt = null
        seriesActive = false
        lastPressUpAt = null
        seriesStartMs = null
        targetMs = null
    }

    /** The second press of a pair: the series starts, measured from where the video is right now. */
    private fun start(
        side: SeekSide,
        upMs: Long,
        positionMs: Long,
        minMs: Long,
        maxMs: Long,
    ): TapSeek? {
        val from = positionMs.coerceIn(minMs, maxMs)
        val target = (from + stepOf(side)).coerceIn(minMs, maxMs)

        seriesActive = true
        lastPressUpAt = upMs
        seriesStartMs = from
        targetMs = target

        if (target == from) return null
        return TapSeek(targetMs = target, deltaMs = target - from)
    }

    /** A press inside a running series: one more step from the last logical target. */
    private fun step(side: SeekSide, minMs: Long, maxMs: Long): TapSeek? {
        val from = targetMs ?: return null
        val target = (from + stepOf(side)).coerceIn(minMs, maxMs)
        targetMs = target

        if (target == from) return null
        return TapSeek(targetMs = target, deltaMs = target - (seriesStartMs ?: from))
    }

    private fun stepOf(side: SeekSide): Long = if (side == SeekSide.RIGHT) stepMs else -stepMs
}

/** How far one press moves playback. */
internal const val SEEK_TAP_STEP_MS = 15_000L

/** How long a press series keeps accumulating after its last press. */
internal const val SEEK_TAP_SEQUENCE_WINDOW_MS = 1_000L
