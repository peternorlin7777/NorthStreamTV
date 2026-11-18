package com.northstream.tv.ui

import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.ui.library.RuntimeLabel
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.parseRuntimeLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Provider metadata is parsed for display but never invented, and labels follow the locale. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "sv")
class MediaMetaTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun `runtime in hh mm ss becomes a readable length`() {
        assertEquals(RuntimeLabel.Minutes(45), parseRuntimeLabel("00:45:00"))
        assertEquals(RuntimeLabel.HoursMinutes(1, 32), parseRuntimeLabel("01:32:00"))
        assertEquals(RuntimeLabel.Hours(2), parseRuntimeLabel("02:00:00"))
    }

    @Test
    fun `plain seconds and plain minutes are told apart`() {
        assertEquals(RuntimeLabel.HoursMinutes(1, 30), parseRuntimeLabel("5400"))
        assertEquals(RuntimeLabel.Minutes(45), parseRuntimeLabel("45"))
        assertEquals(RuntimeLabel.HoursMinutes(2, 12), parseRuntimeLabel("132"))
    }

    @Test
    fun `free text runtime is kept instead of guessed`() {
        assertEquals(RuntimeLabel.Raw("1h 32min"), parseRuntimeLabel("1h 32min"))
        assertEquals(RuntimeLabel.Raw("Okänd"), parseRuntimeLabel("Okänd"))
    }

    @Test
    fun `missing runtime is null`() {
        assertNull(parseRuntimeLabel(null))
        assertNull(parseRuntimeLabel(""))
        assertNull(parseRuntimeLabel("   "))
        assertNull(parseRuntimeLabel("00:00:00"))
    }

    @Test
    fun `swedish runtime and episode labels`() {
        assertEquals("1 tim 32 min", context.getString(R.string.runtime_hours_minutes, 1, 32))
        assertEquals("2 tim", context.getString(R.string.runtime_hours, 2))
        assertEquals("45 min", context.getString(R.string.runtime_minutes, 45))
        assertEquals("S1 A4", context.getString(R.string.episode_label, 1, 4))
    }

    @Test
    @Config(qualifiers = "en")
    fun `english runtime and episode labels`() {
        assertEquals("1 h 32 min", context.getString(R.string.runtime_hours_minutes, 1, 32))
        assertEquals("2 h", context.getString(R.string.runtime_hours, 2))
        assertEquals("45 min", context.getString(R.string.runtime_minutes, 45))
        assertEquals("S1 E4", context.getString(R.string.episode_label, 1, 4))
    }

    @Test
    fun `rating is normalised and zero means no rating`() {
        // Under the Swedish qualifier the decimal separator is a comma, as viewers expect.
        assertEquals("7,5", formatRating("7.500000"))
        assertEquals("8", formatRating("8"))
        assertEquals("7,1", formatRating("7.1"))
        assertNull(formatRating("0"))
        assertNull(formatRating(null))
        assertNull(formatRating(""))
        // A non-numeric provider value is shown as-is rather than dropped.
        assertEquals("PG-13", formatRating("PG-13"))
    }
}
