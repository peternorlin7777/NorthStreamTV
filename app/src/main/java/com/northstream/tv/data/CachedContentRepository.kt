package com.northstream.tv.data

import com.northstream.tv.data.local.CatalogCache
import com.northstream.tv.data.local.CatalogSection
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.StreamKind
import com.northstream.tv.data.xtream.XtreamUrls
import kotlinx.coroutines.CancellationException

/**
 * Lets the UI show when the stored catalogs were downloaded and ask for a new copy.
 */
interface CatalogMaintenance {
    /** The oldest of the three catalog download moments, or null when nothing is stored. */
    suspend fun lastFetchedAt(source: PlaylistSource): Long?

    /** Makes the next load of every catalog go to the provider instead of the local copy. */
    suspend fun expire(source: PlaylistSource)

    /** True when the stored copy would be downloaded again at the next load. */
    suspend fun isStale(source: PlaylistSource): Boolean
}

/**
 * Keeps Live-TV, Filmer and Serier on disk and downloads them only when the stored copy is older
 * than the chosen interval (72 hours by default) or the viewer asks for a fresh copy.
 *
 * A failed download falls back to the stored catalog, so a provider that is briefly unreachable
 * never empties a section or loses the profile's favourites.
 *
 * Nothing on disk carries the profile's credentials: a row stores the provider's own stream id and
 * the authenticated URL is assembled again, in memory, from the saved profile through [XtreamUrls].
 */
class CachedContentRepository(
    private val delegate: ContentRepository,
    private val cache: CatalogCache,
    private val maxAgeMillis: () -> Long = { DEFAULT_MAX_AGE_MILLIS },
    private val clock: () -> Long = System::currentTimeMillis,
) : ContentRepository, CatalogMaintenance {

    override suspend fun live(source: PlaylistSource): Playlist {
        val catalog = catalog(
            source = source,
            section = CatalogSection.LIVE,
            decode = { fields -> decodeChannel(source, fields) },
            encode = { channel -> encodeChannel(source, channel) },
        ) {
            val playlist = delegate.live(source)
            Catalog(categories = playlist.categories, items = playlist.channels)
        }
        return Playlist(
            sourceId = source.id,
            categories = catalog.categories,
            channels = catalog.items,
        )
    }

    override suspend fun movies(source: PlaylistSource): Catalog<Movie> = catalog(
        source = source,
        section = CatalogSection.MOVIES,
        decode = { fields -> decodeMovie(source, fields) },
        encode = ::encodeMovie,
    ) { delegate.movies(source) }

    override suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> = catalog(
        source = source,
        section = CatalogSection.SERIES,
        decode = ::decodeSeries,
        encode = ::encodeSeries,
    ) { delegate.series(source) }

    override suspend fun seriesDetail(
        source: PlaylistSource,
        seriesId: String,
        fallbackName: String,
    ) = delegate.seriesDetail(source, seriesId, fallbackName)

    override suspend fun epg(
        source: PlaylistSource,
        channel: Channel,
        limit: Int,
    ) = delegate.epg(source, channel, limit)

    override suspend fun account(source: PlaylistSource) = delegate.account(source)

    override suspend fun guide(
        source: PlaylistSource,
        channels: List<Channel>,
        windowStartMillis: Long,
        windowEndMillis: Long,
        force: Boolean,
    ) = delegate.guide(source, channels, windowStartMillis, windowEndMillis, force)

    override suspend fun lastFetchedAt(source: PlaylistSource): Long? = cache.lastFetchedAt(source)

    override suspend fun expire(source: PlaylistSource) = cache.expire(source)

    override suspend fun isStale(source: PlaylistSource): Boolean {
        val last = cache.lastFetchedAt(source) ?: return true
        return clock() - last >= maxAgeMillis()
    }

    private suspend fun <T> catalog(
        source: PlaylistSource,
        section: CatalogSection,
        decode: (List<String>) -> T?,
        encode: (T) -> List<String?>,
        fetch: suspend () -> Catalog<T>,
    ): Catalog<T> {
        val stored = cache.read(source, section, decode)
        if (stored != null && clock() - stored.fetchedAtMillis < maxAgeMillis()) return stored.catalog

        val fresh = try {
            fetch()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return stored?.catalog ?: throw error
        }
        cache.write(source, section, fresh, clock(), encode)
        return fresh
    }

    companion object {
        /** Fallback when no interval has been chosen: catalogs older than this are downloaded again. */
        const val DEFAULT_MAX_AGE_MILLIS: Long = 72L * 60L * 60L * 1000L
    }
}

