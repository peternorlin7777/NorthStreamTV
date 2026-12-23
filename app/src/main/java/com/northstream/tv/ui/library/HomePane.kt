package com.northstream.tv.ui.library

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.MediaCard
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.CardSize
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type
import kotlinx.coroutines.delay

/** One card on the home screen, already resolved from the loaded catalogs. */
internal data class HomeCard(
    val key: String,
    val title: String,
    val subtitle: String?,
    val imageUrl: String?,
    val poster: Boolean,
    val favoriteKey: String,
    val progress: Float? = null,
    val badge: String? = null,
    val request: PlaybackRequest? = null,
    val series: SeriesSummary? = null,
    /** When set, opening [series] should resume this episode. */
    val seriesEpisodeId: String? = null,
)

internal data class HomeRow(
    val id: String,
    @param:StringRes val titleRes: Int,
    val section: LibrarySection,
    val cards: List<HomeCard>,
)

/** Which card of which row a restore request is pointing at. */
private data class HomeCardRestore(val rowId: String, val index: Int)

/**
 * Start screen of a profile: only rows that actually have data, so an account without VOD or
 * without watch history never shows an empty placeholder.
 *
 * Rows are horizontally lazy and the whole screen is one `LazyColumn`, so a catalog with tens of
 * thousands of entries still composes only the visible cards.
 */
