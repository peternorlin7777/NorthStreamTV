package com.northstream.tv.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.XtreamAccount
import kotlinx.coroutines.flow.StateFlow

/**
 * Phase 8.5.2 F: every catalog, guide and EPG flow is read by the section that shows it.
 *
 * The workspaces used to collect all eight flows themselves (Live, Filmer, Serier, konto, guiden,
 * EPG, vald guidekanal and the catalog download state). A read in the workspace body subscribes the
 * whole workspace, so one EPG tick recomposed the rail, the shell layout and every pane that
 * happened to be on screen, and the section composables could not skip because the workspace also
 * rebuilt all of their callbacks on each update.
 *
 * Each helper below reads only its own section's flows and hands the values to a content lambda
 * that runs in this scope. An update to a flow therefore invalidates that section (which has to
 * recompose — it shows the value) and nothing above it. Only one section is composed at a time, so
 * this adds no second subscription; the reads stay on `collectAsStateWithLifecycle`, so they stop
 * with the lifecycle exactly as before.
 *
 * The guide helpers cover the four values the guide grid and the Live mini EPG use together, so a
 * channel selection redraws the EPG detail without touching the catalog sections.
 */
@Composable
internal fun HomeSection(
    viewModel: LibraryViewModel,
    content: @Composable (
        live: Loadable<CatalogData<Channel>>,
        movies: Loadable<CatalogData<Movie>>,
        series: Loadable<CatalogData<SeriesSummary>>,
    ) -> Unit,
) {
    val live by viewModel.live.collectAsStateWithLifecycle()
    val movies by viewModel.movies.collectAsStateWithLifecycle()
    val series by viewModel.series.collectAsStateWithLifecycle()
    content(live, movies, series)
}

@Composable
internal fun LiveSection(
    viewModel: LibraryViewModel,
    content: @Composable (
        live: Loadable<CatalogData<Channel>>,
        guide: Loadable<GuideResult>?,
        refresh: CatalogRefresh,
    ) -> Unit,
) {
    val live by viewModel.live.collectAsStateWithLifecycle()
    val guide by viewModel.guide.collectAsStateWithLifecycle()
    content(live, guide, rememberCatalogRefresh(viewModel))
}

@Composable
internal fun FavoritesSection(
    viewModel: LibraryViewModel,
    content: @Composable (
        live: Loadable<CatalogData<Channel>>,
        movies: Loadable<CatalogData<Movie>>,
        series: Loadable<CatalogData<SeriesSummary>>,
    ) -> Unit,
) {
    val live by viewModel.live.collectAsStateWithLifecycle()
    val movies by viewModel.movies.collectAsStateWithLifecycle()
    val series by viewModel.series.collectAsStateWithLifecycle()
    content(live, movies, series)
}

/** One catalog only: an update to Live-TV never redraws Filmer or Serier. */
@Composable
internal fun <T> CatalogSection(
    viewModel: LibraryViewModel,
    state: StateFlow<Loadable<CatalogData<T>>>,
    content: @Composable (state: Loadable<CatalogData<T>>, refresh: CatalogRefresh) -> Unit,
) {
    val value by state.collectAsStateWithLifecycle()
    content(value, rememberCatalogRefresh(viewModel))
}

@Composable
internal fun GuideSection(
    viewModel: LibraryViewModel,
    content: @Composable (
        live: Loadable<CatalogData<Channel>>,
        guide: Loadable<GuideResult>?,
        guideChannel: Channel?,
        epg: Loadable<EpgData>?,
    ) -> Unit,
) {
    val live by viewModel.live.collectAsStateWithLifecycle()
    val guide by viewModel.guide.collectAsStateWithLifecycle()
    val guideChannel by viewModel.guideChannel.collectAsStateWithLifecycle()
    val epg by viewModel.epg.collectAsStateWithLifecycle()
    content(live, guide, guideChannel, epg)
}

@Composable
internal fun SearchSection(
    viewModel: LibraryViewModel,
    content: @Composable (
        live: Loadable<CatalogData<Channel>>,
        movies: Loadable<CatalogData<Movie>>,
        series: Loadable<CatalogData<SeriesSummary>>,
        guide: Loadable<GuideResult>?,
    ) -> Unit,
) {
    val live by viewModel.live.collectAsStateWithLifecycle()
    val movies by viewModel.movies.collectAsStateWithLifecycle()
    val series by viewModel.series.collectAsStateWithLifecycle()
    val guide by viewModel.guide.collectAsStateWithLifecycle()
    content(live, movies, series, guide)
}

@Composable
internal fun SettingsSection(
    viewModel: LibraryViewModel,
    content: @Composable (account: Loadable<XtreamAccount>) -> Unit,
) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    content(account)
}


