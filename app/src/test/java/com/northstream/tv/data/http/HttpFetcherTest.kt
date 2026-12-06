package com.northstream.tv.data.http

import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The network layer itself (fas 8.2): cancellation, timeouts, and the retry rules.
 *
 * Every test uses MockWebServer, so the behaviour is observed from the provider's side - how many
 * requests arrived, with which method, and how long the client waited between them.
 */
class HttpFetcherTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun url(): String = server.url("/player_api.php?action=get_live_streams").toString()

    private fun fetcher(
        readTimeoutMillis: Long = 5_000,
        callTimeoutMillis: Long = 10_000,
    ): HttpFetcher = HttpFetcher(
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
            .callTimeout(callTimeoutMillis, TimeUnit.MILLISECONDS)
            .build(),
    )

    /** Waits until the provider has received [count] requests, so a test never cancels too early. */
    private suspend fun awaitRequests(count: Int) {
        withTimeout(5_000) {
            while (server.requestCount < count) delay(10)
        }
    }

    @Test
    fun `cancelling the caller aborts the blocked execute before the server answers`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        // The fetch runs in its own launcher and reports through a deferred owned by the test, so
        // the assertion below can only pass once the blocking execute() has actually returned.
        // Awaited on job.await() alone would report cancellation immediately even if the HTTP
        // call kept running, which is exactly the failure this test must catch.
        val finished = CompletableDeferred<Throwable?>()
        val scope = CoroutineScope(Dispatchers.IO)
        val job = scope.launch {
            val outcome = runCatching {
                fetcher(readTimeoutMillis = 30_000, callTimeoutMillis = 60_000).get(url())
            }.exceptionOrNull()
            finished.complete(outcome)
        }
        awaitRequests(1)

        val cancelledAt = System.nanoTime()
        job.cancel()
        val awaited = runCatching { withTimeout(3_000) { finished.await() } }
        val elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cancelledAt)
        val error = awaited.getOrNull()

        assertTrue(
            "the blocked execute() must return at cancellation, not when a timeout expires",
            awaited.isSuccess,
        )
        assertTrue(
            "cancellation must leave the fetch as cancellation, was $error",
            error is CancellationException,
        )
        assertTrue("the HTTP call must be aborted promptly, took $elapsedMillis ms", elapsedMillis < 1_500)
        assertEquals("a cancelled request is never retried", 1, server.requestCount)
    }

    @Test
    fun `cancellation from another thread aborts a call on a single threaded dispatcher`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        // The caller gets exactly one thread, and it is blocked inside execute() for the whole
        // test. If the abort ran on that thread it could never run at all, so this is the test
        // that rules out a deadlock between the cancelled coroutine and its abort handler.
        val singleThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val finished = CompletableDeferred<Throwable?>()
        val job = CoroutineScope(singleThread).launch {
            val outcome = runCatching {
                fetcher(readTimeoutMillis = 30_000, callTimeoutMillis = 60_000).get(url())
            }.exceptionOrNull()
            finished.complete(outcome)
        }
        awaitRequests(1)

        // Cancelled from a thread of its own, not the one the fetch is blocking.
        val cancelledAt = System.nanoTime()
        val cancelling = thread(name = "cancel-from-here") { job.cancel() }
        val awaited = runCatching { withTimeout(3_000) { finished.await() } }
        val elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cancelledAt)
        cancelling.join()
        singleThread.close()
        val error = awaited.getOrNull()

        assertTrue(
            "execute() must return at cancellation even when the caller's dispatcher is blocked",
            awaited.isSuccess,
        )
        assertTrue("the result must be a cancellation, was $error", error is CancellationException)
        assertTrue("the call must be aborted promptly, took $elapsedMillis ms", elapsedMillis < 1_500)
        assertEquals("exactly one HTTP attempt, no retry", 1, server.requestCount)
    }

    @Test
    fun `the whole operation is bounded by a total deadline`() = runBlocking {
        repeat(5) { server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)) }
        val bounded = HttpFetcher(
            OkHttpClient.Builder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .callTimeout(60, TimeUnit.SECONDS)
                .build(),
            operationDeadlineMillis = 1_200,
        )

        val started = System.currentTimeMillis()
        val error = runCatching { bounded.get(url()) }.exceptionOrNull()
        val elapsed = System.currentTimeMillis() - started

        assertTrue("a deadline is a network failure, not cancellation", error is IOException)
        assertFalse("a deadline must not be reported as cancellation", error is CancellationException)
        assertTrue(
            "the operation must stop at its total deadline instead of waiting out each attempt, took $elapsed ms",
            elapsed < 4_000,
        )
        assertTrue("the attempts stay capped", server.requestCount <= NetworkPolicy.MAX_ATTEMPTS)
    }

    @Test
    fun `a caller's own timeout wins over the operation deadline`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        val started = System.currentTimeMillis()
        val error = runCatching {
            withTimeout(300) {
                fetcher(readTimeoutMillis = 30_000, callTimeoutMillis = 60_000).get(url())
            }
        }.exceptionOrNull()
        val elapsed = System.currentTimeMillis() - started

        assertTrue(
            "the caller's timeout must reach the caller as cancellation, was $error",
            error is TimeoutCancellationException,
        )
        assertTrue("the caller's shorter timeout must not be extended, took $elapsed ms", elapsed < 2_000)
        assertEquals("no retry after the caller gave up", 1, server.requestCount)
    }

    @Test
    fun `a transient server error is retried`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setBody("svar"))

        val body = fetcher().get(url())

        assertEquals("svar", body)
        assertEquals("the failed attempts and the successful one", 3, server.requestCount)
    }

    @Test
    fun `a server that keeps failing stops after the configured attempts`() = runBlocking {
        repeat(5) { server.enqueue(MockResponse().setResponseCode(502)) }

        val error = runCatching { fetcher().get(url()) }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
        assertEquals(502, (error as HttpStatusException).statusCode)
        assertEquals("the total number of requests is capped", NetworkPolicy.MAX_ATTEMPTS, server.requestCount)
    }

    @Test
    fun `a permanent 4xx is not retried`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403))

        val error = runCatching { fetcher().get(url()) }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
        assertEquals(403, (error as HttpStatusException).statusCode)
        assertEquals("a client error is final", 1, server.requestCount)
    }

    @Test
    fun `a provider's retry-after is respected`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "1"))
        server.enqueue(MockResponse().setBody("igen"))

        val started = System.currentTimeMillis()
        val body = fetcher().get(url())
        val elapsed = System.currentTimeMillis() - started

        assertEquals("igen", body)
        assertTrue("the provider's Retry-After must be waited out, waited $elapsed ms", elapsed >= 900)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a request that exceeds the call timeout ends with a network error`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        val started = System.currentTimeMillis()
        val error = runCatching { fetcher(readTimeoutMillis = 300, callTimeoutMillis = 300).get(url()) }
            .exceptionOrNull()
        val elapsed = System.currentTimeMillis() - started

        assertTrue("a timeout is a network failure, not cancellation", error is IOException)
        assertFalse("a timeout must not be reported as cancellation", error is CancellationException)
        assertTrue("the call must end quickly, took $elapsed ms", elapsed < 8_000)
        assertTrue("at most the configured attempts", server.requestCount <= NetworkPolicy.MAX_ATTEMPTS)
    }

    @Test
    fun `only GET is retried`() = runBlocking {
        server.enqueue(MockResponse().setBody("x"))
        fetcher().get(url())
        assertEquals("the network layer only performs GET", "GET", server.takeRequest().method)

        val serverError = HttpStatusException(503)
        assertNotNull("a GET is retried", NetworkPolicy.retryDelayMillis("GET", 1, serverError))
        assertNull(
            "a method that is not safe to repeat must never be retried",
            NetworkPolicy.retryDelayMillis("POST", 1, serverError),
        )
        assertNull(
            "the last attempt is not retried",
            NetworkPolicy.retryDelayMillis("GET", NetworkPolicy.MAX_ATTEMPTS, serverError),
        )
        assertNull(
            "a permanent 4xx is never retried",
            NetworkPolicy.retryDelayMillis("GET", 1, HttpStatusException(404)),
        )
        assertNull(
            "an absurd Retry-After is not waited out",
            NetworkPolicy.retryDelayMillis("GET", 1, HttpStatusException(503, 60_000)),
        )
        assertNotNull(
            "a reset connection is a transient failure and is retried",
            NetworkPolicy.retryDelayMillis("GET", 1, IOException("Connection reset")),
        )
        assertNull(
            "an unknown host is a configuration problem, not a flaky line",
            NetworkPolicy.retryDelayMillis("GET", 1, java.net.UnknownHostException("panel.invalid")),
        )
    }

    @Test
    fun `a long stream read stops when the caller is cancelled`() = runBlocking {
        val payload = "x".repeat(400_000)
        server.enqueue(
            MockResponse().setBody(payload).throttleBody(4_096, 100, TimeUnit.MILLISECONDS),
        )

        var bytes = 0L
        val job = async(Dispatchers.IO) {
            fetcher().useStream(url()) { stream ->
                val buffer = ByteArray(4_096)
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    bytes += read
                }
                bytes
            }
        }
        awaitRequests(1)
        delay(300)
        job.cancel()

        val error = runCatching { withTimeout(5_000) { job.await() } }.exceptionOrNull()

        assertTrue("the parse loop must see the cancellation", error is CancellationException)
        assertTrue(
            "the whole body must not be read after cancellation ($bytes of ${payload.length})",
            bytes < payload.length,
        )
        assertEquals("a cancelled stream is not retried", 1, server.requestCount)
    }
}
