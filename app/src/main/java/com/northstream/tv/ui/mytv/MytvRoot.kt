package com.northstream.tv.ui.mytv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.northstream.tv.R
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.local.FavoriteKind
import com.northstream.tv.data.local.MytvRecentSearchStore
import com.northstream.tv.data.local.MytvSourceStateStore
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.PlaybackSession
import com.northstream.tv.ui.library.HomeSection
import com.northstream.tv.ui.library.LibraryViewModel
import com.northstream.tv.ui.library.LibraryViewModelFactory
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.SearchSection
import com.northstream.tv.ui.library.SettingsSection
import com.northstream.tv.ui.library.valueOrNull
import com.northstream.tv.ui.library.workspaceKey
import kotlinx.coroutines.launch

/** The five tabs of the bottom navigation, in MYTVOnline+ order. */
enum class MytvTab(val tag: String) {
    HOME("home"),
    LIVE("live"),
    LIBRARY("library"),
    CONTINUE("continue"),
    FAVORITES("favorites"),
}

/** Every screen that takes over the workspace above the tabs during this profile's session. */
private sealed interface MytvRoute {
    data object Tabs : MytvRoute
    data object Search : MytvRoute
    data object Settings : MytvRoute
    data object SourcesManager : MytvRoute
    data object Prefs : MytvRoute
    data object Groups : MytvRoute
    data object EpgInfo : MytvRoute
    data object Backup : MytvRoute
    data object EditPortal : MytvRoute
    data object InfoAudio : MytvRoute
    data object InfoPlayback : MytvRoute
    data object InfoParental : MytvRoute
    data object InfoHelp : MytvRoute
}

/**
 * The MYTVOnline+-shaped workspace for one Xtream profile.
 *
 * It sits on exactly the same objects as the old phone workspace: the same [LibraryViewModel]
 * (same key, same factory, same cached repository), the same `FavoritesStore`,
 * `ContinueWatchingStore`, `CatalogSettings`, `SourceStore` and `PlaybackSession`. Only the
 * presentation and the navigation shell are new. The five bottom tabs are Home, Live-TV,
 * Filmer/Serier (VOD / TV Serier), Fortsätt titta and Favoriter, drawn as icons only with the
 * active tab in cyan; the Favorites star is filled white when active. The bottom bar is hidden
 * while a detail, search or settings screen is open.
 *
 * This file owns the session state and the routing; the tab bodies live in `MytvRootTabs.kt`.
 */
