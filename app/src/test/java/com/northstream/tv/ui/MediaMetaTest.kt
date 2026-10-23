package com.northstream.tv.ui

import com.northstream.tv.ui.library.episodeLabel
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.formatRuntimeLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Provider metadata is formatted for display but never invented. */
class MediaMetaTest {

    @Test
    fun `runtime in hh mm ss becomes a readable length`() {
        assertEquals("45 min", formatRuntimeLabel("00:45:00"))
        assertEquals("1 tim 32 min", formatRuntimeLabel("01:32:00"))
        assertEquals("2 tim", formatRuntimeLabel("02:00:00"))
    }

    @Test
    fun `plain seconds and plain minutes are told apart`() {
        assertEquals("1 tim 30 min", formatRuntimeLabel("5400"))
        assertEquals("45 min", formatRuntimeLabel("45"))
        assertEquals("2 tim 12 min", formatRuntimeLabel("132"))
    }

    @Test
    fun `free text runtime is kept instead of guessed`() {
        assertEquals("1h 32min", formatRuntimeLabel("1h 32min"))
        assertEquals("Okänd", formatRuntimeLabel("Okänd"))
    }

    @Test
    fun `missing runtime is null`() {
        assertNull(formatRuntimeLabel(null))
        assertNull(formatRuntimeLabel(""))
        assertNull(formatRuntimeLabel("   "))
        assertNull(formatRuntimeLabel("00:00:00"))
    }

    @Test
    fun `rating is normalised and zero means no rating`() {
        assertEquals("7.5", formatRating("7.500000"))
        assertEquals("8", formatRating("8"))
        assertEquals("7.1", formatRating("7.1"))
        assertNull(formatRating("0"))
        assertNull(formatRating(null))
        assertNull(formatRating(""))
        // A non-numeric provider value is shown as-is rather than dropped.
        assertEquals("PG-13", formatRating("PG-13"))
    }

    @Test
    fun `episode labels use season and episode numbers`() {
        assertEquals("S1 A4", episodeLabel(1, 4))
        assertEquals("S12 A103", episodeLabel(12, 103))
    }
}
