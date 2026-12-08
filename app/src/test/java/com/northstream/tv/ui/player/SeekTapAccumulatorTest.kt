package com.northstream.tv.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Phase 12.6c: the accumulation behind the phone's tap based seek.
 *
 * The accumulator owns no clock, so these tests drive it with explicit press and release times: the
 * pair window, the series window and the logical target are all observable without a real timer or
 * a player. A press is modelled the way the gesture sees it - a down and an up - so a test can make
 * one press long and another short without changing anything else.
 */
class SeekTapAccumulatorTest {

    private companion object {
        const val DURATION_MS = 7_200_000L
        const val MAX_MS = DURATION_MS - 1_000L
        const val POSITION_MS = 600_000L

        /** Two presses this close are one double tap. */
        const val DOUBLE_TAP_MS = 300L

        /** How long a finger stays down in the steady tapping rhythm. */
        const val PRESS_MS = 60L

        /** Air between one release and the next press. */
        const val GAP_MS = 80L

        /** One tap to the next in that rhythm: 140 ms. */
        const val TAP_MS = PRESS_MS + GAP_MS
    }

    private val taps = SeekTapAccumulator()

    private fun press(
        side: SeekSide,
        downAt: Long,
        pressMs: Long = PRESS_MS,
        position: Long = POSITION_MS,
        max: Long = MAX_MS,
    ): TapSeek? = taps.press(
        side = side,
        downMs = downAt,
        upMs = downAt + pressMs,
        positionMs = position,
        minMs = 0L,
        maxMs = max,
        doubleTapWindowMs = DOUBLE_TAP_MS,
    )

    /**
     * [count] presses of [side] in the steady rhythm, starting with a down at [firstDownAt].
     *
     * The first press of the run is the one that waits for a second press; every press after it is
     * a step (or, for the pair's second press, the start of the series).
     */
    private fun run(
        side: SeekSide,
        count: Int,
        firstDownAt: Long = 0L,
        position: Long = POSITION_MS,
        max: Long = MAX_MS,
    ): List<TapSeek?> {
        var at = firstDownAt
        return (0 until count).map {
            val seek = press(side, at, position = position, max = max)
            at += TAP_MS
            seek
        }
    }

    private fun List<TapSeek?>.seeks(): List<TapSeek> = filterNotNull()

    // --- the press table -------------------------------------------------------

    @Test
    fun `the first press never seeks`() {
        assertNull(press(SeekSide.RIGHT, downAt = 0L))

        val left = SeekTapAccumulator()
        assertNull(
            left.press(SeekSide.LEFT, 0L, PRESS_MS, POSITION_MS, 0L, MAX_MS, DOUBLE_TAP_MS),
        )
    }

    @Test
    fun `the second press starts the series one step forward`() {
        val presses = run(SeekSide.RIGHT, count = 2)

        assertNull("the waiting first press does not seek", presses[0])
        assertEquals(POSITION_MS + 15_000L, presses[1]?.targetMs)
        assertEquals(15_000L, presses[1]?.deltaMs)
    }

    @Test
    fun `the third press adds a step without a new double tap`() {
        val presses = run(SeekSide.RIGHT, count = 3)

        assertEquals(listOf(15_000L, 30_000L), presses.seeks().map { it.deltaMs })
        assertEquals(listOf(POSITION_MS + 15_000L, POSITION_MS + 30_000L), presses.seeks().map { it.targetMs })
    }

    @Test
    fun `every press up to seven adds another fifteen seconds`() {
        val presses = run(SeekSide.RIGHT, count = 7)

        assertEquals("every press after the first seeks exactly once", 6, presses.seeks().size)
        assertEquals(
            listOf(15_000L, 30_000L, 45_000L, 60_000L, 75_000L, 90_000L),
            presses.seeks().map { it.deltaMs },
        )
        assertEquals(
            listOf(615_000L, 630_000L, 645_000L, 660_000L, 675_000L, 690_000L),
            presses.seeks().map { it.targetMs },
        )
    }

    @Test
    fun `the same press table works to the left`() {
        val presses = run(SeekSide.LEFT, count = 7)

        assertEquals(
            listOf(-15_000L, -30_000L, -45_000L, -60_000L, -75_000L, -90_000L),
            presses.seeks().map { it.deltaMs },
        )
        assertEquals(
            listOf(585_000L, 570_000L, 555_000L, 540_000L, 525_000L, 510_000L),
            presses.seeks().map { it.targetMs },
        )
    }

