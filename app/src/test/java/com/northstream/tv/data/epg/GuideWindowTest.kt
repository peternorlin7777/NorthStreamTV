package com.northstream.tv.data.epg

import com.northstream.tv.data.model.Channel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Time window maths and the Live-TV mini EPG, without a device. */
class GuideWindowTest {

    private val hour = 60L * 60L * 1000L

    private val channel = Channel(
        id = "xt_101",
        name = "Sportkanalen",
        streamUrl = "http://panel.example/live/101.m3u8",
        sourceId = "xt",
    )

    private fun programme(title: String, start: Long, end: Long) = GuideProgramme(
        id = "p_$title",
        channelId = "sport1.se",
        title = title,
        description = "",
        startMillis = start,
        endMillis = end,
    )

    @Test
    fun `window covers a full day with history and prime time`() {
        val now = 1_700_000_000_000

        val window = GuideWindow.around(now)

        assertEquals(24 * hour, window.durationMillis)
        // Six hours of history, rounded down to a clean half-hour boundary.
        assertTrue(now - window.startMillis in 6 * hour..(6 * hour + 30 * 60 * 1000))
        assertEquals(0L, window.startMillis % (30L * 60L * 1000L))
    }

    @Test
    fun `window can be shifted without changing its length`() {
        val window = GuideWindow.around(1_700_000_000_000)
        val shifted = window.shiftedByHours(-3)

        assertEquals(window.durationMillis, shifted.durationMillis)
        assertEquals(window.startMillis - 3 * hour, shifted.startMillis)
    }

    @Test
    fun `mini epg reports what is on now and what is next`() {
        val now = 1_700_000_000_000
        val row = GuideChannel(
            channel = channel,
            programmes = listOf(
                programme("Morgon", now - 2 * hour, now - hour),
                programme("Pågår", now - hour, now + hour),
                programme("Nästa", now + hour, now + 2 * hour),
            ),
        )

        val mini = row.miniEpg(now)

        assertEquals("Pågår", mini.current?.title)
        assertEquals("Nästa", mini.next?.title)
    }

    @Test
    fun `between programmes only the next one is reported`() {
        val now = 1_700_000_000_000
        val row = GuideChannel(
            channel = channel,
            programmes = listOf(
                programme("Tidigare", now - 2 * hour, now - hour),
                programme("Senare", now + 2 * hour, now + 3 * hour),
            ),
        )

        val mini = row.miniEpg(now)

        assertNull(mini.current)
        assertEquals("Senare", mini.next?.title)
    }

    @Test
    fun `channel without any programme data has an empty mini epg`() {
        val row = GuideChannel(channel = channel, programmes = emptyList())

        val mini = row.miniEpg(1_700_000_000_000)

        assertNull(mini.current)
        assertNull(mini.next)
    }

    @Test
    fun `mini epg map is keyed by channel id and only contains real data`() {
        val now = 1_700_000_000_000
        val other = channel.copy(id = "xt_102", name = "Nyhetskanalen")
        val ready = GuideResult.Ready(
            channels = listOf(
                GuideChannel(
                    channel = channel,
                    programmes = listOf(programme("Pågår", now - hour, now + hour)),
                ),
                GuideChannel(channel = other, programmes = emptyList()),
            ),
            windowStartMillis = now - 6 * hour,
            windowEndMillis = now + 18 * hour,
            channelsWithoutEpg = 1,
        )

        val map = ready.miniEpgByChannel(now)

        assertEquals("Pågår", map.getValue("xt_101").current?.title)
        assertNull(map.getValue("xt_102").current)
        assertTrue(map.containsKey("xt_102"))
    }
}
