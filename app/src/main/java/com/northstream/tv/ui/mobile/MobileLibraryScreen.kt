package com.northstream.tv.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.northstream.tv.R
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.PlaybackSession
import com.northstream.tv.ui.library.CatalogRefresh
import com.northstream.tv.ui.library.CatalogUiState
import com.northstream.tv.ui.library.LibraryViewModel
import com.northstream.tv.ui.library.LibraryViewModelFactory
import com.northstream.tv.ui.library.SeriesDetailPane
import com.northstream.tv.ui.library.SettingsPane
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.movieSort
import com.northstream.tv.ui.library.seriesSort
import com.northstream.tv.ui.library.valueOrNull
import com.northstream.tv.ui.sources.XtreamLoginDialog
import com.northstream.tv.ui.theme.Background

private enum class MobileTab(@StringRes val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.nav_home, Icons.Filled.Home),
    LIVE(R.string.nav_live, Icons.Filled.PlayArrow),
    MOVIES(R.string.nav_movies, Icons.Filled.Star),
    SERIES(R.string.nav_series, Icons.Filled.List),
    SEARCH(R.string.nav_search, Icons.Filled.Search),
}

/**
 * Phone workspace over the same [LibraryViewModel] the TV UI uses: the catalogs, filters,
 * favourites and playback progress are the same objects, only the presentation changes.
 *
 * The bottom bar holds the five everyday destinations; settings live behind the gear in the app
 * bar. Movie and series details take over the whole screen, and the player above them is owned by
 * the shell so closing playback returns to exactly the tab and filter the viewer left.
 */
