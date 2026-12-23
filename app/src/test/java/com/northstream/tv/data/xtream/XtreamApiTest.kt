package com.northstream.tv.data.xtream

import com.northstream.tv.R
import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * The API client is tested against mocked Xtream responses before any real provider is used.
 * All credentials here are synthetic.
 */
class XtreamApiTest {

    private lateinit var server: MockWebServer

    private fun fixture(name: String): String =
        checkNotNull(javaClass.classLoader?.getResource(name)) { "Missing fixture $name" }
            .readText()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action")
                val body = when (action) {
                    null -> fixture("xtream_account_active.json")
                    "get_live_categories" -> fixture("xtream_live_categories.json")
                    "get_live_streams" -> fixture("xtream_live_streams.json")
                    "get_vod_categories" -> fixture("xtream_vod_categories.json")
                    "get_vod_streams" -> fixture("xtream_vod_streams.json")
                    "get_series_categories" -> fixture("xtream_series_categories.json")
                    "get_series" -> fixture("xtream_series.json")
                    "get_series_info" -> fixture("xtream_series_info.json")
                    "get_short_epg", "get_simple_data_table" -> fixture("xtream_epg.json")
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody(body)
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun source(host: String = server.url("/").toString()): PlaylistSource = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = host,
        username = "testuser",
        password = "synthetic-pass",
    )

    private fun api(client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()): XtreamApi = XtreamApi(HttpFetcher(client))

    @Test
    fun `account info is fetched without an action and verified`() = runTest {
        val account = api().accountInfo(source())

        assertTrue(account.isActive)
        assertEquals(listOf("m3u8", "ts"), account.allowedOutputFormats)
        assertEquals("Europe/Stockholm", account.timezone)

        val request = server.takeRequest()
        assertEquals("/player_api.php", request.requestUrl?.encodedPath)
        assertEquals("testuser", request.requestUrl?.queryParameter("username"))
        assertEquals("synthetic-pass", request.requestUrl?.queryParameter("password"))
        assertEquals(null, request.requestUrl?.queryParameter("action"))
    }

    @Test
    fun `live categories and channels are fetched concurrently`() = runTest {
        val playlist = api().live(source())

        assertEquals(listOf("Sport", "Nyheter"), playlist.categories.map { it.name })
        assertEquals(4, playlist.channels.size)
        assertEquals("Sport One", playlist.channels.first().name)

        val actions = mutableListOf<String?>()
        repeat(2) { actions += server.takeRequest().requestUrl?.queryParameter("action") }
        assertTrue(actions.containsAll(listOf("get_live_categories", "get_live_streams")))
    }

    @Test
    fun `movies and their categories are fetched`() = runTest {
        val catalog = api().movies(source())

        assertEquals(listOf("Action", "Komedi"), catalog.categories.map { it.name })
        assertEquals(2, catalog.items.size)
        assertEquals("Testfilm Ett", catalog.items.first().name)
    }

    @Test
    fun `series and series detail are fetched`() = runTest {
        val api = api()
        val catalog = api.series(source())
        assertEquals(1, catalog.items.size)
        assertEquals("900", catalog.items.single().providerId)

        val detail = api.seriesDetail(source(), seriesId = "900")
        assertEquals(3, detail.episodeCount)

        val actions = mutableListOf<RecordedRequest>()
        // Two requests for the series catalog plus one for the series info.
        repeat(3) { actions += server.takeRequest() }
        assertTrue(actions.any { it.requestUrl?.queryParameter("action") == "get_series_info" })
        val infoRequest = actions.first {
            it.requestUrl?.queryParameter("action") == "get_series_info"
        }
        assertEquals("900", infoRequest.requestUrl?.queryParameter("series_id"))
    }

    @Test
    fun `epg uses the short listing endpoint with stream id and limit`() = runTest {
        val entries = api().epg(source(), channelId = "101", limit = 6)

        assertEquals(2, entries.size)
        assertEquals("Testprogram", entries.first().title)

        val request = server.takeRequest()
        assertEquals("get_short_epg", request.requestUrl?.queryParameter("action"))
        assertEquals("101", request.requestUrl?.queryParameter("stream_id"))
        assertEquals("6", request.requestUrl?.queryParameter("limit"))
    }

