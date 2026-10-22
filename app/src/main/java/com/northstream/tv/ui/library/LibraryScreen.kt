package com.northstream.tv.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Text
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.sources.XtreamLoginDialog
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

/**
 * Xtream profile workspace: Hem, Live-TV, Filmer, Serier, Favoriter, TV-guide and Inställningar.
 *
 * Built for both input models: the rail and every list auto-focus for the D-pad, and all controls
 * are ordinary tap targets on a touch screen.
 */
@Composable
fun LibraryScreen(
    source: PlaylistSource,
    repository: ContentRepository,
    favoritesStore: FavoritesStore,
    continueWatchingStore: ContinueWatchingStore,
    connectionTester: XtreamConnectionTester,
    onBack: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
    onOpenDemo: () -> Unit,
    onProfileSaved: (PlaylistSource) -> Unit,
    onProfileDeleted: () -> Unit,
) {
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

    var section by remember(source.id) { mutableStateOf(LibrarySection.HOME) }
    var favorites by remember(source.id) { mutableStateOf(favoritesStore.load(source.id)) }
    var continueWatching by remember(source.id) {
        mutableStateOf(continueWatchingStore.resumable(source.id))
    }
    var editingProfile by remember(source.id) { mutableStateOf(false) }

    val context = LocalContext.current
    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    // The guide needs the channel list and one bulk request; load it when the section is opened.
    LaunchedEffect(section, live) {
        if (section == LibrarySection.GUIDE && live is Loadable.Ready) viewModel.loadGuide()
        if (section == LibrarySection.HOME) {
            continueWatching = continueWatchingStore.resumable(source.id)
        }
    }

    BackHandler(onBack = onBack)

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Rail(
            source = source,
            section = section,
            favoritesCount = favorites.size,
            onSelect = { section = it },
            onBack = onBack,
        )

        Spacer(modifier = Modifier.width(24.dp))

        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            when (section) {
                LibrarySection.HOME -> HomePane(
                    source = source,
                    live = live,
                    movies = movies,
                    series = series,
                    favorites = favorites,
                    continueWatching = continueWatching,
                    onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                    onPlay = onPlay,
                    onOpenSeries = onOpenSeries,
                    onOpenSection = { section = it },
                )

                LibrarySection.LIVE -> CatalogPane(
                    title = "Live-TV",
                    state = live,
                    emptyMessage = "Profilen har inga livekanaler",
                    emptyHint = "Kontrollera att abonnemanget är aktivt hos leverantören.",
                    favoriteScope = "live",
                    favorites = favorites,
                    onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                    onRetry = viewModel::retryLive,
                    itemKey = { it.id },
                    itemTitle = { it.name },
                    itemSubtitle = { it.groupTitle },
                    itemImage = { it.logoUrl },
                    itemGroup = { it.groupTitle },
                    onItemClick = { channel: Channel -> onPlay(PlaybackRequests.live(source, channel)) },
                    searchHint = "Sök kanal…",
                    testTagPrefix = "live",
                )

                LibrarySection.MOVIES -> CatalogPane(
                    title = "Filmer",
                    state = movies,
                    emptyMessage = "Tjänsten returnerade inga filmer",
                    emptyHint = "Alla Xtream-leverantörer erbjuder inte filmbibliotek.",
                    favoriteScope = "vod",
                    favorites = favorites,
                    onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                    onRetry = viewModel::retryMovies,
                    itemKey = { it.id },
                    itemTitle = { it.name },
                    itemSubtitle = { movie: Movie -> movie.rating?.takeIf { it.isNotBlank() }?.let { "★ $it" } },
                    itemImage = { it.logoUrl },
                    itemGroup = { it.groupTitle },
                    onItemClick = { movie: Movie -> onPlay(PlaybackRequests.movie(movie)) },
                    poster = true,
                    searchHint = "Sök film…",
                    testTagPrefix = "movie",
                )

                LibrarySection.SERIES -> CatalogPane(
                    title = "Serier",
                    state = series,
                    emptyMessage = "Tjänsten returnerade inga serier",
                    emptyHint = "Alla Xtream-leverantörer erbjuder inte serier.",
                    favoriteScope = "series",
                    favorites = favorites,
                    onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                    onRetry = viewModel::retrySeries,
                    itemKey = { it.id },
                    itemTitle = { it.name },
                    itemSubtitle = { summary: SeriesSummary ->
                        summary.year?.takeIf { it.isNotBlank() } ?: summary.groupTitle
                    },
                    itemImage = { it.coverUrl },
                    itemGroup = { it.groupTitle },
                    onItemClick = { summary: SeriesSummary -> onOpenSeries(summary) },
                    poster = true,
                    searchHint = "Sök serie…",
                    testTagPrefix = "series",
                )

                LibrarySection.FAVORITES -> FavoritesPane(
                    source = source,
                    live = live,
                    movies = movies,
                    series = series,
                    favorites = favorites,
                    onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                    onPlay = onPlay,
                    onOpenSeries = onOpenSeries,
                    onOpenSection = { section = it },
                )

                LibrarySection.GUIDE -> GuidePane(
                    live = live,
                    guide = guide,
                    favorites = favorites,
                    onToggleFavorite = { key -> favorites = favoritesStore.toggle(source.id, key) },
                    onPlayChannel = { channel -> onPlay(PlaybackRequests.live(source, channel)) },
                    onRefreshGuide = viewModel::refreshGuide,
                    selectedChannel = guideChannel,
                    epg = epg,
                    onSelectChannel = viewModel::selectGuideChannel,
                    onRetryLive = viewModel::retryLive,
                    onRetryEpg = viewModel::retryEpg,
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
                )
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
private fun Rail(
    source: PlaylistSource,
    section: LibrarySection,
    favoritesCount: Int,
    onSelect: (LibrarySection) -> Unit,
    onBack: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.requestFocusWhenReady() }

    Column(modifier = Modifier.width(196.dp).fillMaxHeight()) {
        Text(
            text = source.name,
            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "Xtream · ${source.username.orEmpty()}",
            style = TextStyle(fontSize = 11.sp, color = TextMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(18.dp))

        LibrarySection.entries.forEachIndexed { index, entry ->
            FocusableTile(
                onClick = { onSelect(entry) },
                selected = section == entry,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                    .testTag("rail_${entry.name.lowercase()}"),
            ) {
                Row {
                    Text(
                        text = entry.label,
                        style = TextStyle(
                            fontSize = 14.sp,
                            fontWeight = if (section == entry) FontWeight.Bold else FontWeight.Normal,
                            color = TextPrimary,
                        ),
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    if (entry == LibrarySection.FAVORITES && favoritesCount > 0) {
                        Text(
                            text = favoritesCount.toString(),
                            style = TextStyle(fontSize = 12.sp, color = Accent),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = "Krypterad lagring · Media3",
            style = TextStyle(fontSize = 10.sp, color = Accent),
        )
        Spacer(modifier = Modifier.height(8.dp))
        TvButton(
            label = "‹ Byt profil",
            onClick = onBack,
            modifier = Modifier.testTag("btn_back"),
        )
    }
}