private fun String.takeIfNotBlank(): String? = takeIf { it.isNotEmpty() }

/**
 * A stored channel. The stream column holds the provider's stream id instead of a URL: the
 * authenticated URL is rebuilt from the saved profile when the catalog is read (see [liveStreamUrl]).
 */
private fun encodeChannel(source: PlaylistSource, channel: Channel): List<String?> = listOf(
    channel.id,
    channel.name,
    channel.providerReference(source),
    channel.groupTitle,
    channel.logoUrl,
    channel.epgChannelId,
    channel.providerId,
    channel.number?.toString(),
    channel.kind.name,
    channel.sourceId,
)

private fun decodeChannel(source: PlaylistSource, fields: List<String>): Channel? {
    if (fields.size < 3) return null
    val id = fields[0]
    if (id.isEmpty()) return null
    // A row from an older version has the URL in this column; it is ignored, and the provider id
    // that follows rebuilds the stream instead. The URL itself is never read back.
    val providerId = storedReference(fields) ?: fields.getOrNull(6)?.takeIfNotBlank()
    val streamUrl = liveStreamUrl(source, providerId) ?: return null
    return Channel(
        id = id,
        name = fields[1],
        streamUrl = streamUrl,
        groupTitle = fields.getOrNull(3)?.takeIfNotBlank() ?: PlaylistDefaults.UNCATEGORIZED_GROUP,
        logoUrl = fields.getOrNull(4)?.takeIfNotBlank(),
        epgChannelId = fields.getOrNull(5)?.takeIfNotBlank(),
        kind = fields.getOrNull(8)?.let { kind -> StreamKind.entries.firstOrNull { it.name == kind } }
            ?: StreamKind.LIVE,
        providerId = providerId,
        number = fields.getOrNull(7)?.toIntOrNull(),
        sourceId = fields.getOrNull(9).orEmpty(),
    )
}

private fun encodeMovie(movie: Movie): List<String?> = listOf(
    movie.id,
    movie.name,
    movie.providerReference(),
    movie.groupTitle,
    movie.logoUrl,
    movie.containerExtension,
    movie.rating,
    movie.plot,
    movie.duration,
    movie.year,
    movie.genre,
    movie.addedAtSeconds?.toString(),
    movie.sourceId,
)

private fun decodeMovie(source: PlaylistSource, fields: List<String>): Movie? {
    if (fields.size < 3) return null
    val id = fields[0]
    if (id.isEmpty()) return null
    val extension = fields.getOrNull(5)?.takeIfNotBlank() ?: "mp4"
    val providerId = storedReference(fields) ?: movieIdToStreamId(id)
    val streamUrl = movieStreamUrl(source, providerId, extension) ?: return null
    return Movie(
        id = id,
        name = fields[1],
        streamUrl = streamUrl,
        groupTitle = fields.getOrNull(3)?.takeIfNotBlank() ?: PlaylistDefaults.UNCATEGORIZED_GROUP,
        logoUrl = fields.getOrNull(4)?.takeIfNotBlank(),
        containerExtension = extension,
        providerId = providerId.orEmpty(),
        rating = fields.getOrNull(6)?.takeIfNotBlank(),
        plot = fields.getOrNull(7)?.takeIfNotBlank(),
        duration = fields.getOrNull(8)?.takeIfNotBlank(),
        year = fields.getOrNull(9)?.takeIfNotBlank(),
        genre = fields.getOrNull(10)?.takeIfNotBlank(),
        addedAtSeconds = fields.getOrNull(11)?.toLongOrNull(),
        sourceId = fields.getOrNull(12).orEmpty(),
    )
}