@Composable
fun MobileLibraryScreen(
    source: PlaylistSource,
    repository: ContentRepository,
    favoritesStore: FavoritesStore,
    continueWatchingStore: ContinueWatchingStore,
    connectionTester: XtreamConnectionTester,
    onBack: () -> Unit,
    onPlay: (PlaybackSession) -> Unit,
    onOpenDemo: () -> Unit,
    onProfileSaved: (PlaylistSource) -> Unit,
    onProfileDeleted: () -> Unit,
    playbackClosedToken: Int = 0,
    catalogSettings: CatalogSettings? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val settings = catalogSettings ?: remember(context) { CatalogSettings(context) }

    val viewModel: LibraryViewModel = viewModel(
        key = "library_${source.id}",
        factory = remember(source.id, repository) { LibraryViewModelFactory(source, repository) },
    )

    val live by viewModel.live.collectAsStateWithLifecycle()
    val movies by viewModel.movies.collectAsStateWithLifecycle()
    val series by viewModel.series.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val guide by viewModel.guide.collectAsStateWithLifecycle()
    val catalogFetchedAt by viewModel.catalogFetchedAt.collectAsStateWithLifecycle()
    val catalogsLoading by viewModel.catalogsLoading.collectAsStateWithLifecycle()

    val catalogRefresh = CatalogRefresh(
        lastFetchedAtMillis = catalogFetchedAt,
        busy = catalogsLoading,
        available = viewModel.canRefreshCatalogs,
        onRefresh = viewModel::refreshCatalogs,
    )

    var tab by remember(source.id) { mutableStateOf(MobileTab.HOME) }
    var favorites by remember(source.id) { mutableStateOf(favoritesStore.load(source.id)) }
    var continueWatching by remember(source.id) {
        mutableStateOf(continueWatchingStore.resumable(source.id))
    }
    var settingsOpen by remember(source.id) { mutableStateOf(false) }
    var editingProfile by remember(source.id) { mutableStateOf(false) }
    var refreshIntervalHours by remember(source.id) {
        mutableStateOf(settings.refreshIntervalHours)
    }

    var liveFilter by remember(source.id) { mutableStateOf(CatalogUiState(sort = settings.liveSort)) }
    var movieFilter by remember(source.id) {
        mutableStateOf(CatalogUiState(sort = settings.movieSort))
    }
    var seriesFilter by remember(source.id) {
        mutableStateOf(CatalogUiState(sort = settings.seriesSort))
    }
    var searchQuery by remember(source.id) { mutableStateOf("") }

    var openMovie by remember(source.id) { mutableStateOf<Movie?>(null) }
    var openSeries by remember(source.id) { mutableStateOf<SeriesSummary?>(null) }
    var seriesAutoplayEpisodeId by remember(source.id) { mutableStateOf<String?>(null) }

    var closedTokenSeen by remember(source.id) { mutableIntStateOf(playbackClosedToken) }
    LaunchedEffect(playbackClosedToken) {
        if (playbackClosedToken != closedTokenSeen) {
            closedTokenSeen = playbackClosedToken
            continueWatching = continueWatchingStore.resumable(source.id)
        }
    }

    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    fun toggleFavorite(key: String) {
        favorites = favoritesStore.toggle(source.id, key)
    }

    fun startPlayback(
        request: PlaybackRequest,
        liveChannels: List<Channel> = emptyList(),
        liveIndex: Int = -1,
    ) {
        onPlay(
            PlaybackSession(
                request = request,
                sourceId = source.id,
                liveSource = if (liveChannels.isNotEmpty()) source else null,
                liveChannels = liveChannels,
                liveIndex = liveIndex,
            ),
        )
    }

    fun playChannel(channel: Channel) {
        val channels = live.valueOrNull()?.items.orEmpty()
        startPlayback(
            request = PlaybackRequests.live(source, channel),
            liveChannels = channels,
            liveIndex = channels.indexOfFirst { it.id == channel.id },
        )
    }

    // Only the sections the viewer opens are read; Home and Search need all three.
    LaunchedEffect(tab) {
        when (tab) {
            MobileTab.HOME, MobileTab.SEARCH -> {
                viewModel.ensureLive()
                viewModel.ensureMovies()
                viewModel.ensureSeries()
            }
            MobileTab.LIVE -> viewModel.ensureLive()
            MobileTab.MOVIES -> viewModel.ensureMovies()
            MobileTab.SERIES -> viewModel.ensureSeries()
        }
    }

    LaunchedEffect(tab, live) {
        if (tab == MobileTab.LIVE) viewModel.loadGuide()
    }

    val movie = openMovie
    val summary = openSeries
    val detailOpen = movie != null || summary != null

    BackHandler(enabled = !detailOpen) {
        when {
            settingsOpen -> settingsOpen = false
            tab != MobileTab.HOME -> tab = MobileTab.HOME
            else -> onBack()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Background,
        topBar = {
            if (summary == null) {
                MobileTopBar(
                    title = when {
                        settingsOpen -> stringResource(R.string.settings_title)
                        movie != null -> movie.name
                        else -> stringResource(R.string.app_name)
                    },
                    onBack = when {
                        settingsOpen -> ({ settingsOpen = false })
                        movie != null -> ({ openMovie = null })
                        else -> null
                    },
                    onSettings = if (settingsOpen || movie != null) {
                        null
                    } else {
                        ({ settingsOpen = true })
                    },
                )
            }
        },
        bottomBar = {
            if (!detailOpen && !settingsOpen) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                    MobileTab.values().forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(stringResource(item.labelRes)) },
                            modifier = Modifier.testTag(
                                "mobile_tab_${item.name.lowercase()}",
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            when {
                summary != null -> SeriesDetailPane(
                    source = source,
                    series = summary,
                    repository = repository,
                    continueWatching = continueWatching,
                    favorite = favorites.contains("series:${summary.id}"),
                    onToggleFavorite = { toggleFavorite("series:${summary.id}") },
                    onBack = {
                        openSeries = null
                        seriesAutoplayEpisodeId = null
                    },
                    onPlay = { request -> startPlayback(request) },
                    autoplayEpisodeId = seriesAutoplayEpisodeId,
                    onAutoplayConsumed = { seriesAutoplayEpisodeId = null },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )

                movie != null -> {
                    val entry = remember(movie.id, continueWatching) {
                        continueWatchingStore.load(source.id)
                            .firstOrNull { it.key == "vod:${movie.id}" }
                    }
                    MobileMovieDetailScreen(
                        movie = movie,
                        resumePositionMs = entry?.positionMs ?: 0L,
                        resumeDurationMs = entry?.durationMs ?: 0L,
                        favorite = favorites.contains("vod:${movie.id}"),
                        onPlay = { startPlayback(PlaybackRequests.movie(movie)) },
                        onToggleFavorite = { toggleFavorite("vod:${movie.id}") },
                        onBack = { openMovie = null },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                settingsOpen -> SettingsPane(
                    source = source,
                    account = account,
                    favoritesCount = favorites.size,
                    versionName = versionName,
                    onRetryAccount = viewModel::retryAccount,
                    onEditProfile = { editingProfile = true },
                    onDeleteProfile = {
                        favoritesStore.clear(source.id)
                        continueWatchingStore.clear(source.id)
                        onProfileDeleted()
                    },
                    onOpenDemo = onOpenDemo,
                    onClearFavorites = { favorites = favoritesStore.clear(source.id) },
                    onClearContinueWatching = {
                        continueWatchingStore.clear(source.id)
                        continueWatching = emptyList()
                    },
                    continueWatchingCount = continueWatching.size,
                    refreshIntervalHours = refreshIntervalHours,
                    onRefreshIntervalChange = { hours ->
                        settings.refreshIntervalHours = hours
                        refreshIntervalHours = hours
                        viewModel.refreshCatalogsIfStale()
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    showTitle = false,
                )

                else -> when (tab) {
                    MobileTab.HOME -> MobileHomeScreen(
                        source = source,
                        live = live,
                        movies = movies,
                        series = series,
                        favorites = favorites,
                        continueWatching = continueWatching,
                        onToggleFavorite = ::toggleFavorite,
                        onPlayChannel = ::playChannel,
                        onPlayMovie = { item -> startPlayback(PlaybackRequests.movie(item)) },
                        onOpenSeries = { item, episodeId ->
                            seriesAutoplayEpisodeId = episodeId
                            openSeries = item
                            openMovie = null
                        },
                        onOpenLive = { tab = MobileTab.LIVE },
                        onOpenMovies = { tab = MobileTab.MOVIES },
                        onOpenSeriesTab = { tab = MobileTab.SERIES },
                    )

                    MobileTab.LIVE -> MobileLiveScreen(
                        state = live,
                        guide = guide,
                        favorites = favorites,
                        uiState = liveFilter,
                        onUiStateChange = { liveFilter = it },
                        onToggleFavorite = ::toggleFavorite,
                        onPlay = ::playChannel,
                        onRetry = viewModel::retryLive,
                        refresh = catalogRefresh,
                    )

                    MobileTab.MOVIES -> MobileCatalogScreen(
                        title = stringResource(R.string.nav_movies),
                        state = movies,
                        emptyMessage = stringResource(R.string.catalog_empty_movies),
                        emptyHint = stringResource(R.string.catalog_empty_movies_hint),
                        favoriteScope = "vod",
                        favorites = favorites,
                        onToggleFavorite = ::toggleFavorite,
                        onRetry = viewModel::retryMovies,
                        itemKey = { it.id },
                        itemTitle = { it.name },
                        itemSubtitle = { item ->
                            listOfNotNull(
                                item.year,
                                formatRating(item.rating)?.let { rating -> "★ $rating" },
                            ).joinToString(" · ").ifBlank { item.groupTitle }
                        },
                        itemImage = { it.logoUrl },
                        itemGroup = { it.groupTitle },
                        itemRating = { formatRating(it.rating) },
                        onItemClick = { item ->
                            openMovie = item
                            openSeries = null
                        },
                        uiState = movieFilter,
                        onUiStateChange = { movieFilter = it },
                        sort = movieSort(movieFilter.sort),
                        onSortChange = { chosen ->
                            movieFilter = movieFilter.copy(sort = chosen)
                            settings.movieSort = chosen
                        },
                        searchHint = stringResource(R.string.catalog_search_movies),
                        refresh = catalogRefresh,
                    )

                    MobileTab.SERIES -> MobileCatalogScreen(
                        title = stringResource(R.string.nav_series),
                        state = series,
                        emptyMessage = stringResource(R.string.catalog_empty_series),
                        emptyHint = stringResource(R.string.catalog_empty_series_hint),
                        favoriteScope = "series",
                        favorites = favorites,
                        onToggleFavorite = ::toggleFavorite,
                        onRetry = viewModel::retrySeries,
                        itemKey = { it.id },
                        itemTitle = { it.name },
                        itemSubtitle = { item ->
                            listOfNotNull(
                                item.year?.takeIf { year -> year.isNotBlank() },
                                item.groupTitle,
                            ).joinToString(" · ")
                        },
                        itemImage = { it.coverUrl },
                        itemGroup = { it.groupTitle },
                        itemRating = { formatRating(it.rating) },
                        onItemClick = { item ->
                            openSeries = item
                            openMovie = null
                        },
                        uiState = seriesFilter,
                        onUiStateChange = { seriesFilter = it },
                        sort = seriesSort(seriesFilter.sort),
                        onSortChange = { chosen ->
                            seriesFilter = seriesFilter.copy(sort = chosen)
                            settings.seriesSort = chosen
                        },
                        searchHint = stringResource(R.string.catalog_search_series),
                        refresh = catalogRefresh,
                    )

                    MobileTab.SEARCH -> MobileSearchScreen(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        live = live,
                        movies = movies,
                        series = series,
                        onPlayChannel = ::playChannel,
                        onOpenMovie = { item ->
                            openMovie = item
                            openSeries = null
                        },
                        onOpenSeries = { item ->
                            openSeries = item
                            openMovie = null
                            seriesAutoplayEpisodeId = null
                        },
                    )
                }
            }
        }
    }

    if (editingProfile) {
        XtreamLoginDialog(
            connectionTester = connectionTester,
            existing = source,
            onDismiss = { editingProfile = false },
            onSave = { updated ->
                editingProfile = false
                onProfileSaved(updated)
            },
        )
    }
}

@Composable
private fun MobileTopBar(
    title: String,
    onBack: (() -> Unit)?,
    onSettings: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Background)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = if (onBack == null) 12.dp else 0.dp),
        )
        if (onSettings != null) {
            IconButton(onClick = onSettings) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.nav_settings),
                )
            }
        }
    }
}
