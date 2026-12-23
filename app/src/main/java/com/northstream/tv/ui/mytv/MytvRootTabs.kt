package com.northstream.tv.ui.mytv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.northstream.tv.R
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.local.FavoriteKind
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.CatalogSection
import com.northstream.tv.ui.library.HomeSection
import com.northstream.tv.ui.library.LibraryViewModel
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.SettingsSection
import com.northstream.tv.ui.library.movieSort
import com.northstream.tv.ui.library.seriesSort
import com.northstream.tv.ui.library.valueOrNull

/** The library's two content kinds; separate from [FavoriteKind] so no impossible value can slip in. */
enum class MytvLibraryKind {
    MOVIE,
    SERIES,
}

/** Where a favourited category row leads: the Live tab, or a library tab pre-filtered to a group. */
sealed interface MytvGroupTarget {
    data object Live : MytvGroupTarget
    data class Library(val kind: MytvLibraryKind, val group: String) : MytvGroupTarget
}

/**
 * The one rule for tapping a favourited category. Live groups have no group filter in the Live
 * tab, so they open the Live tab itself; movie and series groups open their own library tab on
 * that group. Before this rule, a Live group was sent to the movie catalog and showed no hits.
 */
fun mytvGroupTarget(kind: FavoriteKind, name: String): MytvGroupTarget = when (kind) {
    FavoriteKind.SERIES -> MytvGroupTarget.Library(MytvLibraryKind.SERIES, name)
    FavoriteKind.MOVIE -> MytvGroupTarget.Library(MytvLibraryKind.MOVIE, name)
    else -> MytvGroupTarget.Live
}

/**
 * Whether a source can be opened from the sources list. A source switched off in the menu
 * ("Inaktivera") cannot be opened from another profile or from the list; the profile that is
 * already open may return to itself from its own sources manager.
 */
fun canOpenMytvSource(
    targetId: String,
    activeId: String,
    disabledSourceIds: Set<String>,
): Boolean = targetId == activeId || targetId !in disabledSourceIds

/** Home: rails for popular, newest and continue-watching, then the category rows. */
@Composable
internal fun MytvHomeTab(
    viewModel: LibraryViewModel,
    sourceName: String,
    continueWatching: List<ContinueWatchingEntry>,
    showContinue: Boolean,
    favorites: Set<String>,
    tmdbMovies: Boolean,
    tmdbSeries: Boolean,
    onTmdbMoviesChange: (Boolean) -> Unit,
    onTmdbSeriesChange: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onPlayMovie: (Movie) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
    onResumeSeries: (SeriesSummary, String?) -> Unit,
    onOpenLibrary: (isSeries: Boolean, group: String?) -> Unit,
) {
    HomeSection(viewModel) { live, movies, series ->
        val resumes = rememberMytvResumes(
            entries = continueWatching,
            live = live,
            movies = movies,
            series = series,
            enabled = showContinue,
        )
        MytvHomeScreen(
            sourceName = sourceName,
            live = live,
            movies = movies,
            series = series,
            favorites = favorites,
            resumes = resumes,
            showContinueWatching = showContinue,
            tmdbMovies = tmdbMovies,
            tmdbSeries = tmdbSeries,
            onTmdbMoviesChange = onTmdbMoviesChange,
            onTmdbSeriesChange = onTmdbSeriesChange,
            onOpenSettings = onOpenSettings,
            onOpenSearch = onOpenSearch,
            onPlayMovie = onPlayMovie,
            onPlayChannel = onPlayChannel,
            onOpenMovie = onOpenMovie,
            onOpenSeries = onOpenSeries,
            onResumeSeries = onResumeSeries,
            onOpenLibrary = onOpenLibrary,
        )
    }
}

/** Fortsätt titta: every resolved continue-watching entry as a full-width row. */
@Composable
internal fun MytvContinueTab(
    viewModel: LibraryViewModel,
    continueWatching: List<ContinueWatchingEntry>,
    onPlayChannel: (Channel) -> Unit,
    onPlayMovie: (Movie) -> Unit,
    onOpenSeries: (SeriesSummary, String?) -> Unit,
    onOpenSearch: () -> Unit,
) {
    HomeSection(viewModel) { live, movies, series ->
        val resumes = rememberMytvResumes(
            entries = continueWatching,
            live = live,
            movies = movies,
            series = series,
        )
        MytvContinueScreen(
            resumes = resumes,
            onPlayChannel = onPlayChannel,
            onPlayMovie = onPlayMovie,
            onOpenSeries = onOpenSeries,
            onOpenSearch = onOpenSearch,
        )
    }
}

