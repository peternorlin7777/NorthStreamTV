package com.northstream.tv.data.xtream

import com.northstream.tv.R
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.http.NetworkPolicy
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import java.time.Instant
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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
        // The network layer retries a 503, so the panel must keep failing for every attempt of the
        // first fetch; the next fetch then answers normally.
        var calls = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                calls++
                return if (calls <= NetworkPolicy.MAX_ATTEMPTS) {
                    MockResponse().setResponseCode(503)
                } else {
                    MockResponse().setBody(xmltv)
                }
            }
        }

        val failed = guide(channels = listOf(channel("101", "sport1.se")))
        assertTrue(failed is GuideResult.Failed)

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

    private fun xmltvWith(title: String) = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tv>
          <programme start="20261022120000 +0200" stop="20261022130000 +0200" channel="sport1.se">
            <title>$title</title>
          </programme>
        </tv>
    """.trimIndent()

    private fun titles(result: GuideResult): List<String> =
        (result as GuideResult.Ready).channels.single().programmes.map { it.title }

    @Test
    fun `the same profile and connection reuse the cached guide`() {
        server.enqueue(MockResponse().setBody(xmltvWith("Sportnytt")))
        val profile = source()
        val channels = listOf(channel("101", "sport1.se"))

        guide(source = profile, channels = channels)
        val second = guide(source = profile, channels = channels)

        assertEquals(listOf("Sportnytt"), titles(second))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a changed server address is a new guide cache identity`() {
        server.enqueue(MockResponse().setBody(xmltvWith("Gammalt")))
        server.enqueue(MockResponse().setBody(xmltvWith("Nytt")))
        val channels = listOf(channel("101", "sport1.se"))
        val old = source(server.url("/old").toString())
        val edited = old.copy(url = server.url("/new").toString())

        guide(source = old, channels = channels)
        val afterEdit = guide(source = edited, channels = channels)

        assertEquals(listOf("Nytt"), titles(afterEdit))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a changed username is a new guide cache identity`() {
        server.enqueue(MockResponse().setBody(xmltvWith("Gammalt")))
        server.enqueue(MockResponse().setBody(xmltvWith("Nytt")))
        val channels = listOf(channel("101", "sport1.se"))
        val old = source()

        guide(source = old, channels = channels)
        val afterEdit = guide(source = old.copy(username = "annan-user"), channels = channels)

        assertEquals(listOf("Nytt"), titles(afterEdit))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a changed password is a new guide cache identity`() {
        server.enqueue(MockResponse().setBody(xmltvWith("Gammalt")))
        server.enqueue(MockResponse().setBody(xmltvWith("Nytt")))
        val channels = listOf(channel("101", "sport1.se"))
        val old = source()

        guide(source = old, channels = channels)
        val afterEdit = guide(source = old.copy(password = "annat-losenord"), channels = channels)

        assertEquals(listOf("Nytt"), titles(afterEdit))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a renamed profile keeps its guide cache identity`() {
        server.enqueue(MockResponse().setBody(xmltvWith("Sportnytt")))
        val channels = listOf(channel("101", "sport1.se"))
        val before = source()

        guide(source = before, channels = channels)
        val afterRename = guide(source = before.copy(name = "Nytt namn"), channels = channels)

        assertEquals(listOf("Sportnytt"), titles(afterRename))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `an old connection's guide cannot be shown for a new connection`() {
        server.enqueue(MockResponse().setBody(xmltvWith("Gammalt")))
        server.enqueue(MockResponse().setBody(xmltvWith("Nytt")))
        val channels = listOf(channel("101", "sport1.se"))
        val old = source(server.url("/old").toString())
        val edited = old.copy(url = server.url("/new").toString())

        val fromOld = titles(guide(source = old, channels = channels))
        val fromNew = titles(guide(source = edited, channels = channels))
        // The old connection's own cached entry is still its own: the two identities do not mix.
        val fromOldAgain = titles(guide(source = old, channels = channels))

        assertEquals(listOf("Gammalt"), fromOld)
        assertEquals(listOf("Nytt"), fromNew)
        assertEquals(listOf("Gammalt"), fromOldAgain)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `an m3u profile never reaches the xtream guide`() {
        val m3u = PlaylistSource(
            id = "m3u",
            name = "Lista",
            type = SourceType.M3U,
            url = server.url("/list.m3u").toString(),
        )

        val result = guide(source = m3u, channels = listOf(channel("101", "sport1.se")))

        assertTrue(result is GuideResult.Failed)
        assertEquals(
            R.string.guide_error_missing_credentials,
            (result as GuideResult.Failed).message.resId,
        )
        assertEquals(0, server.requestCount)
    }
}
