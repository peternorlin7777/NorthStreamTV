package com.northstream.tv.data.http

import com.northstream.tv.R
import com.northstream.tv.core.UserFacingError
import com.northstream.tv.core.UserMessage
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody

/**
 * Fetches playlist and API text over HTTP(S).
 *
 * Two rules shape this class:
 *
 * 1. **A cancelled caller cancels the request.** OkHttp's blocking `execute()` cannot be
 *    interrupted, so the call is cancelled the instant the coroutine that started it is cancelled -
 *    also while the panel has not answered yet. The cancellation then leaves this class as
 *    [CancellationException], never as a network error, so the UI does not show "the provider is
 *    down" for something the viewer caused by zapping or leaving the screen, and the catalog cache
 *    does not fall back to an old copy instead of letting the cancellation through.
 * 2. **Only GET is used, and only GET is retried.** A retry needs a safe request, and this client
 *    performs no other method. Retries live here and nowhere else, so the number of HTTP calls
 *    stays bounded (see [NetworkPolicy]), and the whole operation - every attempt and every
 *    backoff included - ends at a single total deadline.
 *
 * The response body is always closed, also when the caller is cancelled mid-stream.
 */
class HttpFetcher(
    private val client: OkHttpClient = defaultClient(),
    /**
     * Budget for one whole operation, retries included. Tests pass a small value to observe the
     * ceiling without waiting minutes; production uses [NetworkPolicy.OPERATION_DEADLINE_MILLIS].
     */
    private val operationDeadlineMillis: Long = NetworkPolicy.OPERATION_DEADLINE_MILLIS,
) {

    suspend fun get(url: String): String = fetch(url) { body -> body.string() }

    /**
     * Streams a response body into [block] without turning it into a `String`.
     *
     * Used by the movie catalog: `get_vod_streams` can be tens of megabytes, and keeping that as
     * one string (or several copies of it) is what makes cheap TV boxes run out of memory.
     * The body is only valid inside [block]; it is closed afterwards, also on failure.
     *
     * The stream handed to [block] checks the coroutine on every read, so a long parse stops as
     * soon as the caller is gone instead of reading (and parsing) a catalogue nobody will use.
     */
    suspend fun <T> useStream(url: String, block: (InputStream) -> T): T {
        val context = currentCoroutineContext()
        return fetch(url) { body ->
            body.byteStream().use { stream -> block(CancelCheckingInputStream(stream, context)) }
        }
    }

    private suspend fun <T> fetch(url: String, consume: (ResponseBody) -> T): T =
        withContext(Dispatchers.IO) {
            require(url.isNotBlank()) { "Blank URL" }
            val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(operationDeadlineMillis)
            runAttempts(url, consume, deadlineNanos)
        }

    /**
     * Runs the attempts until one succeeds or the operation's total deadline is reached.
     *
     * The call timeout in [NetworkPolicy] applies to a single attempt. A slow panel plus two
     * retries could otherwise keep one fetch alive for far longer, so each attempt is given only
     * the time that is left and a retry that would not fit inside the budget is not made at all.
     */
    private suspend fun <T> runAttempts(
        url: String,
        consume: (ResponseBody) -> T,
        deadlineNanos: Long,
    ): T {
        var attempt = 0
        var lastError: IOException? = null
        while (true) {
            attempt++
            val remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
            if (remainingMillis <= 0L) throw lastError ?: SocketTimeoutException(DEADLINE_MESSAGE)
            val attemptMillis = minOf(remainingMillis, NetworkPolicy.CALL_TIMEOUT_MILLIS)
            try {
                return execute(url, consume, attemptMillis)
            } catch (cancelled: CancellationException) {
                // Cancellation is not a network failure and must never be turned into one.
                throw cancelled
            } catch (error: IOException) {
                // A cancelled coroutine can surface as a failed call; report it as cancellation.
                currentCoroutineContext().ensureActive()
                lastError = error
                val waitMillis = NetworkPolicy.retryDelayMillis(GET, attempt, error) ?: throw error
                val leftMillis = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
                if (waitMillis >= leftMillis) throw error
                delay(waitMillis)
            }
        }
    }

    private suspend fun <T> execute(
        url: String,
        consume: (ResponseBody) -> T,
        timeoutMillis: Long,
    ): T = coroutineScope {
        val call = client.newCall(
            Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", USER_AGENT)
                .header("Accept", "*/*")
                .build(),
        )

        // execute() blocks a thread and cannot be interrupted. This child only waits to be
        // cancelled: the moment this coroutine is cancelled the child is cancelled too, and its
        // finally block aborts the HTTP call right then - instead of after a read timeout.
        val abortOnCancellation = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                // cancel() is thread-safe and harmless once the call has finished.
                call.cancel()
            }
        }

        try {
            // The per-attempt timeout, clamped to what is left of the operation's deadline.
            call.timeout().timeout(timeoutMillis, TimeUnit.MILLISECONDS)
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw HttpStatusException(response.code, retryAfterMillis(response))
                }
                val body = response.body ?: throw EmptyResponseException()
                return@use body.use(consume)
            }
        } catch (error: IOException) {
            currentCoroutineContext().ensureActive()
            throw error
        } finally {
            abortOnCancellation.cancel()
        }
    }

    /** `Retry-After` in milliseconds, either as seconds or as an HTTP date. */
    private fun retryAfterMillis(response: Response): Long? {
        val raw = response.header("Retry-After")?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { seconds -> return (seconds * 1000L).coerceAtLeast(0L) }
        return runCatching {
            val format = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
            val at = format.parse(raw) ?: return null
            (at.time - System.currentTimeMillis()).coerceAtLeast(0L)
        }.getOrNull()
    }

    companion object {
        const val USER_AGENT = "NorthStreamTV/1.0 (Android TV)"

        private const val GET = "GET"

        private const val DEADLINE_MESSAGE = "HTTP operation deadline exceeded"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(NetworkPolicy.CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(NetworkPolicy.READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(NetworkPolicy.CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}

/**
 * Checks the coroutine before every read.
 *
 * Parsing a large catalogue is a tight loop over an [InputStream]; without this the loop would
 * only notice a cancelled caller on its next suspension point, which may be megabytes later.
 */
private class CancelCheckingInputStream(
    private val delegate: InputStream,
    private val context: CoroutineContext,
) : InputStream() {

    override fun read(): Int {
        context.ensureActive()
        return delegate.read()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        context.ensureActive()
        return delegate.read(buffer, offset, length)
    }

    override fun available(): Int = delegate.available()

    override fun close() = delegate.close()

    override fun skip(count: Long): Long = delegate.skip(count)

    override fun markSupported(): Boolean = false
}

/** The server answered with a non-success HTTP status. Carries the localisable explanation. */
class HttpStatusException(
    val statusCode: Int,
    /** `Retry-After` from the provider, in milliseconds, when it sent one. */
    val retryAfterMillis: Long? = null,
) : IOException("HTTP $statusCode"), UserFacingError {
    override val userMessage = UserMessage(R.string.error_http_status, listOf(statusCode))
}

/** The server answered without a body. */
class EmptyResponseException : IOException("Empty HTTP response body"), UserFacingError {
    override val userMessage = UserMessage(R.string.error_empty_response)
}