@Composable
fun MytvRoot(
    source: PlaylistSource,
    repository: ContentRepository,
    container: AppContainer,
    sources: List<PlaylistSource>,
    onBack: () -> Unit,
    onPlay: (PlaybackSession) -> Unit,
    onOpenDemo: () -> Unit,
    onProfileSaved: (PlaylistSource) -> Unit,
    onProfileDeleted: () -> Unit,
    onDeleteSource: (PlaylistSource) -> Unit,
    onSwitchProfile: (PlaylistSource) -> Unit,
    onReloadSources: () -> Unit,
    playbackClosedToken: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val settings = remember(container) { container.catalogSettings }
    val favoritesStore = container.favoritesStore
    val continueWatchingStore = container.continueWatchingStore
    val sourceStateStore = remember(context) { MytvSourceStateStore(context) }
    val recentStore = remember(context) { MytvRecentSearchStore(context) }
    val connectionTester = remember(container) { container.connectionTester() }
    val scope = rememberCoroutineScope()

    val workspace = source.workspaceKey()
    val viewModel: LibraryViewModel = viewModel(
        key = "library_$workspace",
        factory = remember(workspace, repository) { LibraryViewModelFactory(source, repository) },
    )

    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    var tab by remember(source.id) { mutableStateOf(MytvTab.HOME) }
    var route by remember(source.id) { mutableStateOf<MytvRoute>(MytvRoute.Tabs) }
    var favoritesKind by remember(source.id) { mutableStateOf(FavoriteKind.CHANNEL) }
    var libraryKind by remember(source.id) { mutableStateOf(MytvLibraryKind.MOVIE) }
    var movieGroup by remember(source.id) { mutableStateOf<String?>(null) }
    var seriesGroup by remember(source.id) { mutableStateOf<String?>(null) }
    var searchQuery by remember(source.id) { mutableStateOf("") }
    var openMovie by remember(source.id) { mutableStateOf<Movie?>(null) }
    var openSeries by remember(source.id) { mutableStateOf<SeriesSummary?>(null) }
    var seriesAutoplayEpisodeId by remember(source.id) { mutableStateOf<String?>(null) }
    var tmdbMovies by remember(source.id) { mutableStateOf(true) }
    var tmdbSeries by remember(source.id) { mutableStateOf(true) }

    var favorites by remember(source.id) { mutableStateOf(favoritesStore.load(source.id)) }
    var continueWatching by remember(source.id) {
        mutableStateOf(continueWatchingStore.resumable(source.id))
    }
    var showContinue by remember(source.id) {
        mutableStateOf(settings.showContinueWatching(source.id))
    }
    var refreshIntervalHours by remember(source.id) { mutableStateOf(settings.refreshIntervalHours) }
    var recents by remember(source.id) { mutableStateOf(recentStore.load(source.id)) }
    var disabledSourceIds by remember(context) { mutableStateOf(sourceStateStore.disabledIds()) }
    var movieSortChosen by remember(source.id) { mutableStateOf(settings.movieSort) }
    var seriesSortChosen by remember(source.id) { mutableStateOf(settings.seriesSort) }
    var editTarget by remember(source.id) { mutableStateOf<PlaylistSource?>(null) }
    var editReturn by remember(source.id) { mutableStateOf<MytvRoute>(MytvRoute.Settings) }
    var managerNote by remember(source.id) { mutableStateOf<String?>(null) }

    var closedTokenSeen by remember(source.id) { mutableIntStateOf(playbackClosedToken) }
    LaunchedEffect(playbackClosedToken) {
        if (playbackClosedToken != closedTokenSeen) {
            closedTokenSeen = playbackClosedToken
            continueWatching = continueWatchingStore.resumable(source.id)
        }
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

    fun closeMovie() {
        openMovie = null
        viewModel.closeMoviePlot()
    }

    fun closeSeries() {
        openSeries = null
        seriesAutoplayEpisodeId = null
    }

    fun openLibrary(kind: MytvLibraryKind, group: String?) {
        libraryKind = kind
        if (kind == MytvLibraryKind.SERIES) {
            seriesGroup = group
        } else {
            movieGroup = group
        }
        tab = MytvTab.LIBRARY
    }

    fun openFavoriteGroup(kind: FavoriteKind, name: String) {
        when (val target = mytvGroupTarget(kind, name)) {
            MytvGroupTarget.Live -> tab = MytvTab.LIVE
            is MytvGroupTarget.Library -> openLibrary(target.kind, target.group)
        }
    }

    LaunchedEffect(tab, libraryKind, viewModel) {
        when (tab) {
            MytvTab.HOME, MytvTab.CONTINUE, MytvTab.FAVORITES -> {
                viewModel.ensureLive()
                viewModel.ensureMovies()
                viewModel.ensureSeries()
            }

            MytvTab.LIVE -> viewModel.ensureLive()
            MytvTab.LIBRARY -> if (libraryKind == MytvLibraryKind.SERIES) {
                viewModel.ensureSeries()
            } else {
                viewModel.ensureMovies()
            }
        }
    }

    fun goBackFromRoute() {
        route = when (route) {
            MytvRoute.Tabs -> MytvRoute.Tabs
            MytvRoute.Search, MytvRoute.Settings -> MytvRoute.Tabs
            MytvRoute.EditPortal -> {
                editTarget = null
                editReturn
            }

            else -> MytvRoute.Settings
        }
    }

    BackHandler(enabled = true) {
        when {
            route != MytvRoute.Tabs -> goBackFromRoute()
            openMovie != null -> closeMovie()
            openSeries != null -> closeSeries()
            tab != MytvTab.HOME -> tab = MytvTab.HOME
            else -> onBack()
        }
    }

    Box(modifier = modifier.fillMaxSize().background(MytvColors.Black)) {
        when (route) {
            MytvRoute.Tabs -> {
                Column(modifier = Modifier.fillMaxSize().background(MytvColors.Black)) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        when (tab) {
                            MytvTab.HOME -> MytvHomeTab(
                                viewModel = viewModel,
                                sourceName = source.name,
                                continueWatching = continueWatching,
                                showContinue = showContinue,
                                favorites = favorites,
                                tmdbMovies = tmdbMovies,
                                tmdbSeries = tmdbSeries,
                                onTmdbMoviesChange = { tmdbMovies = it },
                                onTmdbSeriesChange = { tmdbSeries = it },
                                onOpenSettings = { route = MytvRoute.Settings },
                                onOpenSearch = { route = MytvRoute.Search },
                                onPlayMovie = { movie ->
                                    startPlayback(PlaybackRequests.movie(source, movie))
                                },
                                onPlayChannel = ::playChannel,
                                onOpenMovie = { movie -> openMovie = movie },
                                onOpenSeries = { item ->
                                    seriesAutoplayEpisodeId = null
                                    openSeries = item
                                },
                                onResumeSeries = { item, episodeId ->
                                    seriesAutoplayEpisodeId = episodeId
                                    openSeries = item
                                },
                                onOpenLibrary = { isSeries, group ->
                                    openLibrary(
                                        if (isSeries) {
                                            MytvLibraryKind.SERIES
                                        } else {
                                            MytvLibraryKind.MOVIE
                                        },
                                        group,
                                    )
                                },
                            )

                            MytvTab.LIVE -> MytvLiveScreen(
                                viewModel = viewModel,
                                favorites = favorites,
                                onToggleFavorite = ::toggleFavorite,
                                onPlay = { channel, channels ->
                                    startPlayback(
                                        request = PlaybackRequests.live(source, channel),
                                        liveChannels = channels,
                                        liveIndex = channels.indexOfFirst { it.id == channel.id },
                                    )
                                },
                                onOpenSearch = { route = MytvRoute.Search },
                            )

                            MytvTab.LIBRARY -> LibraryTab(
                                viewModel = viewModel,
                                libraryKind = libraryKind,
                                onLibraryKindChange = { kind ->
                                    libraryKind = kind
                                    movieGroup = null
                                    seriesGroup = null
                                },
                                movieGroup = movieGroup,
                                onMovieGroupChange = { movieGroup = it },
                                seriesGroup = seriesGroup,
                                onSeriesGroupChange = { seriesGroup = it },
                                movieSortChosen = movieSortChosen,
                                onMovieSortChange = { chosen ->
                                    movieSortChosen = chosen
                                    settings.movieSort = chosen
                                },
                                seriesSortChosen = seriesSortChosen,
                                onSeriesSortChange = { chosen ->
                                    seriesSortChosen = chosen
                                    settings.seriesSort = chosen
                                },
                                favorites = favorites,
                                onToggleFavorite = ::toggleFavorite,
                                onOpenSearch = { route = MytvRoute.Search },
                                onOpenMovie = { movie -> openMovie = movie },
                                onOpenSeries = { item ->
                                    seriesAutoplayEpisodeId = null
                                    openSeries = item
                                },
                            )

                            MytvTab.CONTINUE -> MytvContinueTab(
                                viewModel = viewModel,
                                continueWatching = continueWatching,
                                onPlayChannel = ::playChannel,
                                onPlayMovie = { movie ->
                                    startPlayback(PlaybackRequests.movie(source, movie))
                                },
                                onOpenSeries = { item, episodeId ->
                                    seriesAutoplayEpisodeId = episodeId
                                    openSeries = item
                                },
                                onOpenSearch = { route = MytvRoute.Search },
                            )

                            MytvTab.FAVORITES -> MytvFavoritesTab(
                                viewModel = viewModel,
                                kind = favoritesKind,
                                onKindChange = { favoritesKind = it },
                                favorites = favorites,
                                onToggleFavorite = ::toggleFavorite,
                                onOpenSearch = { route = MytvRoute.Search },
                                onPlayChannel = ::playChannel,
                                onOpenMovie = { movie -> openMovie = movie },
                                onOpenSeries = { item ->
                                    seriesAutoplayEpisodeId = null
                                    openSeries = item
                                },
                                onOpenGroup = ::openFavoriteGroup,
                            )
                        }

                        val movie = openMovie
                        if (movie != null) {
                            val entry = remember(movie.id, continueWatching) {
                                continueWatchingStore.load(source.id)
                                    .firstOrNull { it.key == "vod:${movie.id}" }
                            }
                            MovieDetailHost(
                                viewModel = viewModel,
                                movie = movie,
                                resumePositionMs = entry?.positionMs ?: 0L,
                                resumeDurationMs = entry?.durationMs ?: 0L,
                                favorite = favorites.contains("vod:${movie.id}"),
                                onPlay = { startPlayback(PlaybackRequests.movie(source, movie)) },
                                onToggleFavorite = { toggleFavorite("vod:${movie.id}") },
                                onBack = { closeMovie() },
                            )
                        }

                        val summary = openSeries
                        if (summary != null) {
                            MytvSeriesDetailScreen(
                                source = source,
                                series = summary,
                                repository = repository,
                                continueWatching = continueWatching,
                                favorite = favorites.contains("series:${summary.id}"),
                                onToggleFavorite = { toggleFavorite("series:${summary.id}") },
                                onPlay = { request -> startPlayback(request) },
                                onBack = { closeSeries() },
                                autoplayEpisodeId = seriesAutoplayEpisodeId,
                                onAutoplayConsumed = { seriesAutoplayEpisodeId = null },
                            )
                        }
                    }

                    if (openMovie == null && openSeries == null) {
                        MytvBottomBar(
                            tab = tab,
                            onSelect = { tab = it },
                        )
                    }
                }
            }

            MytvRoute.Search -> SearchSection(viewModel) { live, movies, series, _ ->
                MytvSearchScreen(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    live = live,
                    movies = movies,
                    series = series,
                    recents = recents,
                    onAddRecent = { recents = recentStore.add(source.id, it) },
                    onRemoveRecent = { recents = recentStore.remove(source.id, it) },
                    onPlayChannel = ::playChannel,
                    onOpenMovie = { movie ->
                        route = MytvRoute.Tabs
                        openMovie = movie
                    },
                    onOpenSeries = { item ->
                        route = MytvRoute.Tabs
                        seriesAutoplayEpisodeId = null
                        openSeries = item
                    },
                    onBack = { route = MytvRoute.Tabs },
                )
            }

            MytvRoute.Settings -> MytvSettingsScreen(
                versionName = versionName,
                onBack = { route = MytvRoute.Tabs },
                onOpenSources = {
                    managerNote = null
                    route = MytvRoute.SourcesManager
                },
                onOpenGroups = { route = MytvRoute.Groups },
                onOpenEpg = { route = MytvRoute.EpgInfo },
                onClearHistory = { recents = recentStore.clear(source.id) },
                onOpenAudio = { route = MytvRoute.InfoAudio },
                onOpenPlayback = { route = MytvRoute.InfoPlayback },
                onOpenParental = { route = MytvRoute.InfoParental },
                onOpenBackup = { route = MytvRoute.Backup },
                onOpenPrefs = { route = MytvRoute.Prefs },
                onOpenHelp = { route = MytvRoute.InfoHelp },
                onLogout = onBack,
            )

            MytvRoute.SourcesManager -> SourcesManagerHost(
                viewModel = viewModel,
                container = container,
                source = source,
                sources = sources,
                connectionTester = connectionTester,
                disabledSourceIds = disabledSourceIds,
                note = managerNote,
                onDismissNote = { managerNote = null },
                onBack = { route = MytvRoute.Settings },
                onOpenSource = { target ->
                    if (canOpenMytvSource(target.id, source.id, disabledSourceIds)) {
                        if (target.id == source.id) {
                            route = MytvRoute.Tabs
                        } else {
                            onSwitchProfile(target)
                        }
                    }
                },
                onOpenDemo = onOpenDemo,
                onSaveSource = { added ->
                    onProfileSaved(added)
                    managerNote = context.getString(R.string.settings_profile_added, added.name)
                },
                onDeleteSource = { target ->
                    disabledSourceIds = sourceStateStore.remove(target.id)
                    onDeleteSource(target)
                    if (target.id == source.id) {
                        onProfileDeleted()
                    }
                },
                onUpdateSource = { target ->
                    if (target.id == source.id) {
                        viewModel.refreshCatalogs()
                        managerNote = context.getString(R.string.mytv_update_started, target.name)
                    } else {
                        scope.launch { runCatching { container.catalogCache.expire(target) } }
                        managerNote = context.getString(R.string.mytv_update_on_open, target.name)
                    }
                },
                onUpdateEpg = { target ->
                    if (target.id == source.id) {
                        viewModel.refreshGuide()
                        managerNote = context.getString(R.string.mytv_epg_update_started, target.name)
                    } else {
                        managerNote = context.getString(R.string.mytv_epg_fetch_on_open)
                    }
                },
                onClearEpg = { target ->
                    if (target.id == source.id) {
                        viewModel.clearGuide()
                        managerNote = context.getString(R.string.mytv_epg_cleared, target.name)
                    } else {
                        managerNote = context.getString(R.string.mytv_epg_nothing_to_clear)
                    }
                },
                onToggleDisabled = { target ->
                    val disable = target.id !in disabledSourceIds
                    disabledSourceIds = sourceStateStore.setDisabled(target.id, disable)
                    managerNote = context.getString(
                        if (disable) R.string.mytv_source_disabled_note else R.string.mytv_source_enabled_note,
                        target.name,
                    )
                },
                onEditSource = { target ->
                    editTarget = target
                    editReturn = MytvRoute.SourcesManager
                    route = MytvRoute.EditPortal
                },
            )

            MytvRoute.Prefs -> SettingsSection(viewModel) { _ ->
                val catalogsLoading by viewModel.catalogsLoading.collectAsStateWithLifecycle()
                MytvUserPrefsScreen(
                    favoritesCount = favorites.size,
                    continueCount = continueWatching.size,
                    showContinue = showContinue,
                    onShowContinueChange = { visible ->
                        settings.setShowContinueWatching(source.id, visible)
                        showContinue = visible
                    },
                    refreshIntervalHours = refreshIntervalHours,
                    onRefreshIntervalChange = { hours ->
                        settings.refreshIntervalHours = hours
                        refreshIntervalHours = hours
                        viewModel.refreshCatalogsIfStale()
                    },
                    catalogsLoading = catalogsLoading,
                    onClearFavorites = { favorites = favoritesStore.clear(source.id) },
                    onClearContinue = {
                        continueWatchingStore.clear(source.id)
                        continueWatching = emptyList()
                    },
                    onOpenDemo = onOpenDemo,
                    onBack = { route = MytvRoute.Settings },
                )
            }

            MytvRoute.Groups -> HomeSection(viewModel) { live, movies, series ->
                val liveGroups = remember(live) {
                    live.valueOrNull()?.categories?.map { it.name }?.filter { it.isNotBlank() }?.distinct().orEmpty()
                }
                val movieGroups = remember(movies) {
                    movies.valueOrNull()?.categories?.map { it.name }?.filter { it.isNotBlank() }?.distinct().orEmpty()
                }
                val seriesGroups = remember(series) {
                    series.valueOrNull()?.categories?.map { it.name }?.filter { it.isNotBlank() }?.distinct().orEmpty()
                }
                MytvGroupsScreen(
                    liveGroups = liveGroups,
                    movieGroups = movieGroups,
                    seriesGroups = seriesGroups,
                    favorites = favorites,
                    onToggleFavorite = ::toggleFavorite,
                    onBack = { route = MytvRoute.Settings },
                )
            }

            MytvRoute.EpgInfo -> MytvEpgInfoScreen(
                viewModel = viewModel,
                onBack = { route = MytvRoute.Settings },
            )

            MytvRoute.Backup -> MytvBackupScreen(
                sources = sources,
                sourceStore = container.sourceStore,
                favoritesStore = favoritesStore,
                continueWatchingStore = continueWatchingStore,
                catalogSettings = settings,
                disabledSourceIds = disabledSourceIds,
                onRestored = { restoredDisabled ->
                    disabledSourceIds = restoredDisabled
                    onReloadSources()
                    favorites = favoritesStore.load(source.id)
                    continueWatching = continueWatchingStore.resumable(source.id)
                    showContinue = settings.showContinueWatching(source.id)
                    refreshIntervalHours = settings.refreshIntervalHours
                    movieSortChosen = settings.movieSort
                    seriesSortChosen = settings.seriesSort
                },
                onBack = { route = MytvRoute.Settings },
            )

            MytvRoute.EditPortal -> MytvEditPortalScreen(
                source = editTarget ?: source,
                onSave = { updated ->
                    editTarget = null
                    route = editReturn
                    onProfileSaved(updated)
                },
                onBack = {
                    editTarget = null
                    route = editReturn
                },
            )

            MytvRoute.InfoAudio -> MytvSimpleInfoScreen(
                titleRes = R.string.mytv_audio_subtitles,
                lines = listOf(
                    stringResource(R.string.mytv_info_audio_1),
                    stringResource(R.string.mytv_info_audio_2),
                ),
                onBack = { route = MytvRoute.Settings },
                testTag = "mytv_info_audio",
            )

            MytvRoute.InfoPlayback -> MytvSimpleInfoScreen(
                titleRes = R.string.mytv_player_options,
                lines = listOf(
                    stringResource(R.string.mytv_info_playback_1),
                    stringResource(R.string.mytv_info_playback_2),
                    stringResource(R.string.mytv_info_playback_3),
                ),
                onBack = { route = MytvRoute.Settings },
                testTag = "mytv_info_playback",
            )

            MytvRoute.InfoParental -> MytvSimpleInfoScreen(
                titleRes = R.string.mytv_parental_options,
                lines = listOf(
                    stringResource(R.string.mytv_info_parental_1),
                    stringResource(R.string.mytv_info_parental_2),
                ),
                onBack = { route = MytvRoute.Settings },
                testTag = "mytv_info_parental",
            )

            MytvRoute.InfoHelp -> MytvSimpleInfoScreen(
                titleRes = R.string.mytv_help_info,
                lines = listOf(
                    "${stringResource(R.string.app_name)} $versionName",
                    stringResource(R.string.mytv_info_help_1),
                    stringResource(R.string.mytv_info_help_2),
                    stringResource(R.string.mytv_info_help_3),
                ),
                onBack = { route = MytvRoute.Settings },
                testTag = "mytv_info_help",
            )
        }
    }
}