    @Test
    fun `epg falls back to the data table when short epg is not supported`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action")
                if (action == "get_short_epg") {
                    return MockResponse().setResponseCode(500)
                }
                if (action == "get_simple_data_table") {
                    return MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody(fixture("xtream_epg.json"))
                }
                return MockResponse().setResponseCode(404)
            }
        }

        val entries = api().epg(source(), channelId = "101")

        assertEquals(2, entries.size)
        // A 500 is retried by the network layer, so the short epg is asked for more than once
        // before the fallback. What matters is that the fallback is still what completes the call.
        val actions = (0 until server.requestCount).map {
            server.takeRequest().requestUrl?.queryParameter("action")
        }
        assertTrue(actions.contains("get_short_epg"))
        assertEquals("the data table fallback is the last request", "get_simple_data_table", actions.last())
    }

    @Test
    fun `epg without any listings returns an empty list instead of failing`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody(fixture("xtream_epg_empty.json"))
        }

        assertTrue(api().epg(source(), channelId = "101").isEmpty())
    }

    @Test
    fun `http errors become readable messages without credentials`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(503)
        }

        try {
            api().live(source())
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_http_status, expected.userMessage.resId)
            assertEquals(listOf(503), expected.userMessage.args)
            assertFalse(expected.message.orEmpty().contains("synthetic-pass"))
            assertFalse(expected.message.orEmpty().contains("testuser"))
        }
    }

    @Test
    fun `html responses are reported as a wrong address`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse()
                .setHeader("Content-Type", "text/html")
                .setBody("<!DOCTYPE html><html><body>not a panel</body></html>")
        }

        try {
            api().accountInfo(source())
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_html_response, expected.userMessage.resId)
        }
    }

    @Test
    fun `invalid json is reported as an unexpected answer`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("{not valid json")
        }

        try {
            api().live(source())
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_parse_payload, expected.userMessage.resId)
        }
    }

    @Test
    fun `timeouts are reported as timeouts`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
        }
        val client = OkHttpClient.Builder()
            .callTimeout(400, TimeUnit.MILLISECONDS)
            .connectTimeout(400, TimeUnit.MILLISECONDS)
            .readTimeout(400, TimeUnit.MILLISECONDS)
            .build()

        try {
            api(client).accountInfo(source())
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_timeout, expected.userMessage.resId)
        }
    }

    @Test
    fun `a blank category answer is reported as an empty response`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("")
        }

        try {
            api().live(source())
            fail("a blank HTTP 200 body must not be an empty catalog")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_empty_response_for, expected.userMessage.resId)
        }
    }

    @Test
    fun `a blank live channel answer is reported as an empty response`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action")
                if (action == "get_live_categories") {
                    return MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody(fixture("xtream_live_categories.json"))
                }
                return MockResponse().setHeader("Content-Type", "application/json").setBody("")
            }
        }

        try {
            api().live(source())
            fail("a blank HTTP 200 body must not be an empty catalog")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_empty_response_for, expected.userMessage.resId)
        }
    }

    @Test
    fun `a blank series answer is reported as an empty response`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action")
                if (action == "get_series_categories") {
                    return MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody(fixture("xtream_series_categories.json"))
                }
                return MockResponse().setHeader("Content-Type", "application/json").setBody("")
            }
        }

        try {
            api().series(source())
            fail("a blank HTTP 200 body must not be an empty catalog")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_empty_response_for, expected.userMessage.resId)
        }
    }

    @Test
    fun `an empty array is a real empty live catalog`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("[]")
        }

        val playlist = api().live(source())

        assertTrue(playlist.categories.isEmpty())
        assertTrue(playlist.channels.isEmpty())
    }

    @Test
    fun `an empty array is a real empty series catalog`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("[]")
        }

        val catalog = api().series(source())

        assertTrue(catalog.categories.isEmpty())
        assertTrue(catalog.items.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `profile without credentials is rejected before any request`() = runTest {
        val withoutCredentials = PlaylistSource(
            id = "xt",
            name = "Testpanel",
            type = SourceType.XTREAM,
            url = server.url("/").toString(),
        )
        api().accountInfo(withoutCredentials)
    }

    @Test
    fun `profile without a password explains what to do`() = runTest {
        val noPassword = PlaylistSource(
            id = "xt",
            name = "Testpanel",
            type = SourceType.XTREAM,
            url = server.url("/").toString(),
            username = "testuser",
        )
        try {
            api().accountInfo(noPassword)
            fail("Expected IllegalArgumentException")
        } catch (expected: MissingCredentialsException) {
            assertEquals(R.string.error_missing_password, expected.userMessage.resId)
        }
        assertEquals(0, server.requestCount)
    }
}
