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
import com.northstream.tv.data.model.StreamKind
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
            decode = { fields -> decodeChannel(fields) },
            encode = ::encodeChannel,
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
        decode = ::decodeMovie,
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

private fun encodeChannel(channel: Channel): List<String?> = listOf(
    channel.id,
    channel.name,
    channel.streamUrl,
    channel.groupTitle,
    channel.logoUrl,
    channel.epgChannelId,
    channel.providerId,
    channel.number?.toString(),
    channel.kind.name,
    channel.sourceId,
)

private fun decodeChannel(fields: List<String>): Channel? {
    if (fields.size < 3) return null
    val id = fields[0]
    val name = fields[1]
    val streamUrl = fields[2]
    if (id.isEmpty() || streamUrl.isEmpty()) return null
    return Channel(
        id = id,
        name = name,
        streamUrl = streamUrl,
        groupTitle = fields.getOrNull(3)?.takeIfNotBlank() ?: PlaylistDefaults.UNCATEGORIZED_GROUP,
        logoUrl = fields.getOrNull(4)?.takeIfNotBlank(),
        epgChannelId = fields.getOrNull(5)?.takeIfNotBlank(),
        kind = fields.getOrNull(8)?.let { kind -> StreamKind.entries.firstOrNull { it.name == kind } }
            ?: StreamKind.LIVE,
        providerId = fields.getOrNull(6)?.takeIfNotBlank(),
        number = fields.getOrNull(7)?.toIntOrNull(),
        sourceId = fields.getOrNull(9).orEmpty(),
    )
}

private fun encodeMovie(movie: Movie): List<String?> = listOf(
    movie.id,
    movie.name,
    movie.streamUrl,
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

private fun decodeMovie(fields: List<String>): Movie? {
    if (fields.size < 3) return null
    val id = fields[0]
    val streamUrl = fields[2]
    if (id.isEmpty() || streamUrl.isEmpty()) return null
    return Movie(
        id = id,
        name = fields[1],
        streamUrl = streamUrl,
        groupTitle = fields.getOrNull(3)?.takeIfNotBlank() ?: PlaylistDefaults.UNCATEGORIZED_GROUP,
        logoUrl = fields.getOrNull(4)?.takeIfNotBlank(),
        containerExtension = fields.getOrNull(5)?.takeIfNotBlank() ?: "mp4",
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
