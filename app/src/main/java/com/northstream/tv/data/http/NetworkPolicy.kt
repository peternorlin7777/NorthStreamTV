package com.northstream.tv.data.http

import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.random.Random

/**
 * Every timeout and retry limit the app uses for a network request, in one place.
 *
 * The numbers are chosen for an IPTV panel, not for a well-behaved REST API:
 *
 * - **Connect 15 s.** A panel on a home connection is reachable in well under a second; a server
 *   that needs more than 15 s to accept a TCP connection is down, and a viewer would rather see
 *   the error than a spinner. (The previous value was 20 s.)
 * - **Read 30 s.** Plenty for a slow panel to send the first byte of a catalogue, while a stalled
 *   socket still fails within a time the UI can show. This is the gap between two reads, not the
 *   download as a whole.
 * - **Whole call 180 s per attempt.** The only guard against a server that keeps dribbling bytes
 *   (or holds the connection open) forever - the old code had none. 3 minutes is generous enough
 *   for a multi-megabyte movie catalogue on a slow line, and still bounded.
 * - **Total operation 240 s.** The 180 s above applies to one attempt, and three attempts plus
 *   backoff would otherwise reach roughly nine minutes. 240 s covers one slow, full download and
 *   leaves room for a retry or two; a retry that does not fit in the remaining budget is not made.
 *
 * Retries exist for GET only. The network stack performs no other method (see [HttpFetcher]), so
 * a retry can never repeat something that changes state on the provider.
 */
object NetworkPolicy {

    const val CONNECT_TIMEOUT_SECONDS: Long = 15L
    const val READ_TIMEOUT_SECONDS: Long = 30L

    /** Timeout for one HTTP attempt. */
    const val CALL_TIMEOUT_SECONDS: Long = 180L
    const val CALL_TIMEOUT_MILLIS: Long = CALL_TIMEOUT_SECONDS * 1_000L

    /**
     * The most one operation may take, every attempt and every backoff included. Each attempt is
     * clamped to what is left, so the total can never exceed this by more than scheduling noise.
     */
    const val OPERATION_DEADLINE_MILLIS: Long = 240_000L

    /** Total attempts for one GET: the first try plus at most two retries. */
    const val MAX_ATTEMPTS: Int = 3

    const val BASE_RETRY_DELAY_MS: Long = 400L

    /**
     * Never wait longer than this between attempts. A provider that asks for more (through
     * `Retry-After`) is not retried at all rather than keeping the viewer waiting.
     */
    const val MAX_RETRY_DELAY_MS: Long = 10_000L

    /** ±20 %, so a provider coming back does not meet every box at the same instant. */
    const val JITTER_FRACTION: Double = 0.2

    private const val GET = "GET"

    /** 408, 429 and the 5xx codes that mean "try again", never 501/505 (a broken endpoint). */
    private val RETRYABLE_STATUS = setOf(408, 429, 500, 502, 503, 504)

    /**
     * How long to wait before the next attempt, or null when [failure] must not be retried.
     *
     * @param method the HTTP method of the request; anything but GET returns null.
     * @param attempt the 1-based number of the attempt that just failed.
     */
    fun retryDelayMillis(
        method: String,
        attempt: Int,
        failure: IOException,
        random: Random = Random.Default,
    ): Long? {
        if (method != GET) return null
        if (attempt >= MAX_ATTEMPTS) return null

        val status = failure as? HttpStatusException
        if (status != null) {
            if (status.statusCode !in RETRYABLE_STATUS) return null
            val retryAfter = status.retryAfterMillis
            if (retryAfter != null) {
                return retryAfter.takeIf { it in 0..MAX_RETRY_DELAY_MS }
            }
            return backoffMillis(attempt, random)
        }

        if (!failure.isTransientNetworkFailure()) return null
        return backoffMillis(attempt, random)
    }

    /**
     * Whether the failure is worth another attempt.
     *
     * A name that cannot be resolved and a failed TLS handshake are configuration or certificate
     * problems: retrying only delays the error the viewer has to fix anyway. Timeouts, resets and
     * refused connections are what a flaky line looks like, so those are retried.
     */
    private fun IOException.isTransientNetworkFailure(): Boolean = when (this) {
        is UnknownHostException, is SSLException -> false
        is SocketTimeoutException, is InterruptedIOException -> true
        else -> true
    }

    /** 400 ms, 800 ms, 1.6 s … with ±20 % jitter. */
    fun backoffMillis(attempt: Int, random: Random = Random.Default): Long {
        val base = BASE_RETRY_DELAY_MS shl (attempt - 1).coerceIn(0, 8)
        val jitter = (base * JITTER_FRACTION).toLong()
        return if (jitter <= 0L) base else base - jitter + random.nextLong(2 * jitter + 1)
    }
}
