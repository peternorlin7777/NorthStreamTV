package com.northstream.tv.data.xtream

import com.northstream.tv.data.CachedContentRepository
import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.local.CatalogCache
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Cancellation through the whole chain (fas 8.2): UI -> repository -> cache -> API -> HTTP.
 *
 * A viewer who zaps away, closes the library or switches profile in the middle of a catalogue
 * download must not leave a parse running, and must not leave a half written catalog on disk.
 */
class XtreamCancellationTest {

    private lateinit var server: MockWebServer
    private lateinit var root: File

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action")
                return if (action == "get_live_categories") {
                    MockResponse().setHeader("Content-Type", "application/json").setBody("[]")
                } else {
                    // A catalogue that would take minutes at this rate, like a big account's.
                    MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody(catalogue(20_000))
                        .throttleBody(4_096, 100, TimeUnit.MILLISECONDS)
                }
            }
        }
        server.start()
        root = Files.createTempDirectory("northstream-cancel").toFile()
    }

    @After
    fun tearDown() {
        server.shutdown()
        root.deleteRecursively()
    }

    private fun source(): PlaylistSource = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = server.url("/").toString(),
        username = "testuser",
        password = "synthetic-pass",
    )

    private fun repository(): CachedContentRepository {
        val client = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        return CachedContentRepository(
            delegate = XtreamRepository(XtreamApi(HttpFetcher(client))),
            cache = CatalogCache(root),
        )
    }

    private suspend fun awaitRequests(count: Int) {
        withTimeout(5_000) {
            while (server.requestCount < count) delay(10)
        }
    }

    /** 20 000 objects, so the answer is far larger than a test ever reads to the end. */
    private fun catalogue(count: Int): String = buildString {
        append('[')
        repeat(count) { index ->
            if (index > 0) append(',')
            append("{\"stream_id\":${index + 1},\"name\":\"Kanal ${index + 1}\",")
            append("\"stream_icon\":\"\",\"category_id\":\"1\",\"num\":${index + 1}}")
        }
        append(']')
    }

    @Test
    fun `a cancelled catalogue fetch is reported as cancellation and writes no cache`() = runBlocking {
        val job = async(Dispatchers.IO) { repository().live(source()) }
        awaitRequests(2)
        delay(300)
        job.cancel()

        val error = runCatching { withTimeout(10_000) { job.await() } }.exceptionOrNull()

        assertTrue(
            "the cancellation must reach the caller instead of becoming a provider error, was $error",
            error is CancellationException,
        )
        assertFalse(
            "an aborted fetch may not leave a catalog on disk",
            File(root, "xt/live.tsv").exists(),
        )
        assertFalse("nor a half written temp file", File(root, "xt/live.tsv.tmp").exists())
        assertFalse("nor a download moment", File(root, "xt/live.stamp").exists())
        assertTrue(
            "the catalogue must not have been downloaded to the end",
            server.requestCount <= 2,
        )
    }
}
