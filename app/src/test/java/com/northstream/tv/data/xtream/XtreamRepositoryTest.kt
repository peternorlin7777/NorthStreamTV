package com.northstream.tv.data.xtream

import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class XtreamRepositoryTest {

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
                    "get_live_categories" -> fixture("xtream_live_categories.json")
                    "get_live_streams" -> fixture("xtream_live_streams.json")
                    else -> return MockResponse().setResponseCode(400)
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

    @Test
    fun `loads live categories and channels from an xtream panel`() = runTest {
        val host = server.url("/").toString().trimEnd('/')
        val source = PlaylistSource(
            id = "xt",
            name = "Testpanel",
            type = SourceType.XTREAM,
            url = host,
            username = "user",
            password = "pass",
        )

        val playlist = XtreamRepository(XtreamApi(HttpFetcher())).loadPlaylist(source)

        assertEquals(listOf("Sport", "Nyheter"), playlist.categories.map { it.name })
        assertEquals(4, playlist.channels.size)
        assertEquals("$host/live/user/pass/101.m3u8", playlist.channels.first().streamUrl)

        val requested = mutableListOf<String>()
        repeat(2) {
            val request = server.takeRequest()
            requested += request.requestUrl?.queryParameter("action").orEmpty()
            assertEquals("user", request.requestUrl?.queryParameter("username"))
            assertEquals("/player_api.php", request.requestUrl?.encodedPath)
        }
        assertTrue(requested.containsAll(listOf("get_live_categories", "get_live_streams")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects sources without credentials`() = runTest {
        val source = PlaylistSource(
            id = "xt",
            name = "Testpanel",
            type = SourceType.XTREAM,
            url = server.url("/").toString(),
        )
        XtreamRepository(XtreamApi(HttpFetcher())).loadPlaylist(source)
    }
}
