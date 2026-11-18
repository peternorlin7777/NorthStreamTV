package com.northstream.tv.data.xtream

import com.northstream.tv.R
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import java.time.Instant
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class XtreamGuideTest {

    private lateinit var server: MockWebServer
    private lateinit var api: XtreamApi
    private var now = System.currentTimeMillis()

    private val windowStart = Instant.parse("2026-10-22T09:00:00Z").toEpochMilli()
    private val windowEnd = Instant.parse("2026-10-22T13:00:00Z").toEpochMilli()

    private val xmltv = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tv>
          <programme start="20261022120000 +0200" stop="20261022130000 +0200" channel="sport1.se">
            <title>Sportnytt</title>
            <desc>Nyheter från sporten</desc>
          </programme>
          <programme start="20261022130000 +0200" stop="20261022140000 +0200" channel="sport1.se">
            <title>Fotboll</title>
          </programme>
        </tv>
    """.trimIndent()

    private fun source(url: String = server.url("/").toString().trimEnd('/')) = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = url,
        username = "testuser",
        password = "synthetic-pass",
    )

    private fun channel(id: String, epg: String?) = Channel(
        id = id,
        name = "Kanal $id",
        streamUrl = "http://panel.example/live/testuser/synthetic-pass/$id.m3u8",
        epgChannelId = epg,
        providerId = id,
        sourceId = "xt",
    )

    private fun guide(
        source: PlaylistSource = source(),
        channels: List<Channel>,
        force: Boolean = false,
    ): GuideResult = runBlocking {
        api.guide(source, channels, windowStart, windowEnd, force)
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val http = HttpFetcher()
        api = XtreamApi(http, XtreamGuide(http) { now })
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `xmltv url points at the documented endpoint with encoded credentials`() {
        val url = XtreamUrls.xmltvUrl("panel.example:8080/", "user name", "p&ss")

        assertTrue(url.startsWith("http://panel.example:8080/xmltv.php?"))
        assertTrue(url.contains("username=user%20name"))
        assertTrue(url.contains("password=p%26ss"))
    }

    @Test
    fun `maps xmltv programmes to channels by epg id`() {
        server.enqueue(MockResponse().setBody(xmltv))

        val channels = listOf(
            channel("101", "sport1.se"),
            channel("102", "sport2.se"),
            channel("103", null),
        )
        val ready = guide(channels = channels) as GuideResult.Ready

        assertEquals(1, ready.channels.size)
        assertEquals("101", ready.channels.single().channel.providerId)
        assertEquals(
            listOf("Sportnytt", "Fotboll"),
            ready.channels.single().programmes.map { it.title },
        )
        assertEquals("Nyheter från sporten", ready.channels.single().programmes.first().description)
        // 102 has an epg id without data, 103 has no epg id at all.
        assertEquals(2, ready.channelsWithoutEpg)
        assertEquals(1, server.requestCount)
        assertEquals("/xmltv.php", server.takeRequest().path?.substringBefore('?'))
    }

    @Test
    fun `result is cached for the ttl and refresh forces a new request`() {
        server.enqueue(MockResponse().setBody(xmltv))
        server.enqueue(MockResponse().setBody(xmltv))
        server.enqueue(MockResponse().setBody(xmltv))
        val channels = listOf(channel("101", "sport1.se"))

        guide(channels = channels)
        guide(channels = channels)
        assertEquals(1, server.requestCount)

        now += 11 * 60 * 1000
        guide(channels = channels)
        assertEquals(2, server.requestCount)

        guide(channels = channels, force = true)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `empty xmltv answer is reported as a missing guide`() {
        server.enqueue(MockResponse().setBody("""<html><body>Not found</body></html>"""))

        val empty = guide(channels = listOf(channel("101", "sport1.se"))) as GuideResult.Empty

        assertEquals(R.string.guide_empty_no_programmes, empty.message.resId)
    }

    @Test
    fun `http failure is reported and not cached as empty`() {
        server.enqueue(MockResponse().setResponseCode(503))

        val failed = guide(channels = listOf(channel("101", "sport1.se")))
        assertTrue(failed is GuideResult.Failed)

        server.enqueue(MockResponse().setBody(xmltv))
        val retried = guide(channels = listOf(channel("101", "sport1.se")))
        assertTrue(retried is GuideResult.Ready)
    }

    @Test
    fun `channels without epg ids are reported without any network request`() {
        val result = guide(channels = listOf(channel("101", null)))

        assertTrue(result is GuideResult.Empty)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `missing credentials produce a readable failure`() {
        val failed = guide(
            source = source().copy(password = ""),
            channels = listOf(channel("101", "sport1.se")),
        ) as GuideResult.Failed

        assertEquals(R.string.guide_error_missing_credentials, failed.message.resId)
    }
}
