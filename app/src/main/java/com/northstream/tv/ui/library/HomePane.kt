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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.MediaCard
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

/** One card on the home screen, already resolved from the loaded catalogs. */
private data class HomeCard(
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

private data class HomeRow(
    val id: String,
    @param:StringRes val titleRes: Int,
    val section: LibrarySection,
    val cards: List<HomeCard>,
)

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
    favorites: Set<String>,
    continueWatching: List<ContinueWatchingEntry>,
    onToggleFavorite: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenSeries: (SeriesSummary, String?) -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    modifier: Modifier = Modifier,
    onArtwork: (String?) -> Unit = {},
) {
    val channels = live.valueOrNull()?.items.orEmpty()
    val movieItems = movies.valueOrNull()?.items.orEmpty()
    val seriesItems = series.valueOrNull()?.items.orEmpty()

    val context = LocalContext.current
    val rows = remember(
        source.id,
        channels,
        movieItems,
        seriesItems,
        favorites,
        continueWatching,
        context,
    ) {
        buildHomeRows(
            context = context,
            source = source,
            channels = channels,
            movies = movieItems,
            series = seriesItems,
            favorites = favorites,
            continueWatching = continueWatching,
        )
    }

    val firstFocus = remember { FocusRequester() }
    var focusGranted by remember { mutableStateOf(false) }
    val loading = live is Loadable.Loading || movies is Loadable.Loading || series is Loadable.Loading

    // The home screen paints the first piece of artwork it can actually show as a full-bleed
    // backdrop. Nothing is requested separately: it is the same URL a card already displays.
    LaunchedEffect(rows) {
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

    Column(modifier = modifier.fillMaxSize().testTag("home_pane")) {
        // Launcher header over the artwork: profile name, what the account holds and the two
        // shortcuts a viewer wants from a receiver's start screen. It is part of the content it
        // describes, so a profile with nothing to show gets the empty state only.
        if (rows.isNotEmpty()) {
            Column(modifier = Modifier.padding(bottom = 4.dp)) {
                Text(
                    text = source.name,
                    style = TextStyle(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = summary(context, channels.size, movieItems.size, seriesItems.size),
                    style = TextStyle(fontSize = 13.sp, color = TextMuted),
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(
                        label = stringResource(R.string.home_live_cta),
                        onClick = { onOpenSection(LibrarySection.LIVE) },
                        modifier = Modifier.testTag("home_open_live"),
                    )
                    TvButton(
                        label = stringResource(R.string.home_guide_cta),
                        onClick = { onOpenSection(LibrarySection.GUIDE) },
                        modifier = Modifier.testTag("home_open_guide"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
        }

        when {
            loading && rows.isEmpty() -> LoadingPane(
                message = stringResource(R.string.home_loading),
                modifier = Modifier.weight(1f),
            )

            rows.isEmpty() -> EmptyPane(
                message = stringResource(R.string.home_empty),
                hint = stringResource(R.string.home_empty_hint),
                modifier = Modifier.weight(1f),
            )

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(rows, key = { it.id }) { row ->
                    HomeRowContent(
                        row = row,
                        favorites = favorites,
                        onToggleFavorite = onToggleFavorite,
                        onPlay = onPlay,
                        onOpenSeries = onOpenSeries,
                        onOpenSection = onOpenSection,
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
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenSeries: (SeriesSummary, String?) -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    firstFocus: FocusRequester?,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(row.titleRes),
                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                modifier = Modifier.weight(1f),
            )
            if (row.section != LibrarySection.HOME) {
                TvButton(
                    label = stringResource(R.string.home_show_all),
                    onClick = { onOpenSection(row.section) },
                    modifier = Modifier.testTag("home_more_${row.section.name.lowercase()}"),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(end = 8.dp),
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
                    modifier = Modifier
                        .width(if (card.poster) 152.dp else 210.dp)
                        .then(
                            if (firstFocus != null && index == 0) {
                                Modifier.focusRequester(firstFocus)
                            } else {
                                Modifier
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
 */
private fun buildHomeRows(
    context: Context,
    source: PlaylistSource,
    channels: List<Channel>,
    movies: List<Movie>,
    series: List<SeriesSummary>,
    favorites: Set<String>,
    continueWatching: List<ContinueWatchingEntry>,
): List<HomeRow> {
    // Only the items a "Fortsätt titta" entry points at are indexed. Associating the whole
    // catalog would keep three extra full-size hash maps alive for the whole session, which is
    // exactly the retained memory a low-heap TV box cannot afford.
    val resumeKeys = continueWatching.map { it.key }
    val resumeLiveIds = resumeKeys
        .filter { it.startsWith("live:") }
        .mapTo(HashSet()) { it.substringAfter(':') }
    val resumeMovieIds = resumeKeys
        .filter { it.startsWith("vod:") }
        .mapTo(HashSet()) { it.substringAfter(':') }
    val resumeSeriesIds = continueWatching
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

    val continueCards = continueWatching.mapNotNull { entry ->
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
                    request = PlaybackRequests.movie(movie),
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
                request = PlaybackRequests.movie(movie),
            )
        }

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
                request = PlaybackRequests.movie(movie),
            )
        }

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
