package com.northstream.tv.data.http

import java.io.IOException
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
        require(url.isNotBlank()) { "Tom URL" }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Servern svarade HTTP ${response.code}")
            }
            response.body?.string().orEmpty()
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
