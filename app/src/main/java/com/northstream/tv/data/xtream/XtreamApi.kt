package com.northstream.tv.data.xtream

import androidx.annotation.StringRes
import com.northstream.tv.R
import com.northstream.tv.core.UserFacingError
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.StreamKind
import com.northstream.tv.data.model.XtreamAccount
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Dedicated Xtream Codes API client.
 *
 * Only documented panel endpoints are called, and every failure is translated into a
 * [XtreamException] with a message that is safe to show in the UI. No URL, username or
 * password is ever logged or included in those messages.
 */
class XtreamApi(
    private val http: HttpFetcher,
    private val guide: XtreamGuide = XtreamGuide(http),
) {

    suspend fun accountInfo(source: PlaylistSource): XtreamAccount {
        val body = call(source, action = null)
        return XtreamParser.parseAccount(body)
    }

    /**
     * Live channel list.
     *
     * The small category answer is fetched first and the channel list is then mapped straight
     * from the response stream, for the same reason as [movies]: a large account publishes tens
     * of thousands of channels, and holding the whole body plus a JSON tree at once is what runs
     * a low-memory TV box out of memory.
     */
    suspend fun live(source: PlaylistSource): Playlist {
        val categories = XtreamParser.parseCategories(
            call(source, "get_live_categories"),
            StreamKind.LIVE,
        )
        val channels = callStream(source, "get_live_streams") { input ->
            XtreamParser.parseLiveStreams(input, source, categories)
        }
        return Playlist(sourceId = source.id, categories = categories, channels = channels)
    }

    /**
     * Movie catalog.
     *
     * The small category answer is fetched first; the movie list is then parsed directly from
     * the response stream so a large catalog never exists as a String plus a JSON tree. The two
     * requests are deliberately not started together: on a device whose heap only fits the
     * finished catalog, holding both responses at the same time is what tips it over.
     */
    suspend fun movies(source: PlaylistSource): Catalog<Movie> {
        val categories = XtreamParser.parseCategories(
            call(source, "get_vod_categories"),
            StreamKind.MOVIE,
        )
        val movies = callStream(source, "get_vod_streams") { input ->
            XtreamParser.parseMovies(input, source, categories)
        }
        return Catalog(categories, movies)
    }

    /**
     * Series catalogue. Parsed from the response stream like [movies] and [live], so only the
     * finished list is kept in memory.
     */
    suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> {
        val categories = XtreamParser.parseCategories(
            call(source, "get_series_categories"),
            StreamKind.SERIES,
        )
        val items = callStream(source, "get_series") { input ->
            XtreamParser.parseSeries(input, source, categories)
        }
        return Catalog(categories, items)
    }

    suspend fun seriesDetail(
        source: PlaylistSource,
        seriesId: String,
        fallbackName: String = "",
    ): SeriesDetail {
        val body = call(source, "get_series_info", parameters = mapOf("series_id" to seriesId))
        return XtreamParser.parseSeriesDetail(body, source, seriesId, fallbackName)
    }

    /**
     * Programme information for one channel.
     *
     * `get_short_epg` is tried first; when a panel does not implement it (HTTP error or empty
     * answer) the documented `get_simple_data_table` fallback is used. An empty result means
     * "this provider has no EPG for the channel", which the UI shows as an empty state instead
     * of an error.
     */
    suspend fun epg(source: PlaylistSource, channelId: String, limit: Int = 12): List<EpgEntry> {
        val short = try {
            XtreamParser.parseEpg(
                call(
                    source,
                    "get_short_epg",
                    parameters = mapOf("stream_id" to channelId, "limit" to limit.toString()),
                ),
                channelId,
            )
        } catch (_: XtreamException) {
            emptyList()
        }
        if (short.isNotEmpty()) return short

        return try {
            XtreamParser.parseEpg(
                call(source, "get_simple_data_table", parameters = mapOf("stream_id" to channelId)),
                channelId,
            )
        } catch (_: XtreamException) {
            emptyList()
        }
    }

    /**
     * Bulk programme guide (XMLTV). One request covers all channels of the account.
     *
     * @see XtreamGuide for caching and the fallback behaviour when a panel has no XMLTV data.
     */
    suspend fun guide(
        source: PlaylistSource,
        channels: List<Channel>,
        windowStartMillis: Long,
        windowEndMillis: Long,
        force: Boolean = false,
    ) = guide.guide(source, channels, windowStartMillis, windowEndMillis, force)

    // ------------------------------------------------------------------ HTTP

    private suspend fun call(
        source: PlaylistSource,
        action: String?,
        parameters: Map<String, String> = emptyMap(),
    ): String {
        val url = apiUrl(source, action, parameters)
        return withErrorMapping(action) { http.get(url) }
    }

    /**
     * Same as [call], but hands the response body to [block] as a stream so large answers are
     * never buffered whole. [OutOfMemoryError] is not translated here: the caller must be able
     * to tell a real memory problem apart from invalid JSON.
     */
    private suspend fun <T> callStream(
        source: PlaylistSource,
        action: String,
        block: (InputStream) -> T,
    ): T {
        val url = apiUrl(source, action, emptyMap())
        return withErrorMapping(action) { http.useStream(url, block) }
    }

    private fun apiUrl(
        source: PlaylistSource,
        action: String?,
        parameters: Map<String, String>,
    ): String {
        val username = source.username?.trim().orEmpty()
        val password = source.password.orEmpty()
        if (username.isEmpty()) {
            throw MissingCredentialsException(UserMessage(R.string.error_missing_username))
        }
        if (password.isEmpty()) {
            throw MissingCredentialsException(UserMessage(R.string.error_missing_password))
        }

        return XtreamUrls.apiUrl(
            host = source.url,
            username = username,
            password = password,
            action = action,
            parameters = parameters,
        )
    }

    private suspend fun <T> withErrorMapping(action: String?, block: suspend () -> T): T = try {
        block()
    } catch (timeout: SocketTimeoutException) {
        throw XtreamException(UserMessage(R.string.error_timeout), timeout)
    } catch (timeout: InterruptedIOException) {
        throw XtreamException(UserMessage(R.string.error_timeout), timeout)
    } catch (unknownHost: UnknownHostException) {
        throw XtreamException(UserMessage(R.string.error_unknown_host), unknownHost)
    } catch (ssl: SSLException) {
        throw XtreamException(UserMessage(R.string.error_tls), ssl)
    } catch (api: XtreamException) {
        throw api
    } catch (io: IOException) {
        // HTTP status and empty-body failures already carry a localisable explanation.
        val friendly = (io as? UserFacingError)?.userMessage
        if (friendly != null) throw XtreamException(friendly, io)
        throw XtreamException(
            UserMessage(
                R.string.error_fetch_action,
                listOf(UserMessage(actionLabelRes(action)), UserMessage(R.string.error_network)),
            ),
            io,
            detail = "Xtream request failed (${action ?: "account"}): ${io.message}",
        )
    }

    private fun actionLabelRes(action: String?): Int = when (action) {
        null -> R.string.data_account_info
        "get_live_categories", "get_live_streams" -> R.string.data_live_channels
        "get_vod_categories", "get_vod_streams" -> R.string.data_movies
        "get_series_categories", "get_series", "get_series_info" -> R.string.data_series
        "get_short_epg", "get_simple_data_table" -> R.string.data_epg
        else -> R.string.data_xtream
    }
}
