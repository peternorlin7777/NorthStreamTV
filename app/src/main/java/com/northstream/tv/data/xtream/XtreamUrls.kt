package com.northstream.tv.data.xtream

import java.net.URLEncoder
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Builds every URL used against an Xtream Codes compatible server.
 * Kept dependency-free (apart from OkHttp's URL builder) so it is easy to unit test.
 */
object XtreamUrls {

    fun normalizeHost(raw: String): String {
        var host = raw.trim().trimEnd('/')
        if (host.isEmpty()) return host
        if (!host.startsWith("http://", ignoreCase = true) &&
            !host.startsWith("https://", ignoreCase = true)
        ) {
            host = "http://$host"
        }
        return host
    }

    /** `player_api.php` endpoint. `action` is e.g. `get_live_categories` or `get_live_streams`. */
    fun apiUrl(
        host: String,
        username: String,
        password: String,
        action: String? = null,
    ): String {
        val builder = "${normalizeHost(host)}/player_api.php".toHttpUrl().newBuilder()
            .addQueryParameter("username", username)
            .addQueryParameter("password", password)
        if (action != null) {
            builder.addQueryParameter("action", action)
        }
        return builder.build().toString()
    }

    fun liveStreamUrl(
        host: String,
        username: String,
        password: String,
        streamId: String,
        extension: String = "m3u8",
    ): String = streamUrl(host, "live", username, password, streamId, extension)

    fun movieStreamUrl(
        host: String,
        username: String,
        password: String,
        streamId: String,
        extension: String = "mp4",
    ): String = streamUrl(host, "movie", username, password, streamId, extension)

    fun seriesStreamUrl(
        host: String,
        username: String,
        password: String,
        episodeId: String,
        extension: String = "mp4",
    ): String = streamUrl(host, "series", username, password, episodeId, extension)

    private fun streamUrl(
        host: String,
        section: String,
        username: String,
        password: String,
        id: String,
        extension: String,
    ): String {
        val cleanExtension = extension.trim().trimStart('.').ifEmpty { "m3u8" }
        return buildString {
            append(normalizeHost(host))
            append('/').append(section)
            append('/').append(encode(username))
            append('/').append(encode(password))
            append('/').append(encode(id))
            append('.').append(cleanExtension)
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
