package com.northstream.tv.data

import com.northstream.tv.R
import com.northstream.tv.core.UserFacingError
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.local.CachedCatalog
import com.northstream.tv.data.local.CatalogCache
import com.northstream.tv.data.local.CatalogSection
import com.northstream.tv.data.local.escape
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
import java.io.IOException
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
        val catalog = loadCatalog(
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
            servedFromCache = catalog.servedFromCache,
        )
    }

    /**
     * The movie catalog, with two rules the other sections do not need - both about a real memory
     * failure, the one error that already showed up on the TV box:
     *
     * - a list that `OutOfMemoryError` cut short never replaces a working stored copy: the stored
     *   one is returned and left on disk untouched;
     * - with no stored copy at all the partial list is shown but not written, so the next start
     *   downloads again instead of serving an incomplete catalog for three days. The streamed
     *   route reports the memory error instead of showing partial rows.
     */
    override suspend fun movies(source: PlaylistSource): Catalog<Movie> {
        // A provider that can stream its rows writes the new catalog straight to disk. The old
        // list stays on screen and is never copied; only after the file passes its checksum check
        // is the new list read back. Providers without that path keep the list-building route.
        val streaming = delegate as? StreamingMovieSource
        if (streaming != null) return streamedMovies(source, streaming)
        return loadCatalog(
            source = source,
            section = CatalogSection.MOVIES,
            decode = MovieFileDecoder(source),
            fallbackDecode = { fields -> decodeMovieV2(fields) },
            encode = ::encodeMovie,
            writeRow = MovieRowWriter(),
            protectStored = true,
            keepStoredOnEmpty = false,
        ) { delegate.movies(source) }
    }

    /**
     * The large-catalog update: rows to disk while the old list is still reachable.
     *
     * The provider answer never becomes a second `List<Movie>` in the heap. The cached file is
     * written, checksummed and verified exactly like the list route, and only then read back into
     * the catalog the screen shows. Every failure keeps the old answer: a download error, a
     * cancellation, an `OutOfMemoryError` and a file that fails verification all fall back to the
     * stored catalog. With nothing stored the load fails with a clear error; the list route is
     * never used here because it would build the whole catalog in the heap again.
     */
    private suspend fun streamedMovies(
        source: PlaylistSource,
        streaming: StreamingMovieSource,
    ): Catalog<Movie> {
        val meta = cache.meta(source, CatalogSection.MOVIES)
        if (meta != null && clock() - meta.fetchedAtMillis < maxAgeMillis()) {
            readStored(source, CatalogSection.MOVIES, MovieFileDecoder(source), ::decodeMovieV2)
                ?.let { return it.catalog }
        }

        val categories = try {
            streaming.movieCategories(source)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return readStored(source, CatalogSection.MOVIES, MovieFileDecoder(source), ::decodeMovieV2)
                ?.catalog?.copy(servedFromCache = true) ?: throw error
        }

        val rows = try {
            cache.writeMovieStream(
                source = source,
                categories = categories,
                fetchedAtMillis = clock(),
                writeRow = MovieRowWriter(),
            ) { accept ->
                val stream = streaming.streamMovies(source, categories) { movie -> accept(movie) }
                CatalogCache.MovieStreamResult(
                    rows = stream.rows,
                    truncated = stream.truncated,
                    outOfMemory = stream.outOfMemory,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (outOfMemory: OutOfMemoryError) {
            // A real memory failure is never a catalog. The stored copy answers when it exists;
            // without one the screen gets the memory error itself, not an empty "ready" list.
            readStored(source, CatalogSection.MOVIES, MovieFileDecoder(source), ::decodeMovieV2)
                ?.let { return it.catalog.copy(servedFromCache = true) }
            throw outOfMemory
        } catch (error: Exception) {
            return readStored(source, CatalogSection.MOVIES, MovieFileDecoder(source), ::decodeMovieV2)
                ?.catalog?.copy(servedFromCache = true) ?: throw error
        }

        if (rows <= 0) {
            // Do not fall back to the list route here: that path builds the whole catalog in the
            // heap, exactly what the streamed write avoids. A stored copy or the format 2
            // fallback answers when one exists. Otherwise the load fails with a clear message
            // and no half-written file is left behind.
            readStored(source, CatalogSection.MOVIES, MovieFileDecoder(source), ::decodeMovieV2)
                ?.let { return it.catalog.copy(servedFromCache = true) }
            throw MovieCatalogLoadException()
        }

        // The file was just verified, so a null here is a read failure, not a reason to build
        // the whole catalog in the heap again. The next start can read the file that is already
        // on disk.
        val stored = cache.read(
            source = source,
            section = CatalogSection.MOVIES,
            decode = MovieFileDecoder(source),
            fallbackDecode = ::decodeMovieV2,
        ) ?: throw MovieCatalogLoadException()
        return stored.catalog
    }

    override suspend fun moviePlot(source: PlaylistSource, movie: Movie): String? =
        delegate.moviePlot(source, movie)

    override suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> = loadCatalog(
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

    /**
     * One cache rule for every section: serve a fresh stored copy, otherwise download and store.
     *
     * The stored rows are opened only when they are about to be returned, never while the new
     * list is being built. At 217 000 films the two lists do not fit one heap together, and
     * holding both is what made an expired cache impossible to replace.
     *
     * A failed download falls back to the stored copy. With [protectStored] (movies), an answer
     * cut short by a memory failure returns the stored copy instead of replacing it; with no
     * stored copy that answer is returned but not written, so the next start tries again.
     *
     * An empty answer is never written: an empty list is far more often a panel having a bad day
     * than a real empty catalogue, and installing it would hide the content until the next
     * refresh. With [keepStoredOnEmpty] (Live-TV and Serier) the stored copy answers instead and
     * keeps its download moment, so the next stale load asks the provider again; with nothing
     * stored the empty answer is shown as-is and the next load tries again too. Filmer keep their
     * earlier rule: an empty answer is returned, and the stored copy is left alone.
     */
    private suspend fun <T> loadCatalog(
        source: PlaylistSource,
        section: CatalogSection,
        decode: (List<String>) -> T?,
        encode: (T) -> List<String?>,
        fallbackDecode: ((List<String>) -> T?)? = null,
        writeRow: ((java.io.Writer, T) -> Unit)? = null,
        protectStored: Boolean = false,
        keepStoredOnEmpty: Boolean = true,
        fetch: suspend () -> Catalog<T>,
    ): Catalog<T> {
        val meta = cache.meta(source, section)
        if (meta != null && clock() - meta.fetchedAtMillis < maxAgeMillis()) {
            readStored(source, section, decode, fallbackDecode)?.let { return it.catalog }
        }

        val fresh = try {
            fetch()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // The stored copy answers, and it says so: an old list must never look like a fresh
            // download, and a cancelled load never reaches this branch.
            return readStored(source, section, decode, fallbackDecode)
                ?.catalog?.copy(servedFromCache = true) ?: throw error
        }

        if (protectStored && fresh.outOfMemory) {
            return readStored(source, section, decode, fallbackDecode)
                ?.catalog?.copy(servedFromCache = true) ?: fresh
        }
        if (fresh.items.isEmpty()) {
            // A legitimate empty answer never replaces a stored catalog and is never written.
            // With a stored copy the viewer keeps it, the stamp stays, and the next stale load
            // asks the provider again; without one the empty answer is shown but not saved, so
            // the next load tries again too.
            if (!keepStoredOnEmpty) return fresh
            return readStored(source, section, decode, fallbackDecode)
                ?.catalog?.copy(servedFromCache = true) ?: fresh
        }
        try {
            cache.write(source, section, fresh, clock(), encode, writeRow)
        } catch (outOfMemory: OutOfMemoryError) {
            // The answer on screen is usable. A write that ran out of memory only costs one
            // more download at the next start; it must never replace the answer itself.
        }
        return fresh
    }

    /**
     * The stored rows, or null when nothing usable is on disk.
     *
     * A heap that cannot hold even the stored list is treated as "nothing stored": the caller
     * then downloads, or reports its own state. This is the one place a real `OutOfMemoryError` is
     * turned into a normal answer, and it is done here on purpose and in the open.
     */
    private suspend fun <T> readStored(
        source: PlaylistSource,
        section: CatalogSection,
        decode: (List<String>) -> T?,
        fallbackDecode: ((List<String>) -> T?)? = null,
    ): CachedCatalog<T>? = try {
        cache.read(source, section, decode, fallbackDecode)
    } catch (outOfMemory: OutOfMemoryError) {
        null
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

/**
 * A row from 2.2.3's movie file: the same columns plus a plot that this decoder skips.
 *
 * The fallback exists only so an upgrade keeps a film list while the network is down. The plot is
 * read and thrown away, so a fallback list is exactly as light as a format 3 list.
 */
private fun decodeMovieV2(fields: List<String>): Movie? {
    if (fields.size < 3) return null
    val id = fields[0]
    if (id.isEmpty()) return null
    val extension = fields.getOrNull(5)?.takeIfNotBlank() ?: "mp4"
    val providerId = storedReference(fields) ?: movieIdToStreamId(id)
    return Movie(
        id = id,
        name = fields[1],
        groupTitle = fields.getOrNull(3)?.takeIfNotBlank() ?: PlaylistDefaults.UNCATEGORIZED_GROUP,
        logoUrl = fields.getOrNull(4)?.takeIfNotBlank(),
        containerExtension = extension,
        providerId = providerId.orEmpty(),
        rating = fields.getOrNull(6)?.takeIfNotBlank(),
        // Index 7 is the old plot column and is deliberately not read.
        duration = fields.getOrNull(8)?.takeIfNotBlank(),
        year = fields.getOrNull(9)?.takeIfNotBlank(),
        genre = fields.getOrNull(10)?.takeIfNotBlank(),
        addedAtSeconds = fields.getOrNull(11)?.toLongOrNull(),
        sourceId = fields.getOrNull(12).orEmpty(),
    )
}

/**
 * A movie row in cache format 3: the light list only. No plot and no stream URL - the plot is
 * fetched when the film is opened, and the URL is built from the saved profile at playback time.
 */
/**
 * Writes one movie row straight to the file, field by field.
 *
 * This is the same column order as [encodeMovie], without the list of twelve strings that the
 * encoder would build for every one of 217 000 rows. The timestamp is written as digits through a
 * reusable buffer, so a catalog write makes almost no garbage at all.
 */
private class MovieRowWriter : (java.io.Writer, Movie) -> Unit {
    private val digits = CharArray(20)

    override fun invoke(out: java.io.Writer, movie: Movie) {
        out.append('\t').append(escape(movie.id))
        out.append('\t').append(escape(movie.name))
        out.append('\t').append(escape(movie.providerReference()))
        out.append('\t').append(escape(movie.groupTitle))
        out.append('\t').append(escape(movie.logoUrl))
        out.append('\t').append(escape(movie.containerExtension))
        out.append('\t').append(escape(movie.rating))
        out.append('\t').append(escape(movie.duration))
        out.append('\t').append(escape(movie.year))
        out.append('\t').append(escape(movie.genre))
        out.append('\t')
        movie.addedAtSeconds?.let { appendLong(out, it) }
        out.append('\t').append(escape(movie.sourceId))
    }

    private fun appendLong(out: java.io.Writer, value: Long) {
        var number = value
        var index = digits.size
        while (number > 0) {
            digits[--index] = ('0' + (number % 10).toInt())
            number /= 10
        }
        if (index == digits.size) out.write('0'.code) else out.write(digits, index, digits.size - index)
    }
}

private fun encodeMovie(movie: Movie): List<String?> = listOf(
    movie.id,
    movie.name,
    movie.providerReference(),
    movie.groupTitle,
    movie.logoUrl,
    movie.containerExtension,
    movie.rating,
    movie.duration,
    movie.year,
    movie.genre,
    movie.addedAtSeconds?.toString(),
    movie.sourceId,
)

/**
 * Reads a movie row from the cache and shares the values that every row repeats.
 *
 * A row stores twelve columns, but only four of them (id, name, logo, provider reference) differ
 * per film. Group, extension, rating, duration, year, genre and source are the same string on
 * every row. Building a fresh copy for each of 250 000 rows costs about 60 MB that the parser
 * never spends, because it pools those columns while it parses. The pool here does the same for
 * the read-back, so the new list is as light as a freshly downloaded one.
 */
private class MovieFileDecoder(
    private val source: PlaylistSource,
) : (List<String>) -> Movie? {
    private val shared = HashMap<String, String>(64)

    private fun share(value: String): String = shared[value] ?: value.also { shared[value] = it }

    private fun sharedOrNull(value: String?): String? =
        if (value.isNullOrEmpty()) null else share(value)

    override fun invoke(fields: List<String>): Movie? {
        if (fields.size < 3) return null
        val id = fields[0]
        if (id.isEmpty()) return null
        val providerId = storedReference(fields) ?: movieIdToStreamId(id)
        return Movie(
            id = id,
            name = fields[1],
            groupTitle = sharedOrNull(fields.getOrNull(3)) ?: PlaylistDefaults.UNCATEGORIZED_GROUP,
            logoUrl = fields.getOrNull(4)?.takeIfNotBlank(),
            containerExtension = sharedOrNull(fields.getOrNull(5)) ?: "mp4",
            providerId = providerId.orEmpty(),
            rating = sharedOrNull(fields.getOrNull(6)),
            duration = sharedOrNull(fields.getOrNull(7)),
            year = sharedOrNull(fields.getOrNull(8)),
            genre = sharedOrNull(fields.getOrNull(9)),
            addedAtSeconds = fields.getOrNull(10)?.toLongOrNull(),
            sourceId = share(fields.getOrNull(11).orEmpty()),
        )
    }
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

/**
 * The streamed movie write produced no trusted file and nothing usable was stored.
 *
 * The viewer gets a clear message instead of an empty catalog, and the next load tries the
 * provider again. No partial cache exists after this failure.
 */
private class MovieCatalogLoadException : IOException("The movie catalog could not be loaded"),
    UserFacingError {
    override val userMessage = UserMessage(R.string.catalog_load_failed)
}
