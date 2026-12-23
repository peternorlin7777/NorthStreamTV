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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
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
import com.northstream.tv.ui.components.AppBackdrop
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.components.SectionFade
import com.northstream.tv.ui.sources.XtreamLoginDialog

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
    /**
     * A profile was stored: an edit of the open profile, or a new profile added in settings. The
     * shell stores it and decides what to show - an added profile is never opened by itself.
     */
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

    // The workspace belongs to the connection it was opened with, not merely to the profile: an
    // edited profile must not keep the catalogs, account and guide of the old server (10.1).
    val workspace = source.workspaceKey()
    val viewModel: LibraryViewModel = viewModel(
        key = "library_$workspace",
        factory = remember(workspace, repository) { LibraryViewModelFactory(source, repository) },
    )

    // The catalogs, the guide and the EPG are collected by the section that shows them (see the
    // section composables below), so a guide update or an EPG tick recomposes that section and not
    // this workspace, the rail or the sections that are not on screen.

    // The workspace opens on the favourites: that is where a viewer's saved channels, movies and
    // series are, and it is a single D-pad step from the parts of the catalog they browse onwards
    // from. Switching sections is a rail press, so the rest of the app is unchanged.
    var section by remember(source.id) { mutableStateOf(LibrarySection.FAVORITES) }
    var favorites by remember(source.id) { mutableStateOf(favoritesStore.load(source.id)) }
    // One stable snapshot per favourite change: the panes take this instead of the raw set, so a
    // recomposition that does not touch favourites can skip them.
    val favoriteKeys = remember(favorites) { FavoriteKeys(favorites) }
    var continueWatching by remember(source.id) {
        mutableStateOf(continueWatchingStore.resumable(source.id))
    }
    // The home row choice belongs to the profile and is stored by its id, so a profile switch
    // reads the other profile's value. The saved positions are never part of this switch.
    var showContinueWatching by remember(source.id) {
        mutableStateOf(settings.showContinueWatching(source.id))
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
    // The rail claims the focus when the workspace opens. A detail pane is different: closing it
    // returns the viewer to the card that opened it, so the rail must not race that request.
    var railFocusOnEnter by remember(source.id) { mutableStateOf(true) }
    // The key of the item that opened the detail pane. Catalog posters and search hits name the
    // same movie differently ("<id>" and "search_movie_<id>"), so the pane cannot work this out
    // from the movie alone: it is remembered when the pane opens.
    var detailFocusKey by remember(source.id) { mutableStateOf<String?>(null) }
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

    /**
     * Starts a channel and lets the player zap through the channels the viewer was shown.
     *
     * Live hands over its filtered and sorted list, so a channel key in the player cannot reach a
     * channel the filter hid. The guide and the other screens have no such list and keep the
     * provider's complete order.
     */
    fun playChannel(
        channel: Channel,
        channels: List<Channel> = viewModel.live.value.valueOrNull()?.items.orEmpty(),
    ) {
        startPlayback(
            request = PlaybackRequests.live(source, channel),
            focusKey = channel.id,
            liveChannels = channels,
            liveIndex = channels.indexOfFirst { it.id == channel.id },
        )
    }

    fun closeDetail(focusKey: String?) {
        openMovie = null
        viewModel.closeMoviePlot()
        openSeries = null
        seriesAutoplayEpisodeId = null
        railFocusOnEnter = false
        // The key remembered when the pane opened wins: a search hit and a catalog poster name
        // the same title differently, and only the pane that opened knows which one it was.
        restore = FocusRestoreRequest(detailFocusKey ?: focusKey, restore.token + 1)
    }

    fun openSeriesDetail(summary: SeriesSummary, episodeId: String?, focusKey: String? = null) {
        seriesAutoplayEpisodeId = episodeId
        openSeries = summary
        openMovie = null
        detailFocusKey = focusKey ?: summary.id
        // A previous detail's focus key must not leak into this pane.
        restore = FocusRestoreRequest()
    }

    fun openMovieDetail(movie: Movie, focusKey: String? = null) {
        openMovie = movie
        openSeries = null
        detailFocusKey = focusKey ?: movie.id
        restore = FocusRestoreRequest()
    }

    // Only the section being looked at is read: a catalog the viewer never opens is never parsed.
    // Favoriter starts on its Kanaler chip and asks for Filmer or Serier when that chip is picked.
    //
    // The view model is a key too: a profile switch replaces it without this composable leaving
    // composition, so a key of `section` alone would keep these effects (and their collectors)
    // working for the profile that was just closed.
    LaunchedEffect(section, viewModel) {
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

    // The guide feeds both the grid and the Live-TV mini EPG; it is loaded once per profile, and
    // asked for again whenever the live catalog changes while a guide section is on screen. The
    // catalog is collected in this effect, not in composition, so a new channel list does not
    // recompose the workspace.
    LaunchedEffect(section, viewModel) {
        if (section == LibrarySection.GUIDE || section == LibrarySection.LIVE || section == LibrarySection.SEARCH) {
            viewModel.live.collect { viewModel.loadGuide() }
        }
    }

    // Hem rebuilds "Fortsätt titta" when the live catalog arrives, so a resume entry resolves to
    // the channel it belongs to. Also a coroutine subscription, for the same reason.
    LaunchedEffect(section, viewModel) {
        if (section == LibrarySection.HOME) {
            viewModel.live.collect { continueWatching = continueWatchingStore.resumable(source.id) }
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
            .onKeyEvent { event -> typeToSearch(event) },
    ) {
        // One backdrop for the whole workspace: the home screen's artwork when there is any,
        // otherwise the shared ink gradient. The tag stays because the home screen is tested on it.
        AppBackdrop(
            artworkUrl = if (showArtwork) homeArtwork else null,
            testTag = "home_backdrop",
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 0.dp, end = 24.dp, top = 20.dp, bottom = 20.dp),
        ) {
            if (!detailOpen) {
                SideNav(
                    source = source,
                    section = section,
                    favoritesCount = favoriteKeys.size,
                    requestFocusOnEnter = railFocusOnEnter,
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
                // A section change fades its content in on one tree, so navigation feels soft
                // without ever duplicating focus targets.
                SectionFade(
                    key = when {
                        summary != null -> "series:${summary.id}"
                        movie != null -> "movie:${movie.id}"
                        else -> section.name
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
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
                    // Reading (and JSON-decoding) the resume store inside composition made every
                    // recomposition of the workspace — a guide update, an EPG tick, a favourite —
                    // decode the same payload again while the movie pane was open. The stored
                    // entry only has to be looked up again when the movie or the resume list
                    // changes; the list is refreshed when playback closes and when Hem opens.
                    val entry = remember(movie.id, continueWatching) {
                        continueWatchingStore.load(source.id)
                            .firstOrNull { it.key == "vod:${movie.id}" }
                    }
                    // The description is not in the catalog row: it is fetched from this film's
                    // own `get_vod_info` the moment the pane opens.
                    LaunchedEffect(movie.id) { viewModel.loadMoviePlot(movie) }
                    val plot = (viewModel.moviePlot.collectAsState().value as? Loadable.Ready)?.value
                    MovieDetailPane(
                        movie = movie,
                        plot = plot,
                        resumePositionMs = entry?.positionMs ?: 0L,
                        resumeDurationMs = entry?.durationMs ?: 0L,
                        favorite = favorites.contains("vod:${movie.id}"),
                        onPlay = {
                            startPlayback(PlaybackRequests.movie(source, movie), movie.id)
                        },
                        onToggleFavorite = {
                            favorites = favoritesStore.toggle(source.id, "vod:${movie.id}")
                        },
                        onBack = { closeDetail(movie.id) },
                        focusRestore = restore,
                    )
                }

                else -> when (section) {
                    LibrarySection.HOME -> HomeSection(viewModel) { live, movies, series ->
                        HomePane(
                            source = source,
                            onArtwork = { homeArtwork = it },
                            live = live,
                            movies = movies,
                            series = series,
                            favorites = favoriteKeys,
                            continueWatching = continueWatching,
                            showContinueWatching = showContinueWatching,
                            onToggleFavorite = { key ->
                                favorites = favoritesStore.toggle(source.id, key)
                            },
                            onPlay = { request -> startPlayback(request, null) },
                            onOpenSeries = { seriesSummary, episodeId ->
                                openSeriesDetail(seriesSummary, episodeId)
                            },
                            onOpenSection = {
                                section = it
                                restore = FocusRestoreRequest()
                            },
                            focusRestore = restore,
                        )
                    }

                    LibrarySection.LIVE -> LiveSection(viewModel) { live, guide, refresh ->
                        LivePane(
                            state = live,
                            guide = guide,
                            favorites = favoriteKeys,
                            uiState = liveFilter,
                            onUiStateChange = { liveFilter = it },
                            onToggleFavorite = { key ->
                                favorites = favoritesStore.toggle(source.id, key)
                            },
                            onPlay = { channel: Channel, visible: List<Channel> ->
                                playChannel(channel, visible)
                            },
                            onRetry = viewModel::retryLive,
                            onOpenGuide = {
                                section = LibrarySection.GUIDE
                                restore = FocusRestoreRequest()
                            },
                            focusRestore = restore,
                            refresh = refresh,
                            sort = channelSort(liveFilter.sort),
                            onSortChange = { chosen ->
                                liveFilter = liveFilter.copy(sort = chosen)
                                settings.liveSort = chosen
                            },
                        )
                    }

                    LibrarySection.MOVIES -> CatalogSection(viewModel, viewModel.movies) { movies, refresh ->
                        CatalogPane(
                            title = stringResource(R.string.nav_movies),
                            state = movies,
                            emptyMessage = stringResource(R.string.catalog_empty_movies),
                            emptyHint = stringResource(R.string.catalog_empty_movies_hint),
                            favoriteScope = "vod",
                            groupScope = GroupScope.MOVIES,
                            favorites = favoriteKeys,
                            onToggleFavorite = { key ->
                                favorites = favoritesStore.toggle(source.id, key)
                            },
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
                            // The description is not on the catalog row: it is fetched when a
                            // film is opened, and the hero shows it again for that same film.
                            itemPlot = { movie: Movie -> viewModel.plotFor(movie) },

                            itemMeta = { movie: Movie ->
                                listOf(movie.year, formatRuntimeLabel(movie.duration), movie.genre)
                            },
                            onItemClick = { movie: Movie -> openMovieDetail(movie) },
                            uiState = movieFilter,
                            onUiStateChange = { movieFilter = it },
                            searchHint = stringResource(R.string.catalog_search_movies),
                            testTagPrefix = "movie",
                            focusRestore = restore,
                            refresh = refresh,
                            sort = movieSort(movieFilter.sort),
                            onSortChange = { chosen ->
                                movieFilter = movieFilter.copy(sort = chosen)
                                settings.movieSort = chosen
                            },
                        )
                    }

                    LibrarySection.SERIES -> CatalogSection(viewModel, viewModel.series) { series, refresh ->
                        CatalogPane(
                            title = stringResource(R.string.nav_series),
                            state = series,
                            emptyMessage = stringResource(R.string.catalog_empty_series),
                            emptyHint = stringResource(R.string.catalog_empty_series_hint),
                            favoriteScope = "series",
                            groupScope = GroupScope.SERIES,
                            favorites = favoriteKeys,
                            onToggleFavorite = { key ->
                                favorites = favoritesStore.toggle(source.id, key)
                            },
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
                            itemRating = { summary: SeriesSummary ->
                                formatRating(summary.rating)
                            },
                            itemPlot = { summary: SeriesSummary -> summary.plot },
                            itemMeta = { summary: SeriesSummary -> listOf(summary.year) },
                            onItemClick = { summary: SeriesSummary ->
                                openSeriesDetail(summary, null)
                            },
                            uiState = seriesFilter,
                            onUiStateChange = { seriesFilter = it },
                            searchHint = stringResource(R.string.catalog_search_series),
                            testTagPrefix = "series",
                            focusRestore = restore,
                            refresh = refresh,
                            sort = seriesSort(seriesFilter.sort),
                            onSortChange = { chosen ->
                                seriesFilter = seriesFilter.copy(sort = chosen)
                                settings.seriesSort = chosen
                            },
                        )
                    }

                    LibrarySection.FAVORITES -> FavoritesSection(viewModel) { live, movies, series ->
                        FavoritesPane(
                            source = source,
                            live = live,
                            movies = movies,
                            series = series,
                            favorites = favoriteKeys,
                            onToggleFavorite = { key ->
                                favorites = favoritesStore.toggle(source.id, key)
                            },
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
                            // Changing the order here is the same setting the catalog uses, so the
                            // two lists can never disagree.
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
                    }

                    LibrarySection.GUIDE -> GuideSection(viewModel) { live, guide, guideChannel, epg ->
                        GuidePane(
                            live = live,
                            guide = guide,
                            favorites = favoriteKeys,
                            onToggleFavorite = { key ->
                                favorites = favoritesStore.toggle(source.id, key)
                            },
                            onPlayChannel = { channel -> playChannel(channel) },
                            onRefreshGuide = viewModel::refreshGuide,
                            selectedChannel = guideChannel,
                            epg = epg,
                            onSelectChannel = viewModel::selectGuideChannel,
                            onRetryLive = viewModel::retryLive,
                            onRetryEpg = viewModel::retryEpg,
                        )
                    }

                    LibrarySection.SEARCH -> SearchSection(viewModel) { live, movies, series, guide ->
                        SearchPane(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            live = live,
                            movies = movies,
                            series = series,
                            guide = guide,
                            onPlayChannel = { channel -> playChannel(channel) },
                            onOpenMovie = { movie ->
                                openMovieDetail(movie, "search_movie_${movie.id}")
                            },
                            onOpenSeries = { summary ->
                                openSeriesDetail(summary, null, "search_series_${summary.id}")
                            },
                            focusRestore = restore,
                        )
                    }

                    LibrarySection.SETTINGS -> SettingsSection(viewModel) { account ->
                        val catalogsLoading by viewModel.catalogsLoading.collectAsState()
                        SettingsPane(
                            source = source,
                            account = account,
                            favoritesCount = favoriteKeys.size,
                            versionName = versionName,
                            onRetryAccount = viewModel::retryAccount,
                            onEditProfile = { editingProfile = true },
                            connectionTester = connectionTester,
                            onAddProfile = onProfileSaved,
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
                            showContinueWatching = showContinueWatching,
                            onShowContinueWatchingChange = { visible ->
                                // Only the visibility is stored per profile. The saved positions
                                // stay in the store and are shown again when this is turned on.
                                settings.setShowContinueWatching(source.id, visible)
                                showContinueWatching = visible
                            },
                            refreshIntervalHours = refreshIntervalHours,
                            onRefreshIntervalChange = { hours ->
                                settings.refreshIntervalHours = hours
                                refreshIntervalHours = hours
                                // Shortening the interval can make today's copy stale.
                                viewModel.refreshCatalogsIfStale()
                            },
                            catalogsLoading = catalogsLoading,
                        )
                    }
                    }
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


