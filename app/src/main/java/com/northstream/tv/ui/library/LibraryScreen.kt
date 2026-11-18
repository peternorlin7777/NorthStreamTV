package com.northstream.tv.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.local.FavoriteKind
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.PlaybackSession
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.sources.XtreamLoginDialog
import com.northstream.tv.ui.theme.ArtworkScrim
import com.northstream.tv.ui.theme.Background
import com.northstream.tv.ui.theme.BackgroundDeep

/**
 * Profile workspace: Hem, Live-TV, Filmer, Serier, Favoriter, TV-guide, Sök and Inställningar.
 *
 * The workspace owns the state that must survive a trip to a detail pane or the player: the active
 * section, each catalog's filter, and the item to focus when the user comes back. The player is
 * rendered above this workspace by [com.northstream.tv.ui.NorthStreamApp], so playback never
 * destroys the list underneath it and returning is lossless.
 */
@Composable
fun LibraryScreen(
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
    // Owned by AppContainer in the app; screens and tests that do not care get the same stored
    // preference from the context.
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
    val epg by viewModel.epg.collectAsStateWithLifecycle()
    val guideChannel by viewModel.guideChannel.collectAsStateWithLifecycle()

    // One refresh state for all three catalogs: they share the same stored copy and the same
    // 72 hour deadline, so one button covers Live-TV, Filmer and Serier.
    val catalogFetchedAt by viewModel.catalogFetchedAt.collectAsStateWithLifecycle()
    val catalogsLoading by viewModel.catalogsLoading.collectAsStateWithLifecycle()
    val catalogRefresh = CatalogRefresh(
        lastFetchedAtMillis = catalogFetchedAt,
        busy = catalogsLoading,
        available = viewModel.canRefreshCatalogs,
        onRefresh = viewModel::refreshCatalogs,
    )

    // The workspace opens on the favourites: that is where a viewer's saved channels, movies and
    // series are, and it is a single D-pad step from the parts of the catalog they browse onwards
    // from. Switching sections is a rail press, so the rest of the app is unchanged.
    var section by remember(source.id) { mutableStateOf(LibrarySection.FAVORITES) }
    var favorites by remember(source.id) { mutableStateOf(favoritesStore.load(source.id)) }
    var continueWatching by remember(source.id) {
        mutableStateOf(continueWatchingStore.resumable(source.id))
    }
    var editingProfile by remember(source.id) { mutableStateOf(false) }
    var refreshIntervalHours by remember(source.id) {
        mutableStateOf(settings.refreshIntervalHours)
    }

    // Catalog filters live here so opening a detail pane or a player does not reset them. The
    // chosen order is the one saved in Inställningar's sibling preference, so it survives a restart.
    var liveFilter by remember(source.id) {
        mutableStateOf(CatalogUiState(sort = settings.liveSort))
    }
    var movieFilter by remember(source.id) {
        mutableStateOf(CatalogUiState(sort = settings.movieSort))
    }
    var seriesFilter by remember(source.id) {
        mutableStateOf(CatalogUiState(sort = settings.seriesSort))
    }

    // Search query of the Sök section, owned here so a typed character can seed it.
    var searchQuery by remember(source.id) { mutableStateOf("") }

    var openMovie by remember(source.id) { mutableStateOf<Movie?>(null) }
    var openSeries by remember(source.id) { mutableStateOf<SeriesSummary?>(null) }
    var seriesAutoplayEpisodeId by remember(source.id) { mutableStateOf<String?>(null) }

    // Focus restoration after the player or a detail pane closes.
    var restore by remember(source.id) { mutableStateOf(FocusRestoreRequest()) }
    var lastPlaybackKey by remember(source.id) { mutableStateOf<String?>(null) }
    var closedTokenSeen by remember(source.id) { mutableIntStateOf(playbackClosedToken) }

    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    val detailOpen = openMovie != null || openSeries != null

    fun startPlayback(
        request: PlaybackRequest,
        focusKey: String?,
        liveChannels: List<Channel> = emptyList(),
        liveIndex: Int = -1,
    ) {
        lastPlaybackKey = focusKey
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

    /** Starts a channel and lets the player zap through the provider's channel order. */
    fun playChannel(channel: Channel) {
        val channels = live.valueOrNull()?.items.orEmpty()
        startPlayback(
            request = PlaybackRequests.live(source, channel),
            focusKey = channel.id,
            liveChannels = channels,
            liveIndex = channels.indexOfFirst { it.id == channel.id },
        )
    }

    fun closeDetail(focusKey: String?) {
        openMovie = null
        openSeries = null
        seriesAutoplayEpisodeId = null
        restore = FocusRestoreRequest(focusKey, restore.token + 1)
    }

    fun openSeriesDetail(summary: SeriesSummary, episodeId: String?) {
        seriesAutoplayEpisodeId = episodeId
        openSeries = summary
        openMovie = null
        // A previous detail's focus key must not leak into this pane.
        restore = FocusRestoreRequest()
    }

    fun openMovieDetail(movie: Movie) {
        openMovie = movie
        openSeries = null
        restore = FocusRestoreRequest()
    }

    // Only the section being looked at is read: a catalog the viewer never opens is never parsed.
    // Favoriter starts on its Kanaler chip and asks for Filmer or Serier when that chip is picked.
    LaunchedEffect(section) {
        when (section) {
            LibrarySection.HOME -> {
                viewModel.ensureLive()
                viewModel.ensureMovies()
                viewModel.ensureSeries()
            }
            LibrarySection.LIVE, LibrarySection.FAVORITES, LibrarySection.GUIDE -> viewModel.ensureLive()
            LibrarySection.MOVIES -> viewModel.ensureMovies()
            LibrarySection.SERIES -> viewModel.ensureSeries()
            LibrarySection.SEARCH -> {
                viewModel.ensureLive()
                viewModel.ensureMovies()
                viewModel.ensureSeries()
            }
            LibrarySection.SETTINGS -> Unit
        }
    }

    // The guide feeds both the grid and the Live-TV mini EPG; it is loaded once per profile.
    LaunchedEffect(section, live) {
        if (section == LibrarySection.GUIDE || section == LibrarySection.LIVE || section == LibrarySection.SEARCH) {
            viewModel.loadGuide()
        }
        if (section == LibrarySection.HOME) {
            continueWatching = continueWatchingStore.resumable(source.id)
        }
    }

    LaunchedEffect(playbackClosedToken) {
        if (playbackClosedToken != closedTokenSeen) {
            closedTokenSeen = playbackClosedToken
            continueWatching = continueWatchingStore.resumable(source.id)
            restore = FocusRestoreRequest(lastPlaybackKey, restore.token + 1)
        }
    }

    BackHandler(enabled = !detailOpen, onBack = onBack)

    /**
     * Typing a letter or a digit opens Sök with that character, which is the quickest way into a
     * catalog of a hundred thousand titles with a remote.
     *
     * The handler runs on the bubbling pass, so a focused text field keeps its own characters
     * (it consumes them before the event reaches this node) and the D-pad keeps moving focus.
     */
    fun typeToSearch(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || detailOpen || editingProfile) return false
        val codePoint = event.utf16CodePoint
        if (codePoint < 0x20) return false
        val character = codePoint.toChar()
        if (!character.isLetterOrDigit()) return false
        searchQuery = character.toString()
        section = LibrarySection.SEARCH
        restore = FocusRestoreRequest()
        return true
    }

    // The home screen sits on a full-bleed artwork backdrop that the home pane picks from the
    // content it is showing. Everything else is a plain receiver background.
    var homeArtwork by remember(source.id) { mutableStateOf<String?>(null) }
    val showArtwork = section == LibrarySection.HOME && !detailOpen

    Box(
        modifier = modifier
            .fillMaxSize()
            .onKeyEvent { event -> typeToSearch(event) }
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF0A2234), Background, BackgroundDeep),
                ),
            ),
    ) {
        if (showArtwork) {
            HomeArtwork(url = homeArtwork)
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 0.dp, end = 24.dp, top = 20.dp, bottom = 20.dp),
        ) {
            if (!detailOpen) {
                SideNav(
                    source = source,
                    section = section,
                    favoritesCount = favorites.size,
                    onSelect = {
                        section = it
                        restore = FocusRestoreRequest()
                    },
                    onBack = onBack,
                )
                Spacer(modifier = Modifier.width(18.dp))
            }

            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                val movie = openMovie
                val summary = openSeries
                when {
                summary != null -> SeriesDetailPane(
                    source = source,
                    series = summary,
                    repository = repository,
                    continueWatching = continueWatching,
                    favorite = favorites.contains("series:${summary.id}"),
                    onToggleFavorite = {
                        favorites = favoritesStore.toggle(source.id, "series:${summary.id}")
                    },
                    onBack = { closeDetail(summary.id) },
                    onPlay = { request ->
                        startPlayback(
                            request,
                            request.contentKey?.removePrefix("series_ep:"),
                        )
                    },
                    autoplayEpisodeId = seriesAutoplayEpisodeId,
                    onAutoplayConsumed = { seriesAutoplayEpisodeId = null },
                    focusRestore = restore,
                )

                movie != null -> {
                    val entry = continueWatchingStore.load(source.id)
                        .firstOrNull { it.key == "vod:${movie.id}" }
                    MovieDetailPane(
                        movie = movie,
                        resumePositionMs = entry?.positionMs ?: 0L,
                        resumeDurationMs = entry?.durationMs ?: 0L,
                        favorite = favorites.contains("vod:${movie.id}"),
                        onPlay = {
                            startPlayback(PlaybackRequests.movie(movie), movie.id)
                        },
                        onToggleFavorite = {
                            favorites = favoritesStore.toggle(source.id, "vod:${movie.id}")
                        },
                        onBack = { closeDetail(movie.id) },
                        focusRestore = restore,
                    )
                }

                else -> when (section) {
                    LibrarySection.HOME -> HomePane(
                        source = source,
                        onArtwork = { homeArtwork = it },
                        live = live,
                        movies = movies,
                        series = series,
                        favorites = favorites,
                        continueWatching = continueWatching,
                        onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                        onPlay = { request -> startPlayback(request, null) },
                        onOpenSeries = { seriesSummary, episodeId ->
                            openSeriesDetail(seriesSummary, episodeId)
                        },
                        onOpenSection = {
                            section = it
                            restore = FocusRestoreRequest()
                        },
                    )

                    LibrarySection.LIVE -> LivePane(
                        state = live,
                        guide = guide,
                        favorites = favorites,
                        uiState = liveFilter,
                        onUiStateChange = { liveFilter = it },
                        onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                        onPlay = { channel: Channel -> playChannel(channel) },
                        onRetry = viewModel::retryLive,
                        onOpenGuide = {
                            section = LibrarySection.GUIDE
                            restore = FocusRestoreRequest()
                        },
                        focusRestore = restore,
                        refresh = catalogRefresh,
                        sort = channelSort(liveFilter.sort),
                        onSortChange = { chosen ->
                            liveFilter = liveFilter.copy(sort = chosen)
                            settings.liveSort = chosen
                        },
                    )

                    LibrarySection.MOVIES -> CatalogPane(
                        title = stringResource(R.string.nav_movies),
                        state = movies,
                        emptyMessage = stringResource(R.string.catalog_empty_movies),
                        emptyHint = stringResource(R.string.catalog_empty_movies_hint),
                        favoriteScope = "vod",
                        groupScope = GroupScope.MOVIES,
                        favorites = favorites,
                        onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                        onRetry = viewModel::retryMovies,
                        itemKey = { it.id },
                        itemTitle = { it.name },
                        itemSubtitle = { movie: Movie ->
                            listOfNotNull(
                                movie.year,
                                formatRating(movie.rating)?.let { rating -> "★ $rating" },
                            ).joinToString(" · ").ifBlank { movie.groupTitle }
                        },
                        itemImage = { it.logoUrl },
                        itemGroup = { it.groupTitle },
                        itemRating = { movie: Movie -> formatRating(movie.rating) },
                        itemPlot = { movie: Movie -> movie.plot },
                        itemMeta = { movie: Movie ->
                            listOf(movie.year, formatRuntimeLabel(movie.duration), movie.genre)
                        },
                        onItemClick = { movie: Movie -> openMovieDetail(movie) },
                        uiState = movieFilter,
                        onUiStateChange = { movieFilter = it },
                        searchHint = stringResource(R.string.catalog_search_movies),
                        testTagPrefix = "movie",
                        focusRestore = restore,
                        refresh = catalogRefresh,
                        sort = movieSort(movieFilter.sort),
                        onSortChange = { chosen ->
                            movieFilter = movieFilter.copy(sort = chosen)
                            settings.movieSort = chosen
                        },
                    )

                    LibrarySection.SERIES -> CatalogPane(
                        title = stringResource(R.string.nav_series),
                        state = series,
                        emptyMessage = stringResource(R.string.catalog_empty_series),
                        emptyHint = stringResource(R.string.catalog_empty_series_hint),
                        favoriteScope = "series",
                        groupScope = GroupScope.SERIES,
                        favorites = favorites,
                        onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                        onRetry = viewModel::retrySeries,
                        itemKey = { it.id },
                        itemTitle = { it.name },
                        itemSubtitle = { summary: SeriesSummary ->
                            listOfNotNull(
                                summary.year?.takeIf { year -> year.isNotBlank() },
                                summary.groupTitle,
                            ).joinToString(" · ")
                        },
                        itemImage = { it.coverUrl },
                        itemGroup = { it.groupTitle },
                        itemRating = { summary: SeriesSummary -> formatRating(summary.rating) },
                        itemPlot = { summary: SeriesSummary -> summary.plot },
                        itemMeta = { summary: SeriesSummary -> listOf(summary.year) },
                        onItemClick = { summary: SeriesSummary -> openSeriesDetail(summary, null) },
                        uiState = seriesFilter,
                        onUiStateChange = { seriesFilter = it },
                        searchHint = stringResource(R.string.catalog_search_series),
                        testTagPrefix = "series",
                        focusRestore = restore,
                        refresh = catalogRefresh,
                        sort = seriesSort(seriesFilter.sort),
                        onSortChange = { chosen ->
                            seriesFilter = seriesFilter.copy(sort = chosen)
                            settings.seriesSort = chosen
                        },
                    )

                    LibrarySection.FAVORITES -> FavoritesPane(
                        source = source,
                        live = live,
                        movies = movies,
                        series = series,
                        favorites = favorites,
                        onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                        onPlay = { request -> startPlayback(request, null) },
                        onOpenSeries = { summary -> openSeriesDetail(summary, null) },
                        onOpenGroup = { scope, group ->
                            when (scope) {
                                GroupScope.LIVE -> {
                                    liveFilter = liveFilter.copy(category = group)
                                    section = LibrarySection.LIVE
                                }
                                GroupScope.MOVIES -> {
                                    movieFilter = movieFilter.copy(category = group)
                                    section = LibrarySection.MOVIES
                                }
                                GroupScope.SERIES -> {
                                    seriesFilter = seriesFilter.copy(category = group)
                                    section = LibrarySection.SERIES
                                }
                            }
                            restore = FocusRestoreRequest()
                        },
                        onOpenSection = {
                            section = it
                            restore = FocusRestoreRequest()
                        },
                        onKindSelected = { kind ->
                            when (kind) {
                                FavoriteKind.CHANNEL -> viewModel.ensureLive()
                                FavoriteKind.MOVIE -> viewModel.ensureMovies()
                                FavoriteKind.SERIES -> viewModel.ensureSeries()
                                FavoriteKind.GROUP -> Unit
                            }
                        },
                        liveOrder = liveFilter.sort,
                        movieOrder = movieFilter.sort,
                        seriesOrder = seriesFilter.sort,
                        // Changing the order here is the same setting the catalog uses, so the two
                        // lists can never disagree.
                        onSortChange = { kind, chosen ->
                            when (kind) {
                                FavoriteKind.CHANNEL -> {
                                    liveFilter = liveFilter.copy(sort = chosen)
                                    settings.liveSort = chosen
                                }
                                FavoriteKind.MOVIE -> {
                                    movieFilter = movieFilter.copy(sort = chosen)
                                    settings.movieSort = chosen
                                }
                                FavoriteKind.SERIES -> {
                                    seriesFilter = seriesFilter.copy(sort = chosen)
                                    settings.seriesSort = chosen
                                }
                                FavoriteKind.GROUP -> Unit
                            }
                        },
                    )

                    LibrarySection.GUIDE -> GuidePane(
                        live = live,
                        guide = guide,
                        favorites = favorites,
                        onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                        onPlayChannel = { channel -> playChannel(channel) },
                        onRefreshGuide = viewModel::refreshGuide,
                        selectedChannel = guideChannel,
                        epg = epg,
                        onSelectChannel = viewModel::selectGuideChannel,
                        onRetryLive = viewModel::retryLive,
                        onRetryEpg = viewModel::retryEpg,
                    )

                    LibrarySection.SEARCH -> SearchPane(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        live = live,
                        movies = movies,
                        series = series,
                        guide = guide,
                        onPlayChannel = { channel -> playChannel(channel) },
                        onOpenMovie = { movie -> openMovieDetail(movie) },
                        onOpenSeries = { summary -> openSeriesDetail(summary, null) },
                        focusRestore = restore,
                    )

                    LibrarySection.SETTINGS -> SettingsPane(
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
                            // Shortening the interval can make today's copy stale at once.
                            viewModel.refreshCatalogsIfStale()
                        },
                    )
                    }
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

/**
 * Full-bleed artwork behind the home screen, washed out towards the right and the bottom so the
 * rail, the hero copy and the poster rows stay readable. The tag is always present, even when the
 * provider sent no artwork and only the gradient remains.
 */
@Composable
private fun HomeArtwork(url: String?) {
    Box(modifier = Modifier.fillMaxSize().testTag("home_backdrop")) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to ArtworkScrim,
                        0.42f to ArtworkScrim.copy(alpha = 0.86f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.45f to Color.Transparent,
                        1f to Background.copy(alpha = 0.94f),
                    ),
                ),
        )
    }
}
