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
import org.junit.Before
import org.junit.Test

/**
 * End-to-end check of the real HTTP path: a provider that returns a several-megabyte movie
 * catalog is parsed from the response body stream (not from a buffered copy).
 */
class XtreamLargeCatalogApiTest {

    private lateinit var server: MockWebServer
    private val movieCount = 6_000

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                when (request.requestUrl?.queryParameter("action")) {
                    "get_vod_categories" -> MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody(
                            """[{"category_id":"17","category_name":"Action"},
                                {"category_id":"4","category_name":"Komedi"}]""",
                        )
                    "get_vod_streams" -> MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody(SyntheticCatalog.asText(movieCount))
                    else -> MockResponse().setResponseCode(404)
                }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `large vod catalog is parsed from the streaming response`() = runTest {
        val source = PlaylistSource(
            id = "xt",
            name = "Testpanel",
            type = SourceType.XTREAM,
            url = server.url("/").toString(),
            username = "testuser",
            password = "synthetic-pass",
        )

        val catalog = XtreamApi(HttpFetcher()).movies(source)

        assertEquals(listOf("Action", "Komedi"), catalog.categories.map { it.name })
        assertEquals(movieCount, catalog.items.size)
        assertEquals("Testfilm 1", catalog.items.first().name)
        assertEquals("Testfilm $movieCount", catalog.items.last().name)
        assertEquals("Komedi", catalog.items.last().groupTitle)

        // Categories are small and are fetched before the catalog is streamed.
        assertEquals("get_vod_categories", server.takeRequest().requestUrl?.queryParameter("action"))
        val catalogRequest = server.takeRequest()
        assertEquals("get_vod_streams", catalogRequest.requestUrl?.queryParameter("action"))
        assertEquals("testuser", catalogRequest.requestUrl?.queryParameter("username"))
        assertEquals("synthetic-pass", catalogRequest.requestUrl?.queryParameter("password"))
    }
}
