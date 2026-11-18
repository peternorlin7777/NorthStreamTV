package com.northstream.tv.data.http

import com.northstream.tv.R
import com.northstream.tv.core.UserFacingError
import com.northstream.tv.core.UserMessage
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Fetches playlist/API text over HTTP(S) with sane timeouts. */
class HttpFetcher(
    private val client: OkHttpClient = defaultClient(),
) {
    suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        open(url).use { body -> body.string() }
    }

    /**
     * Streams a response body into [block] without turning it into a `String`.
     *
     * Used by the movie catalog: `get_vod_streams` can be tens of megabytes, and keeping that as
     * one string (or several copies of it) is what makes cheap TV boxes run out of memory.
     * The body is only valid inside [block]; it is closed afterwards, also on failure.
     */
    suspend fun <T> useStream(url: String, block: (InputStream) -> T): T = withContext(Dispatchers.IO) {
        open(url).use { body -> body.byteStream().use(block) }
    }

    private fun open(url: String): okhttp3.ResponseBody {
        require(url.isNotBlank()) { "Blank URL" }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            response.close()
            throw HttpStatusException(response.code)
        }
        return response.body ?: run {
            response.close()
            throw EmptyResponseException()
        }
    }

    companion object {
        const val USER_AGENT = "NorthStreamTV/1.0 (Android TV)"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}

/** The server answered with a non-success HTTP status. Carries the localisable explanation. */
class HttpStatusException(val statusCode: Int) :
    IOException("HTTP $statusCode"), UserFacingError {
    override val userMessage = UserMessage(R.string.error_http_status, listOf(statusCode))
}

/** The server answered without a body. */
class EmptyResponseException : IOException("Empty HTTP response body"), UserFacingError {
    override val userMessage = UserMessage(R.string.error_empty_response)
}
