package com.northstream.tv.data.xtream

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
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Dedicated Xtream Codes API client.
 *
 * Only documented panel endpoints are called, and every failure is translated into a
 * [XtreamException] with a message that is safe to show in the UI. No URL, username or
 * password is ever logged or included in those messages.
 */
class XtreamApi(private val http: HttpFetcher) {

    suspend fun accountInfo(source: PlaylistSource): XtreamAccount {
        val body = call(source, action = null)
        return XtreamParser.parseAccount(body)
    }

    suspend fun live(source: PlaylistSource): Playlist = coroutineScope {
        val categoriesDeferred = async { call(source, "get_live_categories") }
        val streamsDeferred = async { call(source, "get_live_streams") }

        val categories = XtreamParser.parseCategories(categoriesDeferred.await(), StreamKind.LIVE)
        val channels = XtreamParser.parseLiveStreams(streamsDeferred.await(), source, categories)
        Playlist(sourceId = source.id, categories = categories, channels = channels)
    }

    suspend fun movies(source: PlaylistSource): Catalog<Movie> = coroutineScope {
        val categoriesDeferred = async { call(source, "get_vod_categories") }
        val moviesDeferred = async { call(source, "get_vod_streams") }

        val categories = XtreamParser.parseCategories(categoriesDeferred.await(), StreamKind.MOVIE)
        val movies = XtreamParser.parseMovies(moviesDeferred.await(), source, categories)
        Catalog(categories, movies)
    }

    suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> = coroutineScope {
        val categoriesDeferred = async { call(source, "get_series_categories") }
        val seriesDeferred = async { call(source, "get_series") }

        val categories = XtreamParser.parseCategories(categoriesDeferred.await(), StreamKind.SERIES)
        val items = XtreamParser.parseSeries(seriesDeferred.await(), source, categories)
        Catalog(categories, items)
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

    // ------------------------------------------------------------------ HTTP

    private suspend fun call(
        source: PlaylistSource,
        action: String?,
        parameters: Map<String, String> = emptyMap(),
    ): String {
        val username = source.username?.trim().orEmpty()
        val password = source.password.orEmpty()
        require(username.isNotEmpty()) { "Användarnamn saknas i profilen." }
        require(password.isNotEmpty()) {
            "Lösenord saknas i profilen. Redigera profilen och ange lösenordet igen."
        }

        val url = XtreamUrls.apiUrl(
            host = source.url,
            username = username,
            password = password,
            action = action,
            parameters = parameters,
        )

        return try {
            http.get(url)
        } catch (timeout: SocketTimeoutException) {
            throw XtreamException(
                "Servern svarade inte i tid (tidsgränsen överskreds). Kontrollera nätverket.",
                timeout,
            )
        } catch (timeout: InterruptedIOException) {
            throw XtreamException(
                "Servern svarade inte i tid (tidsgränsen överskreds). Kontrollera nätverket.",
                timeout,
            )
        } catch (unknownHost: UnknownHostException) {
            throw XtreamException(
                "Kunde inte hitta Xtream-servern. Kontrollera serveradressen och internetanslutningen.",
                unknownHost,
            )
        } catch (ssl: SSLException) {
            throw XtreamException(
                "Säker anslutning (TLS) misslyckades. Prova http:// om servern inte stöder https://.",
                ssl,
            )
        } catch (api: XtreamException) {
            throw api
        } catch (io: IOException) {
            throw XtreamException(
                "Kunde inte hämta ${label(action)}: ${io.message ?: "nätverksfel"}",
                io,
            )
        }
    }

    private fun label(action: String?): String = when (action) {
        null -> "kontoinformation"
        "get_live_categories", "get_live_streams" -> "livekanaler"
        "get_vod_categories", "get_vod_streams" -> "filmer"
        "get_series_categories", "get_series", "get_series_info" -> "serier"
        "get_short_epg", "get_simple_data_table" -> "programinformation"
        else -> "Xtream-data"
    }
}