/** Favoriter: saved category rows first, then the saved channels, movies or series. */
@Composable
internal fun MytvFavoritesTab(
    viewModel: LibraryViewModel,
    kind: FavoriteKind,
    onKindChange: (FavoriteKind) -> Unit,
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
    onOpenGroup: (FavoriteKind, String) -> Unit,
) {
    HomeSection(viewModel) { live, movies, series ->
        MytvFavoritesScreen(
            kind = kind,
            onKindChange = onKindChange,
            live = live,
            movies = movies,
            series = series,
            favorites = favorites,
            onToggleFavorite = onToggleFavorite,
            onOpenSearch = onOpenSearch,
            onPlayChannel = onPlayChannel,
            onOpenMovie = onOpenMovie,
            onOpenSeries = onOpenSeries,
            onOpenGroup = onOpenGroup,
        )
    }
}

/**
 * VOD / TV Serier: the library tab with the two top tabs, then the catalog in the MYTV look.
 * The shared [CatalogSection] keeps the flow reads scoped to this tab.
 */
@Composable
internal fun LibraryTab(
    viewModel: LibraryViewModel,
    libraryKind: MytvLibraryKind,
    onLibraryKindChange: (MytvLibraryKind) -> Unit,
    movieGroup: String?,
    onMovieGroupChange: (String?) -> Unit,
    seriesGroup: String?,
    onSeriesGroupChange: (String?) -> Unit,
    movieSortChosen: ContentSort,
    onMovieSortChange: (ContentSort) -> Unit,
    seriesSortChosen: ContentSort,
    onSeriesSortChange: (ContentSort) -> Unit,
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
) {
    val header: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MytvTextTab(
                label = stringResource(R.string.mytv_vod),
                selected = libraryKind == MytvLibraryKind.MOVIE,
                onClick = { onLibraryKindChange(MytvLibraryKind.MOVIE) },
                modifier = Modifier.testTag("mytv_library_tab_vod"),
            )
            Spacer(modifier = Modifier.width(22.dp))
            MytvTextTab(
                label = stringResource(R.string.mytv_tv_series),
                selected = libraryKind == MytvLibraryKind.SERIES,
                onClick = { onLibraryKindChange(MytvLibraryKind.SERIES) },
                modifier = Modifier.testTag("mytv_library_tab_series"),
            )
            Spacer(modifier = Modifier.weight(1f))
            MytvIconButton(
                icon = MytvIcons.Search,
                description = stringResource(R.string.search),
                onClick = onOpenSearch,
            )
        }
        MytvHairline()
    }

    if (libraryKind == MytvLibraryKind.SERIES) {
        CatalogSection(viewModel, viewModel.series) { seriesState, _ ->
            MytvCatalogScreen<SeriesSummary>(
                kindTitle = stringResource(R.string.mytv_tv_series),
                state = seriesState,
                favorites = favorites,
                groupScope = GroupScope.SERIES,
                selectedGroup = seriesGroup,
                onSelectGroup = onSeriesGroupChange,
                onToggleFavorite = onToggleFavorite,
                onOpenSearch = onOpenSearch,
                onRetry = viewModel::retrySeries,
                itemKey = { it.id },
                itemTitle = { it.name },
                itemImage = { it.coverUrl },
                itemGroup = { it.groupTitle },
                sort = remember(seriesSortChosen) { seriesSort(seriesSortChosen) },
                onSortChange = onSeriesSortChange,
                onItemClick = onOpenSeries,
                emptyMessage = stringResource(R.string.catalog_empty_series),
                testTagPrefix = "mytv_series",
                header = header,
            )
        }
    } else {
        CatalogSection(viewModel, viewModel.movies) { moviesState, _ ->
            MytvCatalogScreen<Movie>(
                kindTitle = stringResource(R.string.mytv_vod),
                state = moviesState,
                favorites = favorites,
                groupScope = GroupScope.MOVIES,
                selectedGroup = movieGroup,
                onSelectGroup = onMovieGroupChange,
                onToggleFavorite = onToggleFavorite,
                onOpenSearch = onOpenSearch,
                onRetry = viewModel::retryMovies,
                itemKey = { it.id },
                itemTitle = { it.name },
                itemImage = { it.logoUrl },
                itemGroup = { it.groupTitle },
                sort = remember(movieSortChosen) { movieSort(movieSortChosen) },
                onSortChange = onMovieSortChange,
                onItemClick = onOpenMovie,
                emptyMessage = stringResource(R.string.catalog_empty_movies),
                testTagPrefix = "mytv_movies",
                header = header,
            )
        }
    }
}

