package com.northstream.tv.data

import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.XtreamAccount

/**
 * Content the library UI can load for a saved profile.
 *
 * Kept as an interface so the UI can be tested against an in-memory fake without a panel.
 */
interface ContentRepository {
    suspend fun live(source: PlaylistSource): Playlist
    suspend fun movies(source: PlaylistSource): Catalog<Movie>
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

/** Verifies credentials against `player_api.php` without saving anything. */
fun interface XtreamConnectionTester {
    suspend fun test(source: PlaylistSource): XtreamAccount
}
