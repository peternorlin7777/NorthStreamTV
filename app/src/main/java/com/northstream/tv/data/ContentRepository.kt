package com.northstream.tv.data

import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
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
import com.northstream.tv.data.xtream.XtreamParser

/**
 * Content the library UI can load for a saved profile.
 *
 * Kept as an interface so the UI can be tested against an in-memory fake without a panel.
 */
interface ContentRepository {
    suspend fun live(source: PlaylistSource): Playlist
    suspend fun movies(source: PlaylistSource): Catalog<Movie>

    /**
     * The plot of one film, fetched when the viewer opens it.
     *
     * Null means "no description available": the panel has no `get_vod_info`, it answered
     * without a plot, or the call failed. The information view then shows the metadata it has and
     * simply leaves the description out. Repositories without an endpoint keep the default.
     */
    suspend fun moviePlot(source: PlaylistSource, movie: Movie): String? = null
    suspend fun series(source: PlaylistSource): Catalog<SeriesSummary>
    suspend fun seriesDetail(
        source: PlaylistSource,
        seriesId: String,
        fallbackName: String = "",
    ): SeriesDetail
    suspend fun epg(source: PlaylistSource, channel: Channel, limit: Int = 12): List<EpgEntry>
    suspend fun account(source: PlaylistSource): XtreamAccount

    /**
     * Bulk TV guide for all channels at once. Repositories that cannot provide one return an
     * explanatory [GuideResult.Empty]; the guide UI then falls back to [epg] per channel.
     *
     * Default implementation keeps existing fakes/tests working without a guide.
     */
    suspend fun guide(
        source: PlaylistSource,
        channels: List<Channel>,
        windowStartMillis: Long,
        windowEndMillis: Long,
        force: Boolean = false,
    ): GuideResult = GuideResult.Empty(UserMessage(R.string.guide_unavailable_for_profile))
}

/**
 * A provider that can hand over its movie catalog one row at a time.
 *
 * The cache uses this for large catalogs: the rows go straight to disk while the old list is
 * still on screen, and the new list is read back from the verified file afterwards. Providers
 * without this path keep the list-building route in [ContentRepository.movies].
 */
interface StreamingMovieSource {
    /** The movie groups, fetched before the rows so the cache can write them into the file. */
    suspend fun movieCategories(source: PlaylistSource): List<Category>

    /** Parses the provider answer and hands every row to [accept]; nothing is retained here. */
    suspend fun streamMovies(
        source: PlaylistSource,
        categories: List<Category>,
        accept: (Movie) -> Unit,
    ): XtreamParser.MovieStream
}

/** Verifies credentials against `player_api.php` without saving anything. */
fun interface XtreamConnectionTester {
    suspend fun test(source: PlaylistSource): XtreamAccount
}