/** Reads the movie plot flow only while a movie detail is on screen. */
@Composable
internal fun MovieDetailHost(
    viewModel: LibraryViewModel,
    movie: Movie,
    resumePositionMs: Long,
    resumeDurationMs: Long,
    favorite: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
) {
    LaunchedEffect(movie.id) { viewModel.loadMoviePlot(movie) }
    val plotState by viewModel.moviePlot.collectAsStateWithLifecycle()
    val plot = (plotState as? Loadable.Ready)?.value
    MytvMovieDetailScreen(
        movie = movie,
        plot = plot,
        resumePositionMs = resumePositionMs,
        resumeDurationMs = resumeDurationMs,
        favorite = favorite,
        onPlay = onPlay,
        onToggleFavorite = onToggleFavorite,
        onBack = onBack,
    )
}

/** Settings -> Innehållskällor: the same manager, scoped to this profile's account expiry. */
@Composable
internal fun SourcesManagerHost(
    viewModel: LibraryViewModel,
    container: AppContainer,
    source: PlaylistSource,
    sources: List<PlaylistSource>,
    connectionTester: XtreamConnectionTester,
    disabledSourceIds: Set<String>,
    note: String?,
    onDismissNote: () -> Unit,
    onBack: () -> Unit,
    onOpenSource: (PlaylistSource) -> Unit,
    onOpenDemo: () -> Unit,
    onSaveSource: (PlaylistSource) -> Unit,
    onDeleteSource: (PlaylistSource) -> Unit,
    onUpdateSource: (PlaylistSource) -> Unit,
    onUpdateEpg: (PlaylistSource) -> Unit,
    onClearEpg: (PlaylistSource) -> Unit,
    onToggleDisabled: (PlaylistSource) -> Unit,
    onEditSource: (PlaylistSource) -> Unit,
) {
    val catalogsLoading by viewModel.catalogsLoading.collectAsStateWithLifecycle()
    SettingsSection(viewModel) { account ->
        val expiresAt = (account as? Loadable.Ready)?.value?.expiresAtMillis
        MytvSourcesScreen(
            sources = sources,
            connectionTester = connectionTester,
            disabledSourceIds = disabledSourceIds,
            activeSourceId = source.id,
            accountExpiresAtMillis = expiresAt,
            lastFetchedAt = { target -> container.catalogCache.lastFetchedAt(target) },
            updatingAll = catalogsLoading,
            addedNote = note,
            onDismissAddedNote = onDismissNote,
            onOpenSource = onOpenSource,
            onOpenDemo = onOpenDemo,
            onSaveSource = onSaveSource,
            onDeleteSource = onDeleteSource,
            onUpdateAll = { viewModel.refreshCatalogs() },
            onUpdateSource = onUpdateSource,
            onUpdateEpg = onUpdateEpg,
            onClearEpg = onClearEpg,
            onToggleDisabled = onToggleDisabled,
            onEditSource = onEditSource,
            onBack = onBack,
        )
    }
}

