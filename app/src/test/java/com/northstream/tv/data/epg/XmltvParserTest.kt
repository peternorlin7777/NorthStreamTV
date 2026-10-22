package com.northstream.tv.data.epg

import java.io.ByteArrayInputStream
import java.time.Instant
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XmltvParserTest {

    private val windowStart = Instant.parse("2026-10-22T09:00:00Z").toEpochMilli()
    private val windowEnd = Instant.parse("2026-10-22T13:00:00Z").toEpochMilli()

    private val sample = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tv>
          <channel id="sport1.se"><display-name>Sport 1</display-name></channel>
          <programme start="20261022120000 +0200" stop="20261022130000 +0200" channel="sport1.se">
            <title lang="sv">Nyheter &amp; sport</title>
            <desc><![CDATA[Ett program med & tecken]]></desc>
          </programme>
          <programme start="20261022130000 +0200" stop="20261022140000 +0200" channel="sport1.se">
            <title>Nästa program</title>
            <desc>Beskrivning med &#65; i sig</desc>
          </programme>
          <programme start="20261022110000 +0200" stop="20261022120000 +0200" channel="nyheter.se">
            <title>Morgonnyheter</title>
          </programme>
          <programme start="20261022190000 +0200" stop="20261022200000 +0200" channel="sport1.se">
            <title>Utanför fönstret</title>
          </programme>
        </tv>
    """.trimIndent()

    private fun parse(
        xml: String,
        channels: Set<String> = setOf("sport1.se"),
        maxProgrammes: Int = XmltvParser.MAX_PROGRAMMES,
    ): XmltvResult = XmltvParser.parse(
        input = ByteArrayInputStream(xml.toByteArray()),
        windowStartMillis = windowStart,
        windowEndMillis = windowEnd,
        channelIds = channels,
        maxProgrammes = maxProgrammes,
    )

    @Test
    fun `parses programmes with the offset from the document`() {
        val result = parse(sample)

        val sport = result.programmesByChannel.getValue("sport1.se")
        assertEquals(2, sport.size)
        assertEquals("Nyheter & sport", sport[0].title)
        assertEquals("Ett program med & tecken", sport[0].description)
        // 12:00 +0200 is 10:00 UTC regardless of the device time zone.
        assertEquals(Instant.parse("2026-10-22T10:00:00Z").toEpochMilli(), sport[0].startMillis)
        assertEquals(Instant.parse("2026-10-22T11:00:00Z").toEpochMilli(), sport[0].endMillis)
        assertEquals("Nästa program", sport[1].title)
        assertEquals("Beskrivning med A i sig", sport[1].description)
        assertEquals("xmltv:sport1.se:${sport[0].startMillis}", sport[0].id)
        assertTrue(sport[0].isLiveAt(sport[0].startMillis + 1))
        assertFalse(sport[0].isLiveAt(sport[0].endMillis))
    }

    @Test
    fun `programmes of other channels and outside the window are skipped`() {
        val result = parse(sample)

        assertEquals(setOf("sport1.se"), result.programmesByChannel.keys)
        assertTrue(
            result.programmesByChannel.values.flatten().none { it.title == "Morgonnyheter" },
        )
        assertTrue(
            result.programmesByChannel.values.flatten().none { it.title == "Utanför fönstret" },
        )
        // Both in-window programmes of sport1.se survive; the two others are filtered out.
        assertEquals(2, result.keptProgrammes)
        assertEquals(4, result.seenProgrammes)
    }

    @Test
    fun `keeps programmes of every requested channel`() {
        val result = parse(sample, channels = setOf("sport1.se", "nyheter.se"))

        assertEquals(setOf("sport1.se", "nyheter.se"), result.programmesByChannel.keys)
        assertEquals("Morgonnyheter", result.programmesByChannel.getValue("nyheter.se").single().title)
    }

    @Test
    fun `time window boundaries are half open`() {
        val exactlyAtStart = """
            <tv>
              <programme start="20261022110000 +0200" stop="20261022120000 +0200" channel="sport1.se">
                <title>Startar precis vid fönstrets början</title>
              </programme>
              <programme start="20261022150000 +0200" stop="20261022160000 +0200" channel="sport1.se">
                <title>Startar vid fönstrets slut</title>
              </programme>
            </tv>
        """.trimIndent()

        val result = parse(exactlyAtStart)
        assertEquals(
            listOf("Startar precis vid fönstrets början"),
            result.programmesByChannel.getValue("sport1.se").map { it.title },
        )
    }

    @Test
    fun `caps the number of retained programmes and reports truncation`() {
        val many = buildString {
            append("<tv>")
            repeat(10) { index ->
                append(
                    """<programme start="20261022120000 +0200" stop="20261022120500 +0200" channel="sport1.se">""" +
                        "<title>Program $index</title></programme>",
                )
            }
            append("</tv>")
        }

        val result = parse(many, maxProgrammes = 4)
        assertTrue(result.truncated)
        assertEquals(4, result.keptProgrammes)
    }

    @Test
    fun `html or empty answers yield no programmes`() {
        assertTrue(parse("<html><body>Login failed</body></html>").programmesByChannel.isEmpty())
        assertTrue(parse("").programmesByChannel.isEmpty())
        assertTrue(parse("   ").programmesByChannel.isEmpty())
        assertFalse(parse("").truncated)
    }

    @Test
    fun `a truncated document keeps what was parsed and does not throw`() {
        val truncated = """
            <tv>
              <programme start="20261022120000 +0200" stop="20261022130000 +0200" channel="sport1.se">
                <title>Avbrutet program
        """.trimIndent()

        val result = parse(truncated)
        val programmes = result.programmesByChannel["sport1.se"].orEmpty()
        assertEquals(1, programmes.size)
        assertEquals("Avbrutet program", programmes.single().title)
    }

    @Test
    fun `programme without timestamps is ignored`() {
        val broken = """
            <tv>
              <programme channel="sport1.se"><title>Ingen tid</title></programme>
              <programme start="inte ett datum" stop="20261022130000 +0200" channel="sport1.se">
                <title>Fel datum</title>
              </programme>
            </tv>
        """.trimIndent()

        val result = parse(broken)
        assertTrue(result.programmesByChannel.isEmpty())
    }

    @Test
    fun `timestamps without offset use the device time zone`() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Stockholm"))
            val start = XmltvTime.parse("20261022120000")
            assertEquals(Instant.parse("2026-10-22T10:00:00Z").toEpochMilli(), start)
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `time parser rejects garbage`() {
        assertEquals(null, XmltvTime.parse(null))
        assertEquals(null, XmltvTime.parse(""))
        assertEquals(null, XmltvTime.parse("2026-10-22 12:00:00"))
    }

    @Test
    fun `entities are decoded without breaking unknown ones`() {
        assertEquals("a & b <c> \"d\" 'e'", XmltvParser.decodeEntities("a &amp; b &lt;c&gt; &quot;d&quot; &apos;e&apos;"))
        assertEquals("A", XmltvParser.decodeEntities("&#65;"))
        assertEquals("A", XmltvParser.decodeEntities("&#x41;"))
        assertEquals("100% & mer", XmltvParser.decodeEntities("100% & mer"))
        assertEquals("&unknown", XmltvParser.decodeEntities("&unknown"))
    }
}
