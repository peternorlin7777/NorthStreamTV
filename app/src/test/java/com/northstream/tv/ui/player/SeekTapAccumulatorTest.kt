package com.northstream.tv.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Phase 12.6: the accumulation behind the phone's double tap seek.
 *
 * The accumulator owns no clock, so these tests drive it with explicit timestamps: the pair window,
 * the sequence window and the logical target are all observable without a real timer or a player.
 */
class SeekTapAccumulatorTest {

    private companion object {
        const val DURATION_MS = 7_200_000L
        const val MAX_MS = DURATION_MS - 1_000L
        const val POSITION_MS = 600_000L

        /** Two presses this close are one double tap. */
        const val DOUBLE_TAP_MS = 300L

        /** The gap between the two presses of a pair. */
        const val PAIR_GAP_MS = 80L

        /** How far apart consecutive pairs are; still well inside the one-second sequence window. */
        const val PAIR_SPACING_MS = 400L
    }

    private val taps = SeekTapAccumulator()

    private fun press(
        side: SeekSide,
        at: Long,
        position: Long = POSITION_MS,
    ): DoubleTapSeek? = taps.press(
        side = side,
        nowMs = at,
        positionMs = position,
        minMs = 0L,
        maxMs = MAX_MS,
        doubleTapWindowMs = DOUBLE_TAP_MS,
    )

    /**
     * One double tap: two presses [PAIR_GAP_MS] apart.
     *
     * The first press must never seek - that is the whole promise of "two presses are one double
     * tap" - so it is asserted here instead of in every test.
     */
    private fun doubleTap(
        side: SeekSide,
        at: Long,
        position: Long = POSITION_MS,
    ): DoubleTapSeek? {
        assertNull("the first press of a pair never seeks", press(side, at, position))
        return press(side, at + PAIR_GAP_MS, position)
    }

    @Test
    fun `a left double tap seeks fifteen seconds back`() {
        val seek = doubleTap(SeekSide.LEFT, at = 0L)

        assertEquals(POSITION_MS - 15_000L, seek?.targetMs)
        assertEquals(-15_000L, seek?.deltaMs)
    }

    @Test
    fun `a right double tap seeks fifteen seconds forward`() {
        val seek = doubleTap(SeekSide.RIGHT, at = 0L)

        assertEquals(POSITION_MS + 15_000L, seek?.targetMs)
        assertEquals(15_000L, seek?.deltaMs)
    }

    @Test
    fun `five right double taps add up to seventy five seconds`() {
        val seeks = (0 until 5).mapNotNull { index ->
            doubleTap(SeekSide.RIGHT, at = index * PAIR_SPACING_MS)
        }

        assertEquals(
            listOf(15_000L, 30_000L, 45_000L, 60_000L, 75_000L),
            seeks.map { it.deltaMs },
        )
        assertEquals(POSITION_MS + 75_000L, seeks.last().targetMs)
    }

    @Test
    fun `a direction change turns from the last logical target`() {
        val rights = (0 until 3).mapNotNull { index ->
            doubleTap(SeekSide.RIGHT, at = index * PAIR_SPACING_MS)
        }
        assertEquals("three steps to the right", 45_000L, rights.last().deltaMs)

        val back = doubleTap(SeekSide.LEFT, at = 3 * PAIR_SPACING_MS)
        assertEquals("one step back from +45 s", POSITION_MS + 30_000L, back?.targetMs)
        assertEquals(-15_000L, back?.deltaMs)

        val backAgain = doubleTap(SeekSide.LEFT, at = 4 * PAIR_SPACING_MS)
        assertEquals("the new direction keeps accumulating", -30_000L, backAgain?.deltaMs)
        assertEquals(POSITION_MS + 15_000L, backAgain?.targetMs)
    }

    @Test
    fun `the sequence ends when the window passes`() {
        val first = doubleTap(SeekSide.RIGHT, at = 0L)
        assertEquals(15_000L, first?.deltaMs)

        // Well past the one-second window: this is a new sequence from the player's position.
        val later = doubleTap(SeekSide.RIGHT, at = 2_000L)
        assertEquals(15_000L, later?.deltaMs)
        assertEquals(POSITION_MS + 15_000L, later?.targetMs)
    }

    @Test
    fun `a new playback resets the accumulation`() {
        doubleTap(SeekSide.RIGHT, at = 0L)
        doubleTap(SeekSide.RIGHT, at = PAIR_SPACING_MS)

        taps.reset()

        val afterReset = doubleTap(SeekSide.RIGHT, at = PAIR_SPACING_MS + 100L)
        assertEquals("the first tap of the new playback is one step", 15_000L, afterReset?.deltaMs)
        assertEquals(POSITION_MS + 15_000L, afterReset?.targetMs)
    }

    @Test
    fun `a seek at the beginning stops at zero`() {
        val nearStart = doubleTap(SeekSide.LEFT, at = 0L, position = 10_000L)

        assertEquals(0L, nearStart?.targetMs)
        assertEquals("the acknowledgement shows what was actually applied", -10_000L, nearStart?.deltaMs)
    }

    @Test
    fun `a seek at the very beginning has nothing to do`() {
        assertNull(doubleTap(SeekSide.LEFT, at = 0L, position = 0L))
    }

    @Test
    fun `a seek at the end stops one second before it`() {
        val position = DURATION_MS - 5_000L

        val toTheEnd = doubleTap(SeekSide.RIGHT, at = 0L, position = position)
        assertEquals(MAX_MS, toTheEnd?.targetMs)
        assertEquals(4_000L, toTheEnd?.deltaMs)

        // Already at the guard: another step cannot move and must not be announced.
        assertNull(doubleTap(SeekSide.RIGHT, at = PAIR_SPACING_MS, position = position))
    }

    @Test
    fun `a press outside the pair window starts a new pair`() {
        assertNull(press(SeekSide.RIGHT, at = 0L))
        assertNull("too late to be the second press of a pair", press(SeekSide.RIGHT, at = 500L))
        assertEquals("but it opened a new pair", 15_000L, press(SeekSide.RIGHT, at = 600L)?.deltaMs)
    }

    @Test
    fun `repeated calls with the same time are deterministic`() {
        fun sequence(accumulator: SeekTapAccumulator): List<DoubleTapSeek?> = (0 until 4).map {
            accumulator.press(
                side = SeekSide.RIGHT,
                nowMs = 0L,
                positionMs = 0L,
                minMs = 0L,
                maxMs = MAX_MS,
                doubleTapWindowMs = DOUBLE_TAP_MS,
            )
        }

        val first = sequence(SeekTapAccumulator())
        val second = sequence(SeekTapAccumulator())

        assertEquals("the same inputs give the same sequence", first, second)
        assertNull(first[0])
        assertEquals(15_000L, first[1]?.deltaMs)
        assertNull(first[2])
        assertEquals("the sequence continues at the same timestamp", 30_000L, first[3]?.deltaMs)
    }
}