private fun encodeSeries(summary: SeriesSummary): List<String?> = listOf(
    summary.id,
    summary.providerId,
    summary.name,
    summary.groupTitle,
    summary.coverUrl,
    summary.plot,
    summary.rating,
    summary.year,
    summary.addedAtSeconds?.toString(),
    summary.sourceId,
)

private fun decodeSeries(fields: List<String>): SeriesSummary? {
    if (fields.size < 3) return null
    val id = fields[0]
    if (id.isEmpty()) return null
    return SeriesSummary(
        id = id,
        providerId = fields.getOrNull(1)?.takeIfNotBlank() ?: id,
        name = fields[2],
        groupTitle = fields.getOrNull(3)?.takeIfNotBlank() ?: PlaylistDefaults.UNCATEGORIZED_GROUP,
        coverUrl = fields.getOrNull(4)?.takeIfNotBlank(),
        plot = fields.getOrNull(5)?.takeIfNotBlank(),
        rating = fields.getOrNull(6)?.takeIfNotBlank(),
        year = fields.getOrNull(7)?.takeIfNotBlank(),
        addedAtSeconds = fields.getOrNull(8)?.toLongOrNull(),
        sourceId = fields.getOrNull(9).orEmpty(),
    )
}

/**
 * The provider reference stored in a row's stream column.
 *
 * Rows written before 8.1 hold the full authenticated URL there. Such a row is never used as a
 * URL again: this returns null and the caller falls back to the provider id columns, from which
 * the stream is rebuilt. That also lets an old cache be read without keeping its secret.
 */
private fun storedReference(fields: List<String>): String? =
    fields.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() && "://" !in it }

/** `vod_501` is how the parser names a movie; the provider id is the part after the prefix. */
private fun movieIdToStreamId(id: String): String? =
    id.removePrefix("vod_").takeIf { it.isNotBlank() && it != id }

private fun Channel.providerReference(source: PlaylistSource): String? =
    providerId?.takeIfNotBlank()
        ?: id.removePrefix("${source.id}_").takeIf { it.isNotBlank() && it != id }

private fun Movie.providerReference(): String? =
    providerId.takeIfNotBlank() ?: movieIdToStreamId(id)

/**
 * Whether this profile can rebuild a stream from a stored id.
 *
 * The catalog cache is only written for Xtream profiles (an M3U playlist is browsed through
 * [PlaylistRepository]); this keeps a future wiring mistake from caching a URL it cannot rebuild.
 */
private fun PlaylistSource.isXtream(): Boolean =
    type == SourceType.XTREAM && !url.startsWith(PlaylistDefaults.ASSET_SCHEME)

/**
 * The live URL the provider serves, built from the saved profile and the stored stream id.
 *
 * This is the same URL [XtreamParser] produces, so playback, EPG and the channel list see exactly
 * what they saw before - but the credentials exist only in memory.
 */
private fun liveStreamUrl(source: PlaylistSource, streamId: String?): String? {
    if (!source.isXtream() || streamId.isNullOrBlank()) return null
    return XtreamUrls.liveStreamUrl(
        host = source.url,
        username = source.username.orEmpty(),
        password = source.password.orEmpty(),
        streamId = streamId,
    )
}

private fun movieStreamUrl(
    source: PlaylistSource,
    streamId: String?,
    extension: String,
): String? {
    if (!source.isXtream() || streamId.isNullOrBlank()) return null
    return XtreamUrls.movieStreamUrl(
        host = source.url,
        username = source.username.orEmpty(),
        password = source.password.orEmpty(),
        streamId = streamId,
        extension = extension,
    )
}