    @Test
    fun `a direction change turns from the last logical target`() {
        val right = run(SeekSide.RIGHT, count = 4)
        assertEquals("four right presses are +45 s", 45_000L, right.last()?.deltaMs)

        val left = run(SeekSide.LEFT, count = 4, firstDownAt = 4 * TAP_MS)

        // One press back from +45 s is +30 s net: the feedback is the series' whole move, not the
        // step.
        assertEquals(
            listOf(30_000L, 15_000L, 0L, -15_000L),
            left.seeks().map { it.deltaMs },
        )
        assertEquals(
            listOf(630_000L, 615_000L, 600_000L, 585_000L),
            left.seeks().map { it.targetMs },
        )
    }

    @Test
    fun `a series tapped back to its start still seeks, with nothing to announce`() {
        // +45 s, then three presses back: the third one puts the series exactly where it began.
        run(SeekSide.RIGHT, count = 4)
        val back = run(SeekSide.LEFT, count = 3, firstDownAt = 4 * TAP_MS)

        val landed = back.last()
        assertEquals("the series is back at its start", POSITION_MS, landed?.targetMs)
        assertEquals("so there is no net move to show", 0L, landed?.deltaMs)
    }

    // --- press lengths and the two windows -------------------------------------

    @Test
    fun `a long second press still completes the double tap`() {
        // Down 60 ms after the first release: inside the window, whatever the finger does next.
        press(SeekSide.RIGHT, downAt = 0L)
        val seek = press(SeekSide.RIGHT, downAt = 120L, pressMs = 250L)

        assertEquals(15_000L, seek?.deltaMs)
        assertEquals(POSITION_MS + 15_000L, seek?.targetMs)
    }

    @Test
    fun `the pair window is measured from the release to the next press`() {
        press(SeekSide.RIGHT, downAt = 0L)
        // 290 ms of air, then a long press: the platform would call this a double tap too.
        assertEquals(
            15_000L,
            press(SeekSide.RIGHT, downAt = 350L, pressMs = 400L)?.deltaMs,
        )

        val other = SeekTapAccumulator()
        other.press(SeekSide.RIGHT, 0L, 60L, POSITION_MS, 0L, MAX_MS, DOUBLE_TAP_MS)
        assertNull(
            "301 ms of air is past the window, however short the press is",
            other.press(SeekSide.RIGHT, 361L, 421L, POSITION_MS, 0L, MAX_MS, DOUBLE_TAP_MS),
        )
    }

    @Test
    fun `a long press inside the series is one step`() {
        run(SeekSide.RIGHT, count = 2)
        // 100 ms after the release, held for 700 ms: still one step, registered on the release.
        val held = press(SeekSide.RIGHT, downAt = 300L, pressMs = 700L)
        assertEquals(30_000L, held?.deltaMs)

        val next = press(SeekSide.RIGHT, downAt = 1_100L)
        assertEquals("the series kept running after the long press", 45_000L, next?.deltaMs)
    }

    @Test
    fun `a press outside the pair window starts a new pair`() {
        assertNull(press(SeekSide.RIGHT, downAt = 0L))
        assertNull("too late to be the second press of a pair", press(SeekSide.RIGHT, downAt = 361L))
        assertEquals("but it opened a new pair", 15_000L, press(SeekSide.RIGHT, downAt = 441L)?.deltaMs)
    }

    @Test
    fun `the series continues at exactly one second`() {
        val presses = run(SeekSide.RIGHT, count = 2)
        assertEquals(15_000L, presses.last()?.deltaMs)

        // The second press was released at 200 ms; 1 000 ms later is the last moment that counts.
        val continuing = press(SeekSide.RIGHT, downAt = 1_200L)

        assertEquals(30_000L, continuing?.deltaMs)
        assertEquals(POSITION_MS + 30_000L, continuing?.targetMs)
    }

    @Test
    fun `one millisecond more ends the series`() {
        run(SeekSide.RIGHT, count = 2)

        assertNull("1 001 ms of quiet is a new first press", press(SeekSide.RIGHT, downAt = 1_201L))
        assertEquals(
            "the press after it starts a new series",
            15_000L,
            press(SeekSide.RIGHT, downAt = 1_281L)?.deltaMs,
        )
    }

