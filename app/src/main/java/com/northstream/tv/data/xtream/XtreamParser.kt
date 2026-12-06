package com.northstream.tv.data.xtream

import com.northstream.tv.R
import com.northstream.tv.core.UserFacingError
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Episode
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.Season
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.StreamKind
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.data.xtream.XtreamJson.array
import com.northstream.tv.data.xtream.XtreamJson.bool
import com.northstream.tv.data.xtream.XtreamJson.int
import com.northstream.tv.data.xtream.XtreamJson.long
import com.northstream.tv.data.xtream.XtreamJson.obj
import com.northstream.tv.data.xtream.XtreamJson.strings
import com.northstream.tv.data.xtream.XtreamJson.text
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * Friendly error for anything Xtream-specific (bad credentials, unexpected payload).
 *
 * [userMessage] is localised only where it is shown; [message] stays a technical, English detail
 * for logs and cause chains, so no viewer-facing sentence is baked into the data layer.
 */
class XtreamException(
    override val userMessage: UserMessage,
    cause: Throwable? = null,
    detail: String? = null,
) : IOException(detail ?: "Xtream request failed", cause), UserFacingError

/** A saved profile is missing credentials, so no request can be built. */
class MissingCredentialsException(
    override val userMessage: UserMessage,
) : IllegalArgumentException("Missing credentials"), UserFacingError

/**
 * Pure JSON → domain mapping for every Xtream endpoint the app uses.
 *
 * Only the actions documented for Xtream-compatible panels are used:
 * `player_api.php` (account info), `get_live_categories`, `get_live_streams`,
 * `get_vod_categories`, `get_vod_streams`, `get_series_categories`, `get_series`,
 * `get_series_info`, `get_short_epg` and `get_simple_data_table`.
 */
object XtreamParser {

    private const val XTREAM_DATE_PATTERN = "yyyy-MM-dd HH:mm:ss"

    // ---------------------------------------------------------------- account

    fun parseAccount(body: String): XtreamAccount {
        val root = XtreamJson.objectOf(body, R.string.data_account_info)
        val user = root.obj("user_info")
            ?: throw XtreamException(UserMessage(R.string.error_no_account_info))

        val authenticated = user.bool("auth") ?: true
        if (!authenticated) {
            throw XtreamException(UserMessage(R.string.error_login_failed))
        }

        val status = user.text("status").orEmpty()
        val server = root.obj("server_info")
        val expiresAt = user.long("exp_date")?.takeIf { it > 0 }?.times(1000)

        return XtreamAccount(
            username = user.text("username").orEmpty(),
            status = status,
            isActive = status.isBlank() || status.equals("Active", ignoreCase = true),
            isTrial = user.bool("is_trial") ?: false,
            expiresAtMillis = expiresAt,
            maxConnections = user.int("max_connections"),
            activeConnections = user.int("active_cons"),
            allowedOutputFormats = user.strings("allowed_output_formats").map { it.lowercase() },
            serverUrl = server?.text("url"),
            serverProtocol = server?.text("server_protocol"),
            timezone = server?.text("timezone"),
            serverNowMillis = server?.long("timestamp_now")?.takeIf { it > 0 }?.times(1000),
        )
    }

    // ------------------------------------------------------------- categories

    fun parseCategories(body: String, kind: StreamKind = StreamKind.LIVE): List<Category> {
        val items = XtreamJson.array(body, R.string.data_categories)
        return items.mapIndexedNotNull { index, element ->
            val dto = element as? JsonObject ?: return@mapIndexedNotNull null
            val name = dto.text("category_name") ?: return@mapIndexedNotNull null
            val id = dto.text("category_id") ?: "category_${index + 1}"
            Category(id = id, name = name, kind = kind)
        }
    }

    // ------------------------------------------------------------ live streams

    fun parseLiveStreams(
        body: String,
        source: PlaylistSource,
        categories: List<Category>,
    ): List<Channel> {
        val items = XtreamJson.array(body, R.string.data_live_channels)
        val categoryNames = categories.associate { it.id to it.name }

        return items.mapIndexedNotNull { index, element ->
            (element as? JsonObject)?.let { dto -> channel(dto, index, source, categoryNames) }
        }
    }

