package com.northstream.tv.data.xtream

import java.net.URLEncoder
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Builds every URL used against an Xtream Codes compatible server.
 * Kept dependency-free (apart from OkHttp's URL builder) so it is easy to unit test.
 */
object XtreamUrls {

    /** Adds `http://` when the user omitted the scheme and strips trailing slashes. */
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

    /**
     * Validates and canonicalises a user supplied server address.
     *
     * Accepts `panel.example:8080`, `http://panel.example:8080/` and even a pasted
     * `…/player_api.php?username=…` URL (credentials in it are dropped, the user types them
     * separately). Returns `null` for anything that is not a plain http(s) base URL, so the
     * login form can show a precise error instead of failing later with a socket error.
     */
    fun normalizeServer(raw: String): String? {
        val candidate = normalizeHost(raw)
        if (candidate.isEmpty()) return null
        val parsed = candidate.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "http" && parsed.scheme != "https") return null

        val path = parsed.encodedPath.trimEnd('/')
        if (path.isNotEmpty() && !path.equals("/player_api.php", ignoreCase = true)) return null

        return parsed.newBuilder()
            .encodedPath("/")
            .query(null)
            .fragment(null)
            .build()
            .toString()
            .trimEnd('/')
    }

    /**
     * `player_api.php` endpoint. `action` is e.g. `get_live_categories`, `get_vod_streams`,
     * `get_series_info` or `get_short_epg`; `parameters` holds the action's own arguments.
     */
    fun apiUrl(
        host: String,
        username: String,
        password: String,
        action: String? = null,
        parameters: Map<String, String> = emptyMap(),
    ): String {
        val builder = "${normalizeHost(host)}/player_api.php".toHttpUrl().newBuilder()
            .addQueryParameter("username", username)
            .addQueryParameter("password", password)
        if (action != null) {
            builder.addQueryParameter("action", action)
        }
        parameters.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return builder.build().toString()
    }

    /**
     * Bulk programme guide for the whole account: `{server}/xmltv.php?username=…&password=…`.
     * This is the documented Xtream XMLTV endpoint, so the guide does not need one request per
     * channel.
     */
    fun xmltvUrl(host: String, username: String, password: String): String =
        "${normalizeHost(host)}/xmltv.php".toHttpUrl().newBuilder()
            .addQueryParameter("username", username)
            .addQueryParameter("password", password)
            .build()
            .toString()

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

    /** Base stream URL without an extension: `http://host/live/user/pass/123`. */
    fun streamBaseUrl(
        host: String,
        username: String,
        password: String,
        section: String,
        streamId: String,
    ): String = streamUrl(host, section, username, password, streamId, extension = "")

    private fun streamUrl(
        host: String,
        section: String,
        username: String,
        password: String,
        id: String,
        extension: String,
    ): String {
        val cleanExtension = extension.trim().trimStart('.')
        return buildString {
            append(normalizeHost(host))
            append('/').append(section)
            append('/').append(encode(username))
            append('/').append(encode(password))
            append('/').append(encode(id))
            if (cleanExtension.isNotEmpty()) append('.').append(cleanExtension)
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