    @Test
    fun `a new series starts from where the video is now`() {
        run(SeekSide.RIGHT, count = 3)
        // The quiet second ends the series; the video has moved on since it started.
        assertNull(press(SeekSide.RIGHT, downAt = 1_400L, position = 900_000L))

        val seek = press(SeekSide.RIGHT, downAt = 1_480L, position = 900_000L)

        assertEquals(915_000L, seek?.targetMs)
        assertEquals(15_000L, seek?.deltaMs)
    }

    @Test
    fun `a pause after a direction change still ends the series`() {
        run(SeekSide.RIGHT, count = 3)
        run(SeekSide.LEFT, count = 2, firstDownAt = 3 * TAP_MS)
        // The last release was at 620 ms; more than a second later the series is over. The next
        // pair is a left one, so the new series starts one step back from the position.
        assertNull(press(SeekSide.LEFT, downAt = 1_700L, position = POSITION_MS))
        val newSeries = press(SeekSide.LEFT, downAt = 1_780L, position = POSITION_MS)
        assertEquals(585_000L, newSeries?.targetMs)
        assertEquals(-15_000L, newSeries?.deltaMs)
    }

    // --- the bounds ------------------------------------------------------------

    @Test
    fun `a seek at the beginning stops at zero`() {
        val presses = run(SeekSide.LEFT, count = 2, position = 10_000L)

        assertEquals(0L, presses.last()?.targetMs)
        assertEquals("the acknowledgement shows what was actually applied", -10_000L, presses.last()?.deltaMs)
    }

    @Test
    fun `nothing happens at the very beginning`() {
        val presses = run(SeekSide.LEFT, count = 2, position = 0L)
        assertNull("there is nowhere to go back to", presses.last())

        // The series is still alive, so the next press is a step forward from zero.
        val forward = press(SeekSide.RIGHT, downAt = 2 * TAP_MS, position = 0L)
        assertEquals(15_000L, forward?.targetMs)
        assertEquals(15_000L, forward?.deltaMs)
    }

    @Test
    fun `a seek at the end stops one second before it`() {
        val position = DURATION_MS - 5_000L
        val presses = run(SeekSide.RIGHT, count = 2, position = position)

        assertEquals(MAX_MS, presses.last()?.targetMs)
        assertEquals(4_000L, presses.last()?.deltaMs)

        // Already at the guard: a step forward cannot move and is not announced.
        assertNull(press(SeekSide.RIGHT, downAt = 2 * TAP_MS, position = position))

        // But the series stays alive, and turning around works from the guard.
        val back = press(SeekSide.LEFT, downAt = 3 * TAP_MS, position = position)
        assertEquals(MAX_MS - 15_000L, back?.targetMs)
        assertEquals("the series started 5 s before the end", -11_000L, back?.deltaMs)
    }

    // --- lifecycle -------------------------------------------------------------

    @Test
    fun `a new playback resets the accumulation`() {
        run(SeekSide.RIGHT, count = 3)

        taps.reset()

        val afterReset = run(SeekSide.RIGHT, count = 2, firstDownAt = 3 * TAP_MS)
        assertEquals(15_000L, afterReset.last()?.deltaMs)
        assertEquals(POSITION_MS + 15_000L, afterReset.last()?.targetMs)
    }

    @Test
    fun `a reset in the middle of a pair forgets the waiting press`() {
        assertNull(press(SeekSide.RIGHT, downAt = 0L))

        taps.reset()

        assertNull("the press before the reset cannot complete a pair", press(SeekSide.RIGHT, downAt = 140L))
    }

    @Test
    fun `repeated calls with the same times are deterministic`() {
        fun sequence(accumulator: SeekTapAccumulator): List<TapSeek?> {
            var at = 0L
            return (0 until 5).map {
                val seek = accumulator.press(
                    side = SeekSide.RIGHT,
                    downMs = at,
                    upMs = at + PRESS_MS,
                    positionMs = POSITION_MS,
                    minMs = 0L,
                    maxMs = MAX_MS,
                    doubleTapWindowMs = DOUBLE_TAP_MS,
                )
                at += TAP_MS
                seek
            }
        }

        val first = sequence(SeekTapAccumulator())
        val second = sequence(SeekTapAccumulator())

        assertEquals("the same inputs give the same sequence", first, second)
        assertEquals(listOf(15_000L, 30_000L, 45_000L, 60_000L), first.seeks().map { it.deltaMs })
    }
}