@Composable
fun HomePane(
    source: PlaylistSource,
    live: Loadable<CatalogData<Channel>>,
    movies: Loadable<CatalogData<Movie>>,
    series: Loadable<CatalogData<SeriesSummary>>,
    favorites: FavoriteKeys,
    continueWatching: List<ContinueWatchingEntry>,
    /** False hides the "Fortsätt titta" row; the saved positions stay untouched. */
    showContinueWatching: Boolean = true,
    onToggleFavorite: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenSeries: (SeriesSummary, String?) -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    focusRestore: FocusRestoreRequest = FocusRestoreRequest(),
    modifier: Modifier = Modifier,
    onArtwork: (String?) -> Unit = {},
) {
    val channels = live.valueOrNull()?.items.orEmpty()
    val movieItems = movies.valueOrNull()?.items.orEmpty()
    val seriesItems = series.valueOrNull()?.items.orEmpty()

    val context = LocalContext.current
    // One snapshot per change of the data, created here and compared by identity afterwards: the
    // lists are passed by reference, so nothing large is copied and a recomposition that does not
    // touch the catalogues does not walk them.
    val rowsInput = remember(
        source.id,
        channels,
        movieItems,
        seriesItems,
        favorites,
        continueWatching,
        showContinueWatching,
    ) {
        HomeRowsInput(
            source = source,
            channels = channels,
            movies = movieItems,
            series = seriesItems,
            favorites = favorites,
            continueWatching = continueWatching,
            showContinueWatching = showContinueWatching,
        )
    }
    // The rows are filtered, sorted and resolved off the UI thread. One controller per profile:
    // a profile switch starts from an empty screen, so the previous profile's rows can never be
    // shown while the new profile's rows are still being built.
    val scope = rememberCoroutineScope()
    val rowsController = remember(source.id) { HomeRowsController(scope) }
    DisposableEffect(rowsController) {
        onDispose { rowsController.cancel() }
    }
    LaunchedEffect(rowsInput) { rowsController.submit(context, rowsInput) }
    val rows = rowsController.rows
    val rowsReady = rowsController.rowsInput === rowsInput

    val firstFocus = remember { FocusRequester() }
    var focusGranted by remember { mutableStateOf(false) }
    val loading = live is Loadable.Loading || movies is Loadable.Loading || series is Loadable.Loading

    // The home screen paints the first piece of artwork it can actually show as a full-bleed
    // backdrop. Nothing is requested separately: it is the same URL a card already displays.
    LaunchedEffect(rows, rowsReady) {
        // Publishing while the new snapshot is still being built would blank the artwork to the
        // plain backdrop for a frame; the rows from the first build are the ones to show.
        if (!rowsReady) return@LaunchedEffect
        onArtwork(
            rows.asSequence()
                .flatMap { it.cards.asSequence() }
                .mapNotNull { it.imageUrl?.takeIf(String::isNotBlank) }
                .firstOrNull(),
        )
    }

    LaunchedEffect(rows, loading) {
        if (rows.isNotEmpty() && !focusGranted) {
            focusGranted = firstFocus.requestFocusWhenReady()
        }
    }

    // The home screen is the one pane that had no way back: leaving it for a series detail or a
    // player and returning put the focus on the section rail instead of the card that was opened.
    // The row the viewer was in is remembered, and a restore request names the exact card.
    val listState = rememberLazyListState()
    val restoreFocus = remember { FocusRequester() }
    var lastFocusedCard by remember(source.id) { mutableStateOf<String?>(null) }
    var pendingRestore by remember(source.id) { mutableStateOf<HomeCardRestore?>(null) }

    // The rows are built off the UI thread now, so a restore request can arrive before the first
    // rows exist (returning from the player re-enters this pane). Waiting for the rows to arrive
    // and then running the request finds the card that was open instead of dropping the focus.
    LaunchedEffect(focusRestore.token, rows.isEmpty()) {
        if (focusRestore.token == 0) return@LaunchedEffect
        val wanted = focusRestore.key
        val rowIndex = rows.indexOfFirst { row ->
            if (wanted != null) row.cards.any { it.key == wanted } else false
        }.takeIf { it >= 0 }
            ?: rows.indexOfFirst { it.id == lastFocusedCard?.substringBefore('|') }.takeIf { it >= 0 }
            ?: return@LaunchedEffect
        val row = rows[rowIndex]
        val cardIndex = wanted
            ?.let { key -> row.cards.indexOfFirst { it.key == key } }
            ?.takeIf { it >= 0 }
            ?: lastFocusedCard
                ?.substringAfter('|', "")
                ?.let { key -> row.cards.indexOfFirst { it.key == key } }
                ?.takeIf { it >= 0 }
            ?: 0
        listState.scrollToItem(rowIndex)
        pendingRestore = HomeCardRestore(row.id, cardIndex)
    }

    Column(modifier = modifier.fillMaxSize().testTag("home_pane")) {
        // Launcher header over the artwork: profile name, what the account holds and the two
        // shortcuts a viewer wants from a receiver's start screen. It is part of the content it
        // describes, so a profile with nothing to show gets the empty state only.
        if (rows.isNotEmpty()) {
            // The hero is the one place the app greets the viewer: brand kicker, the profile's own
            // name in the display scale, what the account holds, and exactly two primary actions.
            Column(modifier = Modifier.padding(bottom = Space.sm, top = Space.xxs)) {
                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = Type.eyebrow,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(Space.sm))
                Text(
                    text = source.name,
                    style = Type.display,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(Space.xs))
                Text(
                    text = summary(context, channels.size, movieItems.size, seriesItems.size),
                    style = Type.caption,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(Space.lg))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                    TvButton(
                        label = stringResource(R.string.home_live_cta),
                        onClick = { onOpenSection(LibrarySection.LIVE) },
                        variant = ButtonVariant.PRIMARY,
                        modifier = Modifier.testTag("home_open_live"),
                    )
                    TvButton(
                        label = stringResource(R.string.home_guide_cta),
                        onClick = { onOpenSection(LibrarySection.GUIDE) },
                        variant = ButtonVariant.GHOST,
                        modifier = Modifier.testTag("home_open_guide"),
                    )
                }
            }

            // Height budget at 960x540 dp: the hero block measures 2 (top) + 14 (kicker) + 8 + 48
            // (display) + 4 + 16 (summary) + 16 + 45 (actions) + 8 = ~163 dp, and one poster row
            // with its heading is ~330 dp. Anything larger than ~8 dp here made the whole content
            // taller than the list viewport, so the LazyColumn scrolled a few dp when the first
            // card took focus and cut the row heading in half at the top edge. The hero already
            // ends with 8 dp of its own padding, so 4 dp is enough separation.
            Spacer(modifier = Modifier.height(Space.xs))
        }

        when {
            // Until the first rows of the current snapshot are published the pane is still
            // working, not empty: a profile with content must not flash its empty state while
            // the background build runs.
            rows.isEmpty() && (loading || !rowsReady) -> LoadingPane(
                message = stringResource(R.string.home_loading),
                modifier = Modifier.weight(1f),
            )

            rows.isEmpty() -> EmptyPane(
                message = stringResource(R.string.home_empty),
                hint = stringResource(R.string.home_empty_hint),
                modifier = Modifier.weight(1f),
            )

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(Space.xl),
                contentPadding = PaddingValues(bottom = Space.xl, end = Space.xs),
            ) {
                items(rows, key = { it.id }) { row ->
                    HomeRowContent(
                        row = row,
                        favorites = favorites,
                        onToggleFavorite = onToggleFavorite,
                        onPlay = onPlay,
                        onOpenSeries = onOpenSeries,
                        onOpenSection = onOpenSection,
                        onCardFocused = { key -> lastFocusedCard = "${row.id}|$key" },
                        restore = pendingRestore?.takeIf { it.rowId == row.id },
                        onRestored = { pendingRestore = null },
                        restoreFocus = restoreFocus,
                        firstFocus = if (row == rows.first()) firstFocus else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeRowContent(
    row: HomeRow,
    favorites: FavoriteKeys,
    onToggleFavorite: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenSeries: (SeriesSummary, String?) -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    firstFocus: FocusRequester?,
    onCardFocused: (String) -> Unit = {},
    restore: HomeCardRestore? = null,
    onRestored: () -> Unit = {},
    restoreFocus: FocusRequester? = null,
) {
    val rowState = rememberLazyListState()
    var focusedIndex by remember { mutableStateOf<Int?>(null) }

    // A restore names a card that may be scrolled out of the row; scrolling first keeps the
    // request from failing on a card that is not composed yet. The request is repeated until the
    // card actually reports the focus: closing the player removes a focus target in the same
    // frame, and a single request can be undone by the focus system restoring something else.
    LaunchedEffect(restore) {
        if (restore == null || restoreFocus == null) return@LaunchedEffect
        rowState.scrollToItem(restore.index)
        for (attempt in 0 until 12) {
            runCatching { restoreFocus.requestFocus() }
            delay(70)
            if (focusedIndex == restore.index) break
        }
        onRestored()
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(row.titleRes),
                style = Type.section,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (row.section != LibrarySection.HOME) {
                TvButton(
                    label = stringResource(R.string.home_show_all),
                    onClick = { onOpenSection(row.section) },
                    variant = ButtonVariant.GHOST,
                    compact = true,
                    modifier = Modifier.testTag("home_more_${row.section.name.lowercase()}"),
                )
            }
        }

        Spacer(modifier = Modifier.height(Space.sm))

        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(Space.md),
            // The focused card lifts (focusScale), so the row needs a small gutter on every side:
            // without it the focus ring is clipped for the first and last card.
            contentPadding = PaddingValues(
                start = Space.xs,
                end = Space.sm,
                top = Space.xs,
                bottom = Space.xs,
            ),
        ) {
            itemsIndexed(row.cards, key = { _, card -> card.key }) { index, card ->
                MediaCard(
                    title = card.title,
                    subtitle = card.subtitle,
                    imageUrl = card.imageUrl,
                    favorite = favorites.contains(card.favoriteKey),
                    poster = card.poster,
                    progress = card.progress,
                    badge = card.badge,
                    onClick = {
                        val series = card.series
                        val request = card.request
                        if (series != null) {
                            onOpenSeries(series, card.seriesEpisodeId)
                        } else {
                            request?.let(onPlay)
                        }
                    },
                    onToggleFavorite = { onToggleFavorite(card.favoriteKey) },
                    onFocused = {
                        focusedIndex = index
                        onCardFocused(card.key)
                    },
                    modifier = Modifier
                        .width(if (card.poster) CardSize.poster else CardSize.wide)
                        .then(
                            when {
                                restore != null && index == restore.index && restoreFocus != null ->
                                    Modifier.focusRequester(restoreFocus)
                                firstFocus != null && index == 0 -> Modifier.focusRequester(firstFocus)
                                else -> Modifier
                            },
                        ),
                    testTag = "home_${row.id}_item_${card.key.replace(':', '_')}",
                    favoriteTestTag = "home_${row.id}_fav_${card.key.replace(':', '_')}",
                )
            }
        }
    }
}

private fun summary(context: Context, channels: Int, movies: Int, series: Int): String = buildList {
    val res = context.resources
    if (channels > 0) {
        add(res.getQuantityString(R.plurals.home_summary_channels, channels, channels))
    }
    if (movies > 0) {
        add(res.getQuantityString(R.plurals.home_summary_movies, movies, movies))
    }
    if (series > 0) {
        add(res.getQuantityString(R.plurals.home_summary_series, series, series))
    }
}.joinToString(" · ").ifEmpty { context.getString(R.string.loading) }

/**
 * Builds the rows from already-loaded data. Nothing is invented: a row exists only when the
 * provider returned the content (and, for "new", only when it sent an `added` timestamp).
 *
 * Pure: it reads the input lists and allocates only the rows and cards. It runs on the compute
 * dispatcher through [HomeRowsController], never on the UI thread.
 *
 * [checkCancelled] is called between the passes over the catalogues. A single pass (and the stdlib
 * sort inside one) is the smallest unit that is not interrupted, so the checkpoints sit around
 * them: a superseded build stops at the next one instead of walking the whole catalogue first.
 * Seven calls per build are free next to the passes themselves.
 */
internal fun buildHomeRows(
    context: Context,
    source: PlaylistSource,
    channels: List<Channel>,
    movies: List<Movie>,
    series: List<SeriesSummary>,
    favorites: Set<String>,
    continueWatching: List<ContinueWatchingEntry>,
    showContinueWatching: Boolean = true,
    checkCancelled: () -> Unit = {},
): List<HomeRow> {
    checkCancelled()

    // A hidden row is not built at all: no cards, no resume lookups and no row in the result.
    // The saved positions stay in the store; only this view of them changes.
    val resumes = if (showContinueWatching) continueWatching else emptyList()

    // Only the items a "Fortsätt titta" entry points at are indexed. Associating the whole
    // catalog would keep three extra full-size hash maps alive for the whole session, which is
    // exactly the retained memory a low-heap TV box cannot afford.
    val resumeKeys = resumes.map { it.key }
    val resumeLiveIds = resumeKeys
        .filter { it.startsWith("live:") }
        .mapTo(HashSet()) { it.substringAfter(':') }
    val resumeMovieIds = resumeKeys
        .filter { it.startsWith("vod:") }
        .mapTo(HashSet()) { it.substringAfter(':') }
    val resumeSeriesIds = resumes
        .mapNotNull { it.seriesProviderId?.takeIf(String::isNotBlank) }
        .toSet()
    val channelsById = if (resumeLiveIds.isEmpty()) {
        emptyMap()
    } else {
        channels.filter { it.id in resumeLiveIds }.associateBy { it.id }
    }
    val moviesById = if (resumeMovieIds.isEmpty()) {
        emptyMap()
    } else {
        movies.filter { it.id in resumeMovieIds }.associateBy { it.id }
    }
    val seriesByProviderId = if (resumeSeriesIds.isEmpty()) {
        emptyMap()
    } else {
        series.filter { it.providerId in resumeSeriesIds }.associateBy { it.providerId }
    }

    checkCancelled()

    val continueCards = resumes.mapNotNull { entry ->
        val prefix = entry.key.substringBefore(':', "")
        val itemId = entry.key.substringAfter(':', "")
        when (prefix) {
            "live" -> channelsById[itemId]?.let { channel ->
                HomeCard(
                    key = entry.key,
                    title = channel.name,
                    subtitle = context.getString(R.string.home_last_watched),
                    imageUrl = channel.logoUrl,
                    poster = false,
                    favoriteKey = "live:${channel.id}",
                    progress = entry.progress.takeIf { it > 0f },
                    badge = context.getString(R.string.home_badge_continue),
                    request = PlaybackRequests.live(source, channel),
                )
            }

            "vod" -> moviesById[itemId]?.let { movie ->
                HomeCard(
                    key = entry.key,
                    title = movie.name,
                    subtitle = remaining(entry, context),
                    imageUrl = movie.logoUrl,
                    poster = true,
                    favoriteKey = "vod:${movie.id}",
                    progress = entry.progress,
                    badge = context.getString(R.string.home_badge_continue),
                    request = PlaybackRequests.movie(source, movie),
                )
            }

            // Series episodes resume by reopening the series; the stream URL is rebuilt from the
            // catalog, never stored. Entries saved before episode metadata existed are skipped
            // (their position is kept, so nothing is deleted).
            "series_ep" -> {
                val providerId = entry.seriesProviderId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val seriesName = entry.seriesName?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val summary = seriesByProviderId[providerId] ?: SeriesSummary(
                    id = "series_$providerId",
                    providerId = providerId,
                    name = seriesName,
                    coverUrl = entry.imageUrl,
                )
                val label = listOfNotNull(
                    entry.seasonNumber?.let { season ->
                        entry.episodeNumber?.let { number ->
                            context.getString(R.string.home_episode_label, season, number)
                        }
                    },
                    entry.episodeTitle?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                HomeCard(
                    key = entry.key,
                    title = seriesName,
                    subtitle = listOfNotNull(
                        label.takeIf { it.isNotBlank() },
                        remaining(entry, context),
                    ).joinToString(" · "),
                    imageUrl = summary.coverUrl ?: entry.imageUrl,
                    poster = true,
                    favoriteKey = "series:${summary.id}",
                    progress = entry.progress,
                    badge = context.getString(R.string.home_badge_continue),
                    series = summary,
                    seriesEpisodeId = entry.key.substringAfter(':', "").takeIf { it.isNotBlank() },
                )
            }

            else -> null
        }
    }

    checkCancelled()

    val favouriteChannels = channels
        .filter { favorites.contains("live:${it.id}") }
        .map { channel ->
            HomeCard(
                key = "live:${channel.id}",
                title = channel.name,
                subtitle = channel.groupTitle,
                imageUrl = channel.logoUrl,
                poster = false,
                favoriteKey = "live:${channel.id}",
                request = PlaybackRequests.live(source, channel),
            )
        }

    checkCancelled()

    val favouriteMovies = movies
        .filter { favorites.contains("vod:${it.id}") }
        .map { movie ->
            HomeCard(
                key = "vod:${movie.id}",
                title = movie.name,
                subtitle = movie.rating?.takeIf { it.isNotBlank() }?.let { "★ $it" },
                imageUrl = movie.logoUrl,
                poster = true,
                favoriteKey = "vod:${movie.id}",
                request = PlaybackRequests.movie(source, movie),
            )
        }

    checkCancelled()

    val favouriteSeries = series
        .filter { favorites.contains("series:${it.id}") }
        .map { summary ->
            HomeCard(
                key = "series:${summary.id}",
                title = summary.name,
                subtitle = summary.year ?: summary.groupTitle,
                imageUrl = summary.coverUrl,
                poster = true,
                favoriteKey = "series:${summary.id}",
                series = summary,
            )
        }

    checkCancelled()

    val newestMovies = movies
        .filter { (it.addedAtSeconds ?: 0) > 0 }
        .sortedByDescending { it.addedAtSeconds }
        .take(NEWEST_LIMIT)
        .map { movie ->
            HomeCard(
                key = "vod:${movie.id}",
                title = movie.name,
                subtitle = movie.groupTitle,
                imageUrl = movie.logoUrl,
                poster = true,
                favoriteKey = "vod:${movie.id}",
                badge = context.getString(R.string.home_badge_new),
                request = PlaybackRequests.movie(source, movie),
            )
        }

    checkCancelled()

    val newestSeries = series
        .filter { (it.addedAtSeconds ?: 0) > 0 }
        .sortedByDescending { it.addedAtSeconds }
        .take(NEWEST_LIMIT)
        .map { summary ->
            HomeCard(
                key = "series:${summary.id}",
                title = summary.name,
                subtitle = summary.year ?: summary.groupTitle,
                imageUrl = summary.coverUrl,
                poster = true,
                favoriteKey = "series:${summary.id}",
                series = summary,
            )
        }

    return listOfNotNull(
        HomeRow("continue", R.string.home_row_continue, LibrarySection.HOME, continueCards)
            .takeIf { it.cards.isNotEmpty() },
        HomeRow(
            "favourite_channels",
            R.string.home_row_favorite_channels,
            LibrarySection.FAVORITES,
            favouriteChannels,
        ).takeIf { it.cards.isNotEmpty() },
        HomeRow(
            "favourite_movies",
            R.string.home_row_favorite_movies,
            LibrarySection.FAVORITES,
            favouriteMovies,
        ).takeIf { it.cards.isNotEmpty() },
        HomeRow(
            "favourite_series",
            R.string.home_row_favorite_series,
            LibrarySection.FAVORITES,
            favouriteSeries,
        ).takeIf { it.cards.isNotEmpty() },
        HomeRow("new_movies", R.string.home_row_new_movies, LibrarySection.MOVIES, newestMovies)
            .takeIf { it.cards.isNotEmpty() },
        HomeRow("new_series", R.string.home_row_new_series, LibrarySection.SERIES, newestSeries)
            .takeIf { it.cards.isNotEmpty() },
    )
}

private fun remaining(entry: ContinueWatchingEntry, context: Context): String {
    if (entry.durationMs <= 0) return context.getString(R.string.home_resume_unknown)
    val left = ((entry.durationMs - entry.positionMs) / 60_000).coerceAtLeast(1)
    return context.getString(R.string.home_minutes_left, left)
}

private const val NEWEST_LIMIT = 20