    /**
     * Maps `get_live_streams` straight from the HTTP response stream.
     *
     * A large account can publish tens of thousands of channels. Reading that answer into a
     * `String` and then into a full [JsonElement] tree costs several times the payload in heap,
     * and the peak is what a low-memory TV box cannot survive. Only the finished [Channel] list
     * is retained here, exactly like [parseMovies].
     */
    fun parseLiveStreams(
        input: InputStream,
        source: PlaylistSource,
        categories: List<Category>,
    ): List<Channel> {
        val categoryNames = categories.associate { it.id to it.name }
        val channels = ArrayList<Channel>()
        var index = 0

        XtreamJson.objectSequence(input, R.string.data_live_channels).forEach { dto ->
            channel(dto, index, source, categoryNames)?.let(channels::add)
            index++
        }
        return channels
    }

    private fun channel(
        dto: JsonObject,
        index: Int,
        source: PlaylistSource,
        categoryNames: Map<String, String>,
    ): Channel? {
        val streamId = dto.text("stream_id")?.trim().orEmpty()
        if (streamId.isEmpty()) return null

        return Channel(
            id = "${source.id}_$streamId",
            // A provider without a name still has an id; show that instead of inventing copy.
            name = dto.text("name") ?: streamId,
            streamUrl = XtreamUrls.liveStreamUrl(
                host = source.url,
                username = source.username.orEmpty(),
                password = source.password.orEmpty(),
                streamId = streamId,
            ),
            groupTitle = categoryNames[dto.text("category_id")] ?: PlaylistDefaults.UNCATEGORIZED_GROUP,
            logoUrl = dto.text("stream_icon"),
            epgChannelId = dto.text("epg_channel_id"),
            kind = StreamKind.LIVE,
            sourceId = source.id,
            providerId = streamId,
            // `num` is the provider's channel number; some panels send it as a string.
            number = dto.int("num")?.takeIf { it > 0 },
        )
    }

    // ----------------------------------------------------------------- movies

    fun parseMovies(
        body: String,
        source: PlaylistSource,
        categories: List<Category>,
    ): List<Movie> {
        val items = XtreamJson.array(body, R.string.data_movies)
        val categoryNames = categories.associate { it.id to it.name }
        val movies = ArrayList<Movie>(items.size)

        items.forEachIndexed { index, element ->
            val dto = element as? JsonObject ?: return@forEachIndexed
            movie(dto, index, source, categoryNames)?.let(movies::add)
        }
        return movies
    }

    /**
     * Maps `get_vod_streams` straight from the HTTP response stream.
     *
     * Movie catalogs are the one Xtream answer with no practical size limit: a panel can return
     * hundreds of thousands of entries. Reading the body into a `String` and then into a full
     * [JsonElement] tree costs many times the payload in heap, which is what killed the app.
     * Here one movie object is decoded and mapped at a time, and only the resulting [Movie]
     * list is retained.
     */
    fun parseMovies(
        input: InputStream,
        source: PlaylistSource,
        categories: List<Category>,
    ): List<Movie> {
        val categoryNames = categories.associate { it.id to it.name }
        val movies = ArrayList<Movie>()
        var index = 0

        XtreamJson.objectSequence(input, R.string.data_movies).forEach { dto ->
            movie(dto, index, source, categoryNames)?.let(movies::add)
            index++
        }
        return movies
    }

    private fun movie(
        dto: JsonObject,
        index: Int,
        source: PlaylistSource,
        categoryNames: Map<String, String>,
    ): Movie? {
        val streamId = dto.text("stream_id")?.trim().orEmpty()
        if (streamId.isEmpty()) return null

        val extension = normalizeExtension(dto.text("container_extension"), fallback = "mp4")
        return Movie(
            id = "vod_$streamId",
            name = dto.text("name") ?: streamId,
            streamUrl = XtreamUrls.movieStreamUrl(
                host = source.url,
                username = source.username.orEmpty(),
                password = source.password.orEmpty(),
                streamId = streamId,
                extension = extension,
            ),
            groupTitle = categoryNames[dto.text("category_id")] ?: PlaylistDefaults.UNCATEGORIZED_GROUP,
            logoUrl = dto.text("stream_icon"),
            containerExtension = extension,
            rating = dto.text("rating"),
            plot = dto.text("plot") ?: dto.text("description"),
            duration = dto.text("duration") ?: dto.text("episode_run_time"),
            year = dto.text("year")?.take(4)?.takeIf { value -> value.any { it.isDigit() } },
            genre = dto.text("genre"),
            sourceId = source.id,
            // `added` is epoch seconds on most panels; absent on some, which the home row respects.
            addedAtSeconds = dto.long("added")?.takeIf { it > 0 },
            providerId = streamId,
        )
    }

