package com.northstream.tv.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.northstream.tv.R
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.PlaybackSession
import com.northstream.tv.ui.components.AppBackdrop
import com.northstream.tv.ui.components.SectionFade
import com.northstream.tv.ui.library.CatalogSection
import com.northstream.tv.ui.library.CatalogUiState
import com.northstream.tv.ui.library.HomeSection
import com.northstream.tv.ui.library.LiveSection
import com.northstream.tv.ui.library.LibraryViewModel
import com.northstream.tv.ui.library.LibraryViewModelFactory
import com.northstream.tv.ui.library.workspaceKey
import com.northstream.tv.ui.library.SearchSection
import com.northstream.tv.ui.library.SettingsSection
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.movieSort
import com.northstream.tv.ui.library.seriesSort
import com.northstream.tv.ui.library.valueOrNull
import com.northstream.tv.ui.sources.XtreamLoginDialog
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Background
import com.northstream.tv.ui.theme.Divider
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type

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
 * The bottom bar holds the five everyday destinations, sized for a thumb (60 dp) with the active
 * destination marked by colour and a short indicator rather than by a Material tint. Settings live
 * behind the gear in the top bar. Movie and series details take over the whole screen, and the
 * player above them is owned by the shell so closing playback returns to exactly the tab and
 * filter the viewer left.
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
    val settings = catalogSettings ?: remember(context) { CatalogSettings(context) }

    // Same identity as the TV workspace: an edited connection gets its own workspace (10.1).
    val workspace = source.workspaceKey()
    val viewModel: LibraryViewModel = viewModel(
        key = "library_$workspace",
        factory = remember(workspace, repository) { LibraryViewModelFactory(source, repository) },
    )

    // Each tab reads its own flows (see the section composables in the library package), so a
    // guide, EPG or catalog update redraws that tab and not the phone shell or the other tabs.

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

    // Focus bookkeeping for keyboard and D-pad: which card was left, and a token that tells the
    // catalog to put focus back on it when a detail view closes (the same idea as the television
    // shell's restore tokens, kept local to the two grids with detail views).
    var movieFocusKey by remember(source.id) { mutableStateOf<String?>(null) }
    var seriesFocusKey by remember(source.id) { mutableStateOf<String?>(null) }
    var homeFocusKey by remember(source.id) { mutableStateOf<String?>(null) }
    var searchFocusKey by remember(source.id) { mutableStateOf<String?>(null) }
    var focusRestoreToken by remember(source.id) { mutableIntStateOf(0) }
    val settingsGearFocus = remember { FocusRequester() }
    val settingsRailFocus = remember { FocusRequester() }
    var settingsFromRail by remember(source.id) { mutableStateOf(false) }
    var settingsCloseToken by remember(source.id) { mutableIntStateOf(0) }

    var seriesAutoplayEpisodeId by remember(source.id) { mutableStateOf<String?>(null) }

    fun closeMovie() {
        openMovie = null
        focusRestoreToken++
    }

    fun closeSeries() {
        openSeries = null
        seriesAutoplayEpisodeId = null
        focusRestoreToken++
    }

    fun closeSettings() {
        settingsOpen = false
        settingsCloseToken++
    }

    // Settings is a whole view, so its return target is the control that opened it: the gear in the
    // top bar on a phone, the rail's own settings item on a tablet. That control is recomposed when
    // the view closes, so the request is retried until the requester is attached again.
    LaunchedEffect(settingsCloseToken) {
        if (settingsCloseToken == 0) return@LaunchedEffect
        val requester = if (settingsFromRail) settingsRailFocus else settingsGearFocus
        repeat(60) {
            withFrameNanos { }
            if (runCatching { requester.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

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
        val channels = viewModel.live.value.valueOrNull()?.items.orEmpty()
        startPlayback(
            request = PlaybackRequests.live(source, channel),
            liveChannels = channels,
            liveIndex = channels.indexOfFirst { it.id == channel.id },
        )
    }

    // Only the sections the viewer opens are read; Home and Search need all three.
    //
    // The view model is a key too: a profile switch replaces it without this composable leaving
    // composition, so a key of `tab` alone would keep these effects working for the closed profile.
    LaunchedEffect(tab, viewModel) {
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

    // The mini EPG on Live needs the guide; the flow is collected in this effect, not in
    // composition, so the arriving channel list does not recompose the phone shell.
    LaunchedEffect(tab, viewModel) {
        if (tab == MobileTab.LIVE) viewModel.live.collect { viewModel.loadGuide() }
    }

    val movie = openMovie
    val summary = openSeries
    val detailOpen = movie != null || summary != null

    BackHandler(enabled = !detailOpen) {
        when {
            settingsOpen -> closeSettings()
            tab != MobileTab.HOME -> tab = MobileTab.HOME
            else -> onBack()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // The window, not the device, decides the shell: rotation, split-screen and a resized
        // desktop window all produce a different [MobileLayout] without restarting anything.
        val layout = remember(maxWidth, maxHeight) {
            mobileLayoutFor(maxWidth.value, maxHeight.value)
        }
        val railVisible = layout.navigationRail && !detailOpen && !settingsOpen
        val railWidth = if (railVisible) MobileNavRailWidth else 0.dp

        // Wide windows get the content centred instead of stretched: the side inset is whatever
        // the window has left over once the rail and the content column have taken theirs.
        val sideInset = if (layout.contentMaxWidthDp > 0f) {
            ((maxWidth - railWidth).value - layout.contentMaxWidthDp)
                .coerceAtLeast(0f)
                .coerceAtMost(maxWidth.value / 2f)
                .dp
        } else {
            0.dp
        }

        // One backdrop for the whole phone workspace: the same ink gradient the television uses,
        // so the two layouts read as one product.
        AppBackdrop()

        if (railVisible) {
            MobileNavRail(
                tab = tab,
                onSelect = { tab = it },
                onSettings = {
                    settingsFromRail = true
                    settingsOpen = true
                },
                settingsFocus = settingsRailFocus,
            )
        }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = railWidth)
                .padding(horizontal = sideInset),
            containerColor = Color.Transparent,
            topBar = {
                MobileTopBar(
                    title = when {
                        settingsOpen -> stringResource(R.string.settings_title)
                        movie != null -> movie.name
                        summary != null -> summary.name
                        else -> source.name
                    },
                    // A short window has no room for a second line of chrome.
                    subtitle = when {
                        layout.compactHeight -> null
                        settingsOpen || movie != null || summary != null -> null
                        else -> stringResource(R.string.app_name)
                    },
                    onBack = when {
                        settingsOpen -> ({ closeSettings() })
                        movie != null -> ({ closeMovie() })
                        summary != null -> ({ closeSeries() })
                        else -> null
                    },
                    onSettings = if (settingsOpen || movie != null || summary != null) {
                        null
                    } else {
                        ({
                            settingsFromRail = false
                            settingsOpen = true
                        })
                    },
                    settingsFocus = settingsGearFocus,
                )
            },
            bottomBar = {
                // A tablet has the rail, so the bottom bar would only repeat it.
                if (!detailOpen && !settingsOpen && !layout.navigationRail) {
                    MobileNavBar(tab = tab, onSelect = { tab = it })
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
            ) {
                SectionFade(
                    key = when {
                        summary != null -> "series_${summary.id}"
                        movie != null -> "movie_${movie.id}"
                        settingsOpen -> "settings"
                        else -> "tab_${tab.name}"
                    },
                ) {
                    when {
                        summary != null -> MobileSeriesDetailScreen(
                            source = source,
                            series = summary,
                            repository = repository,
                            continueWatching = continueWatching,
                            favorite = favorites.contains("series:${summary.id}"),
                            onToggleFavorite = { toggleFavorite("series:${summary.id}") },
                            onBack = { closeSeries() },
                            onPlay = { request -> startPlayback(request) },
                            autoplayEpisodeId = seriesAutoplayEpisodeId,
                            onAutoplayConsumed = { seriesAutoplayEpisodeId = null },
                            modifier = Modifier.fillMaxSize(),
                            wide = layout.twoPaneDetail,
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
                                onBack = { closeMovie() },
                                modifier = Modifier.fillMaxSize(),
                                wide = layout.twoPaneDetail,
                            )
                        }

                        settingsOpen -> SettingsSection(viewModel) { account ->
                            MobileSettingsScreen(
                                source = source,
                                account = account,
                                favoritesCount = favorites.size,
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
                                refreshIntervalHours = refreshIntervalHours,
                                onRefreshIntervalChange = { hours ->
                                    settings.refreshIntervalHours = hours
                                    refreshIntervalHours = hours
                                    viewModel.refreshCatalogsIfStale()
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        else -> when (tab) {
                            MobileTab.HOME -> HomeSection(viewModel) { live, movies, series ->
                                MobileHomeScreen(
                                    posterWidth = layout.railCardWidthDp.dp,
                                    channelWidth = layout.channelCardWidthDp.dp,
                                    focusRestoreToken = focusRestoreToken,
                                    focusRestoreKey = homeFocusKey,
                                    onItemFocused = { homeFocusKey = it },
                                    source = source,
                                    live = live,
                                    movies = movies,
                                    series = series,
                                    favorites = favorites,
                                    continueWatching = continueWatching,
                                    onToggleFavorite = ::toggleFavorite,
                                    onPlayChannel = ::playChannel,
                                    onPlayMovie = { item ->
                                        startPlayback(PlaybackRequests.movie(item))
                                    },
                                    onOpenSeries = { item, episodeId ->
                                        seriesAutoplayEpisodeId = episodeId
                                        openSeries = item
                                        openMovie = null
                                    },
                                    onOpenLive = { tab = MobileTab.LIVE },
                                    onOpenMovies = { tab = MobileTab.MOVIES },
                                    onOpenSeriesTab = { tab = MobileTab.SERIES },
                                )
                            }

                            MobileTab.LIVE -> LiveSection(viewModel) { live, guide, refresh ->
                                MobileLiveScreen(
                                    compactHeader = layout.compactHeight,
                                    state = live,
                                    guide = guide,
                                    favorites = favorites,
                                    uiState = liveFilter,
                                    onUiStateChange = { liveFilter = it },
                                    onToggleFavorite = ::toggleFavorite,
                                    onPlay = ::playChannel,
                                    onRetry = viewModel::retryLive,
                                    refresh = refresh,
                                )
                            }

                            MobileTab.MOVIES -> CatalogSection(
                                viewModel = viewModel,
                                state = viewModel.movies,
                            ) { movies, refresh ->
                                MobileCatalogScreen(
                                    gridColumns = layout.gridColumns,
                                    compactHeader = layout.compactHeight,
                                    focusRestoreToken = focusRestoreToken,
                                    focusRestoreKey = movieFocusKey,
                                    onItemFocused = { movieFocusKey = it },
                                    title = stringResource(R.string.nav_movies),
                                    state = movies,
                                    emptyMessage = stringResource(R.string.catalog_empty_movies),
                                    emptyHint = stringResource(R.string.catalog_empty_movies_hint),
                                    favoriteScope = "vod",
                                    groupScope = GroupScope.MOVIES,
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
                                    refresh = refresh,
                                )
                            }

                            MobileTab.SERIES -> CatalogSection(
                                viewModel = viewModel,
                                state = viewModel.series,
                            ) { series, refresh ->
                                MobileCatalogScreen(
                                    gridColumns = layout.gridColumns,
                                    compactHeader = layout.compactHeight,
                                    focusRestoreToken = focusRestoreToken,
                                    focusRestoreKey = seriesFocusKey,
                                    onItemFocused = { seriesFocusKey = it },
                                    title = stringResource(R.string.nav_series),
                                    state = series,
                                    emptyMessage = stringResource(R.string.catalog_empty_series),
                                    emptyHint = stringResource(R.string.catalog_empty_series_hint),
                                    favoriteScope = "series",
                                    groupScope = GroupScope.SERIES,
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
                                    refresh = refresh,
                                )
                            }

                            MobileTab.SEARCH -> SearchSection(viewModel) { live, movies, series, _ ->
                                MobileSearchScreen(
                                    focusRestoreToken = focusRestoreToken,
                                    focusRestoreKey = searchFocusKey,
                                    onItemFocused = { searchFocusKey = it },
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
 * Phone top bar: profile/section title in the headline scale, with a 48 dp back circle and a 48 dp
 * settings circle. It fades into the backdrop instead of drawing a hard Material app bar.
 */
@Composable
private fun MobileTopBar(
    title: String,
    subtitle: String?,
    onBack: (() -> Unit)?,
    onSettings: (() -> Unit)?,
    settingsFocus: FocusRequester? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Background.copy(alpha = 0.96f), Background.copy(alpha = 0.55f)),
                ),
            )
            .padding(horizontal = Space.md, vertical = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        if (onBack != null) {
            CircleAction(
                icon = Icons.Filled.ArrowBack,
                description = stringResource(R.string.back),
                onClick = onBack,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = Type.headline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let {
                Text(
                    text = it.uppercase(),
                    style = Type.eyebrow.copy(letterSpacing = 1.4.sp),
                    color = TextMuted,
                    maxLines = 1,
                )
            }
        }
        if (onSettings != null) {
            CircleAction(
                icon = Icons.Filled.Settings,
                description = stringResource(R.string.nav_settings),
                onClick = onSettings,
                testTag = "mobile_open_settings",
                modifier = if (settingsFocus != null) {
                    Modifier.focusRequester(settingsFocus)
                } else {
                    Modifier
                },
            )
        }
    }
}

@Composable
private fun CircleAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    testTag: String? = null,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Glass)
            .border(1.dp, GlassEdge, CircleShape)
            .mobileFocusRing(CircleShape)
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = TextPrimary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Width of the permanent tablet rail. The workspace reserves exactly this much, so the content
 * column starts where the rail ends instead of sliding underneath it.
 */
private val MobileNavRailWidth = 88.dp

/**
 * Permanent rail for tablets and wide windows.
 *
 * Same five destinations and the same accent language as the bottom bar, turned on its side so the
 * extra width goes to content instead of a strip of chrome: rotating or resizing the window moves
 * the destination list, it does not change what a destination is. Settings sits at the bottom,
 * where the top bar's gear lives on a phone.
 */
@Composable
private fun MobileNavRail(
    tab: MobileTab,
    onSelect: (MobileTab) -> Unit,
    onSettings: () -> Unit,
    settingsFocus: FocusRequester? = null,
) {
    Row(
        modifier = Modifier
            .width(MobileNavRailWidth)
            .fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .weight(1f)
                .background(Glass)
                .padding(vertical = Space.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            MobileTab.values().forEach { item ->
                NavRailItem(
                    icon = item.icon,
                    label = stringResource(item.labelRes),
                    selected = tab == item,
                    onClick = { onSelect(item) },
                    testTag = "mobile_rail_${item.name.lowercase()}",
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            NavRailItem(
                icon = Icons.Filled.Settings,
                label = stringResource(R.string.nav_settings),
                selected = false,
                onClick = onSettings,
                testTag = "mobile_rail_settings",
                modifier = if (settingsFocus != null) {
                    Modifier.focusRequester(settingsFocus)
                } else {
                    Modifier
                },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(Divider),
        )
    }
}

@Composable
private fun NavRailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Radius.md)
    Column(
        modifier = modifier
            .width(72.dp)
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(if (selected) Accent.copy(alpha = 0.14f) else Color.Transparent)
            .mobileFocusRing(shape)
            .clickable(onClick = onClick)
            .padding(vertical = Space.sm)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) Accent else TextMuted,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.height(Space.xs))
        Text(
            text = label,
            style = Type.numeric.copy(
                fontSize = 10.sp,
                color = if (selected) Accent else TextMuted,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Bottom navigation: five 60 dp destinations, the active one in the accent colour with a short
 * indicator above the glyph. Selected state is shown by colour and position, never by hover.
 */
@Composable
private fun MobileNavBar(
    tab: MobileTab,
    onSelect: (MobileTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Glass),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Divider),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MobileTab.values().forEach { item ->
                val active = tab == item
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(vertical = Space.xs)
                        .clip(RoundedCornerShape(Radius.sm))
                        .mobileFocusRing(RoundedCornerShape(Radius.sm))
                        .clickable { onSelect(item) }
                        .testTag("mobile_tab_${item.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(Radius.pill))
                            .background(if (active) Accent else Color.Transparent),
                    )
                    Spacer(modifier = Modifier.height(Space.xs))
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = if (active) Accent else TextMuted,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = stringResource(item.labelRes),
                        style = Type.numeric.copy(
                            fontSize = 10.sp,
                            color = if (active) Accent else TextMuted,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
