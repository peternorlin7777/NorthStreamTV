package com.northstream.tv.data.xtream

import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.PlaylistRepository
import com.northstream.tv.data.StreamingMovieSource
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.XtreamAccount

/**
 * Repository for one Xtream Codes profile.
 *
 * It implements both [PlaylistRepository] (used by the generic playlist route) and
 * [ContentRepository] (Live, Movies, Series, EPG and account info for the library UI).
 */
class XtreamRepository(
    private val api: XtreamApi,
) : PlaylistRepository, ContentRepository, StreamingMovieSource {

    override suspend fun loadPlaylist(source: PlaylistSource): Playlist = api.live(source)

    override suspend fun live(source: PlaylistSource): Playlist = api.live(source)

    override suspend fun movies(source: PlaylistSource): Catalog<Movie> = api.movies(source)

    override suspend fun movieCategories(source: PlaylistSource) = api.movieCategories(source)

    override suspend fun streamMovies(
        source: PlaylistSource,
        categories: List<Category>,
        accept: (Movie) -> Unit,
    ) = api.streamMovies(source, categories, accept)

    override suspend fun moviePlot(source: PlaylistSource, movie: Movie): String? =
        api.moviePlot(source, movie.providerId)

    override suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> = api.series(source)

    override suspend fun seriesDetail(
        source: PlaylistSource,
        seriesId: String,
        fallbackName: String,
    ): SeriesDetail = api.seriesDetail(source, seriesId, fallbackName)

    override suspend fun epg(
        source: PlaylistSource,
        channel: Channel,
        limit: Int,
    ): List<EpgEntry> {
        val providerId = channel.providerId
            ?: throw XtreamException(UserMessage(R.string.error_missing_channel_id))
        return api.epg(source, providerId, limit)
    }

    override suspend fun account(source: PlaylistSource): XtreamAccount = api.accountInfo(source)

    override suspend fun guide(
        source: PlaylistSource,
        channels: List<Channel>,
        windowStartMillis: Long,
        windowEndMillis: Long,
        force: Boolean,
    ): GuideResult = api.guide(source, channels, windowStartMillis, windowEndMillis, force)
}