    // ----------------------------------------------------------------- series

    fun parseSeries(
        body: String,
        source: PlaylistSource,
        categories: List<Category>,
    ): List<SeriesSummary> {
        val items = XtreamJson.array(body, R.string.data_series)
        val categoryNames = categories.associate { it.id to it.name }

        return items.mapIndexedNotNull { index, element ->
            (element as? JsonObject)?.let { dto -> seriesSummary(dto, index, source, categoryNames) }
        }
    }

    /**
     * Maps `get_series` straight from the HTTP response stream, for the same reason as
     * [parseLiveStreams] and [parseMovies]: the series list of a large account is megabytes and
     * the whole-body path holds both a String and a JSON tree before the first item is mapped.
     */
    fun parseSeries(
        input: InputStream,
        source: PlaylistSource,
        categories: List<Category>,
    ): List<SeriesSummary> {
        val categoryNames = categories.associate { it.id to it.name }
        val series = ArrayList<SeriesSummary>()
        var index = 0

        XtreamJson.objectSequence(input, R.string.data_series).forEach { dto ->
            seriesSummary(dto, index, source, categoryNames)?.let(series::add)
            index++
        }
        return series
    }

    private fun seriesSummary(
        dto: JsonObject,
        index: Int,
        source: PlaylistSource,
        categoryNames: Map<String, String>,
    ): SeriesSummary? {
        val seriesId = dto.text("series_id")?.trim().orEmpty()
        if (seriesId.isEmpty()) return null

        return SeriesSummary(
            id = "series_$seriesId",
            providerId = seriesId,
            name = dto.text("name") ?: seriesId,
            groupTitle = categoryNames[dto.text("category_id")] ?: PlaylistDefaults.UNCATEGORIZED_GROUP,
            coverUrl = dto.text("cover"),
            plot = dto.text("plot"),
            rating = dto.text("rating"),
            year = dto.text("releaseDate")?.take(4) ?: dto.text("release_date")?.take(4),
            sourceId = source.id,
            addedAtSeconds = dto.long("last_modified")?.takeIf { it > 0 }
                ?: dto.long("added")?.takeIf { it > 0 },
        )
    }

    fun parseSeriesDetail(
        body: String,
        source: PlaylistSource,
        seriesId: String,
        fallbackName: String = "",
    ): SeriesDetail {
        val root = XtreamJson.objectOf(body, R.string.data_series_info)
        val info = root.obj("info")

        // `episodes` is an object keyed by season number: {"1": [ ...episodes... ]}.
        val episodesBySeason = root.obj("episodes")
        val seasonMeta = root.array("seasons")
            .orEmpty()
            .mapNotNull { it as? JsonObject }
            .associateBy { it.int("season") ?: it.int("id") ?: 0 }

        val seasonNumbers = buildSet {
            episodesBySeason?.keys?.forEach { key -> key.toIntOrNull()?.let(::add) }
            seasonMeta.keys.forEach(::add)
        }.filter { it > 0 }.sorted()

        val seasons = seasonNumbers.mapNotNull { seasonNumber ->
            val seasonObject = seasonMeta[seasonNumber]
            val episodes = (episodesBySeason?.get(seasonNumber.toString()) as? JsonArray)
                .orEmpty()
                .mapIndexedNotNull { index, element ->
                    val dto = element as? JsonObject ?: return@mapIndexedNotNull null
                    val streamId = (dto.text("stream_id") ?: dto.text("id"))?.trim().orEmpty()
                    if (streamId.isEmpty()) return@mapIndexedNotNull null

                    val number = dto.int("episode_num") ?: (index + 1)
                    val extension = normalizeExtension(dto.text("container_extension"), fallback = "mp4")
                    val episodeInfo = dto.obj("info")

                    Episode(
                        id = "${source.id}_${seasonNumber}_${streamId}",
                        title = dto.text("title") ?: number.toString(),
                        season = seasonNumber,
                        number = number,
                        streamUrl = XtreamUrls.seriesStreamUrl(
                            host = source.url,
                            username = source.username.orEmpty(),
                            password = source.password.orEmpty(),
                            episodeId = streamId,
                            extension = extension,
                        ),
                        containerExtension = extension,
                        plot = episodeInfo?.text("plot"),
                        duration = episodeInfo?.text("duration"),
                    )
                }

            if (episodes.isEmpty()) return@mapNotNull null
            Season(
                number = seasonNumber,
                name = seasonObject?.text("name") ?: seasonNumber.toString(),
                episodes = episodes.sortedBy { it.number },
            )
        }

        return SeriesDetail(
            id = "series_$seriesId",
            providerId = seriesId,
            name = info?.text("name") ?: fallbackName.ifBlank { seriesId },
            coverUrl = info?.text("cover"),
            plot = info?.text("plot"),
            rating = info?.text("rating"),
            year = info?.text("releaseDate")?.take(4)?.takeIf { value -> value.any { it.isDigit() } }
                ?: info?.text("release_date")?.take(4)?.takeIf { value -> value.any { it.isDigit() } },
            genre = info?.text("genre"),
            seasons = seasons,
        )
    }