/** Bottom navigation: five icons, no text, active tab cyan; the Favorites star is filled white. */
@Composable
internal fun MytvBottomBar(
    tab: MytvTab,
    onSelect: (MytvTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MytvColors.Black),
    ) {
        MytvHairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MytvTab.values().forEach { item ->
                val active = item == tab
                val icon: ImageVector = when (item) {
                    MytvTab.HOME -> MytvIcons.Home
                    MytvTab.LIVE -> if (active) MytvIcons.LiveTvFilled else MytvIcons.LiveTv
                    MytvTab.LIBRARY -> MytvIcons.Library
                    MytvTab.CONTINUE -> MytvIcons.Continue
                    MytvTab.FAVORITES -> MytvIcons.StarFilled
                }
                val tint: Color = when {
                    !active -> MytvColors.TextMuted
                    item == MytvTab.FAVORITES -> Color.White
                    else -> MytvColors.Accent
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .mytvFocus(RoundedCornerShape(8.dp))
                        .selectable(selected = active, onClick = { onSelect(item) }, role = Role.Tab)
                        .testTag("mytv_tab_${item.tag}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = stringResource(
                            when (item) {
                                MytvTab.HOME -> R.string.nav_home
                                MytvTab.LIVE -> R.string.nav_live
                                MytvTab.LIBRARY -> R.string.mytv_library
                                MytvTab.CONTINUE -> R.string.home_row_continue
                                MytvTab.FAVORITES -> R.string.mytv_favorites
                            },
                        ),
                        tint = tint,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

/** Resolves continue-watching entries once for a tab, or returns nothing when the rail is off. */
@Composable
internal fun rememberMytvResumes(
    entries: List<ContinueWatchingEntry>,
    live: Loadable<CatalogData<Channel>>,
    movies: Loadable<CatalogData<Movie>>,
    series: Loadable<CatalogData<SeriesSummary>>,
    enabled: Boolean = true,
): List<MytvResume> = remember(entries, live, movies, series, enabled) {
    if (!enabled) {
        emptyList()
    } else {
        resolveMytvResumes(
            entries = entries,
            channels = live.valueOrNull()?.items.orEmpty(),
            movies = movies.valueOrNull()?.items.orEmpty(),
            series = series.valueOrNull()?.items.orEmpty(),
        )
    }
}

/**
 * Resolves saved continue-watching entries against the loaded catalogs, with the same rules as the
 * old home screen: an entry that is not in the loaded catalog is left out (not deleted), and an
 * episode entry can fall back to the saved series name so the series can still be reopened.
 */
internal fun resolveMytvResumes(
    entries: List<ContinueWatchingEntry>,
    channels: List<Channel>,
    movies: List<Movie>,
    series: List<SeriesSummary>,
): List<MytvResume> = entries.mapNotNull { entry ->
    when {
        entry.key.startsWith("live:") -> {
            val id = entry.key.removePrefix("live:")
            channels.firstOrNull { it.id == id }?.let { channel ->
                MytvResume(
                    key = entry.key,
                    title = entry.title.ifBlank { channel.name },
                    subtitle = entry.subtitle,
                    imageUrl = entry.imageUrl ?: channel.logoUrl,
                    progress = entry.progress,
                    channel = channel,
                )
            }
        }

        entry.key.startsWith("vod:") -> {
            val id = entry.key.removePrefix("vod:")
            movies.firstOrNull { it.id == id }?.let { movie ->
                MytvResume(
                    key = entry.key,
                    title = entry.title.ifBlank { movie.name },
                    subtitle = entry.subtitle,
                    imageUrl = entry.imageUrl ?: movie.logoUrl,
                    progress = entry.progress,
                    movie = movie,
                )
            }
        }

        entry.key.startsWith("series_ep:") -> {
            val providerId = entry.seriesProviderId?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val summary = series.firstOrNull { it.providerId == providerId }
                ?: entry.seriesName?.takeIf { it.isNotBlank() }?.let { name ->
                    SeriesSummary(
                        id = "series_$providerId",
                        providerId = providerId,
                        name = name,
                        coverUrl = entry.imageUrl,
                    )
                }
            summary?.let { item ->
                MytvResume(
                    key = entry.key,
                    title = entry.title.ifBlank { item.name },
                    subtitle = entry.subtitle,
                    imageUrl = entry.imageUrl ?: item.coverUrl,
                    progress = entry.progress,
                    series = item,
                    episodeId = entry.key.removePrefix("series_ep:"),
                )
            }
        }

        else -> null
    }
}