    // -------------------------------------------------------------------- EPG

    fun parseEpg(body: String, channelId: String): List<EpgEntry> {
        if (body.isBlank()) return emptyList()
        val root = XtreamJson.objectOf(body, R.string.data_epg)
        val listings = root.array("epg_listings") ?: return emptyList()

        return listings.mapIndexedNotNull { index, element ->
            val dto = element as? JsonObject ?: return@mapIndexedNotNull null
            val start = dto.long("start_timestamp")?.takeIf { it > 0 }?.times(1000)
                ?: parseXtreamDate(dto.text("start"))
            val end = dto.long("stop_timestamp")?.takeIf { it > 0 }?.times(1000)
                ?: parseXtreamDate(dto.text("end"))
            val title = decodeEpgText(dto.text("title"))
            if (start == null || title.isEmpty()) return@mapIndexedNotNull null

            EpgEntry(
                id = dto.text("id") ?: "${channelId}_$index",
                channelId = dto.text("channel_id") ?: channelId,
                title = title,
                description = decodeEpgText(dto.text("description")),
                startMillis = start,
                endMillis = end ?: start,
                nowPlaying = dto.bool("now_playing") == true,
                hasArchive = dto.bool("has_archive") == true,
            )
        }.sortedBy { it.startMillis }
    }

    /**
     * Many panels base64-encode `title`/`description`. Decode only when the value is clearly
     * base64 *and* decodes to valid, printable UTF-8, so plain titles pass through unchanged.
     */
    @OptIn(ExperimentalEncodingApi::class)
    fun decodeEpgText(raw: String?): String {
        val value = raw?.trim().orEmpty()
        if (value.length < 4) return value
        val compact = value.filterNot { it.isWhitespace() }
        if (compact.length % 4 != 0) return value
        if (!compact.all { it.isLetterOrDigit() || it == '+' || it == '/' || it == '=' }) return value

        val bytes = runCatching { Base64.decode(compact) }.getOrNull() ?: return value
        if (bytes.isEmpty()) return value
        val decoded = bytes.toString(Charsets.UTF_8)
        if (!decoded.encodeToByteArray().contentEquals(bytes)) return value
        if (decoded.any { it.code < 0x20 && it != '\n' && it != '\r' && it != '\t' }) return value
        return decoded
    }

    private fun parseXtreamDate(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val format = SimpleDateFormat(XTREAM_DATE_PATTERN, Locale.US)
        format.isLenient = false
        return runCatching { format.parse(value)?.time }.getOrNull()
    }

    private fun normalizeExtension(raw: String?, fallback: String): String {
        val cleaned = raw?.trim()?.trimStart('.')?.lowercase().orEmpty()
        if (cleaned.isEmpty()) return fallback
        return if (cleaned.all { it.isLetterOrDigit() }) cleaned else fallback
    }
}
