package com.northstream.tv.ui.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.MediaCard
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.valueOrNull
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.Type

/** A "continue watching" entry already resolved against the loaded catalogs. */
private data class ResumeCard(
    val entry: ContinueWatchingEntry,
    val channel: Channel? = null,
    val movie: Movie? = null,
    val series: SeriesSummary? = null,
    val episodeId: String? = null,
)

/**
 * Phone start screen: a hero with the profile name and the two shortcuts a viewer wants first,
 * then only the rails that have content.
 *
 * The same data the TV home uses, laid out for vertical scrolling and thumbs: rails scroll
 * horizontally, posters are 132 dp wide (a comfortable thumb target that still shows two and a half
 * cards), and every action is a real touch target instead of a text link.
 */
@Composable
fun MobileHomeScreen(
    source: PlaylistSource,
    live: Loadable<CatalogData<Channel>>,
    movies: Loadable<CatalogData<Movie>>,
    series: Loadable<CatalogData<SeriesSummary>>,
    favorites: Set<String>,
    continueWatching: List<ContinueWatchingEntry>,
    onToggleFavorite: (String) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onPlayMovie: (Movie) -> Unit,
    onOpenSeries: (SeriesSummary, String?) -> Unit,
    onOpenLive: () -> Unit,
    onOpenMovies: () -> Unit,
    onOpenSeriesTab: () -> Unit,
    posterWidth: Dp = 132.dp,
    channelWidth: Dp = 210.dp,
    /** Bumped when a detail view closes: the card that opened it takes focus back. */
    focusRestoreToken: Int = 0,
    /** Key of the card that had focus last; see [focusRestoreToken]. */
    focusRestoreKey: String? = null,
    onItemFocused: (String) -> Unit = {},
) {
    // One requester per card, so returning from a series detail lands on the card that was left.
    val focusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    LaunchedEffect(focusRestoreToken) {
        if (focusRestoreToken == 0) return@LaunchedEffect
        val key = focusRestoreKey ?: return@LaunchedEffect
        // The rails compose lazily after the screen returns; wait for the card to exist.
        repeat(60) {
            val requester = focusRequesters[key]
            if (requester != null) {
                runCatching { requester.requestFocus() }
                return@LaunchedEffect
            }
            withFrameNanos { }
        }
    }
    fun focusAt(key: String): Modifier =
        Modifier.focusRequester(focusRequesters.getOrPut(key) { FocusRequester() })
    val channels = live.valueOrNull()?.items.orEmpty()
    val movieItems = movies.valueOrNull()?.items.orEmpty()
    val seriesItems = series.valueOrNull()?.items.orEmpty()

    val resumes = remember(continueWatching, channels, movieItems, seriesItems) {
        continueWatching.mapNotNull { entry ->
            when {
                entry.key.startsWith("live:") -> {
                    val id = entry.key.removePrefix("live:")
                    channels.firstOrNull { it.id == id }?.let { ResumeCard(entry, channel = it) }
                }

                entry.key.startsWith("vod:") -> {
                    val id = entry.key.removePrefix("vod:")
                    movieItems.firstOrNull { it.id == id }?.let { ResumeCard(entry, movie = it) }
                }

                entry.key.startsWith("series_ep:") -> {
                    val providerId = entry.seriesProviderId?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val summary = seriesItems.firstOrNull { it.providerId == providerId }
                        ?: entry.seriesName?.takeIf { it.isNotBlank() }?.let { name ->
                            SeriesSummary(
                                id = "series_$providerId",
                                providerId = providerId,
                                name = name,
                                coverUrl = entry.imageUrl,
                            )
                        }
                    summary?.let {
                        ResumeCard(
                            entry = entry,
                            series = it,
                            episodeId = entry.key.removePrefix("series_ep:"),
                        )
                    }
                }

                else -> null
            }
        }
    }

    val favoriteChannels = remember(channels, favorites) {
        channels.filter { favorites.contains("live:${it.id}") }.take(20)
    }
    val favoriteMovies = remember(movieItems, favorites) {
        movieItems.filter { favorites.contains("vod:${it.id}") }.take(20)
    }
    val favoriteSeries = remember(seriesItems, favorites) {
        seriesItems.filter { favorites.contains("series:${it.id}") }.take(20)
    }
    val newestMovies = remember(movieItems) {
        movieItems
            .filter { (it.addedAtSeconds ?: 0) > 0 }
            .sortedByDescending { it.addedAtSeconds }
            .take(20)
    }
    val newestSeries = remember(seriesItems) {
        seriesItems
            .filter { (it.addedAtSeconds ?: 0) > 0 }
            .sortedByDescending { it.addedAtSeconds }
            .take(20)
    }

    val loading = live is Loadable.Loading || movies is Loadable.Loading || series is Loadable.Loading
    val hasRows = resumes.isNotEmpty() || favoriteChannels.isNotEmpty() ||
        favoriteMovies.isNotEmpty() || favoriteSeries.isNotEmpty() ||
        newestMovies.isNotEmpty() || newestSeries.isNotEmpty()

    if (!hasRows) {
        if (loading) {
            LoadingPane(
                message = stringResource(R.string.home_loading),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            EmptyPane(
                message = stringResource(R.string.home_empty),
                hint = stringResource(R.string.home_empty_hint),
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    val summary = listOfNotNull(
        if (channels.isNotEmpty()) {
            pluralStringResource(R.plurals.home_summary_channels, channels.size, channels.size)
        } else {
            null
        },
        if (movieItems.isNotEmpty()) {
            pluralStringResource(R.plurals.home_summary_movies, movieItems.size, movieItems.size)
        } else {
            null
        },
        if (seriesItems.isNotEmpty()) {
            pluralStringResource(R.plurals.home_summary_series, seriesItems.size, seriesItems.size)
        } else {
            null
        },
    ).joinToString(" · ")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("mobile_home"),
        contentPadding = PaddingValues(bottom = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(Space.xl),
    ) {
        item(key = "header") {
            Column(modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm)) {
                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = Type.eyebrow,
                )
                Spacer(modifier = Modifier.height(Space.xs))
                Text(text = source.name, style = Type.display)
                if (summary.isNotBlank()) {
                    Text(text = summary, style = Type.caption)
                }
                Spacer(modifier = Modifier.height(Space.lg))
                // Two thumb-sized buttons, not two half-screen slabs: the cap only bites once
                // the window is wider than a phone.
                Row(
                    modifier = Modifier.widthIn(max = 480.dp),
                    horizontalArrangement = Arrangement.spacedBy(Space.sm),
                ) {
                    TvButton(
                        label = stringResource(R.string.home_live_cta),
                        onClick = onOpenLive,
                        variant = ButtonVariant.PRIMARY,
                        modifier = Modifier.weight(1f),
                    )
                    TvButton(
                        label = stringResource(R.string.nav_movies),
                        onClick = onOpenMovies,
                        variant = ButtonVariant.GHOST,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (resumes.isNotEmpty()) {
            item(key = "continue") {
                Rail(title = stringResource(R.string.home_row_continue)) {
                    items(resumes, key = { it.entry.key }) { card ->
                        val channel = card.channel
                        val movie = card.movie
                        val itemSeries = card.series
                        val favoriteKey = when {
                            channel != null -> "live:${channel.id}"
                            movie != null -> "vod:${movie.id}"
                            itemSeries != null -> "series:${itemSeries.id}"
                            else -> ""
                        }
                        if (channel != null) {
                            MediaCard(
                                title = channel.name,
                                subtitle = card.entry.subtitle.ifBlank {
                                    stringResource(R.string.home_last_watched)
                                },
                                imageUrl = channel.logoUrl,
                                favorite = favorites.contains(favoriteKey),
                                poster = false,
                                progress = card.entry.progress,
                                badge = stringResource(R.string.home_badge_continue),
                                onClick = { onPlayChannel(channel) },
                                onToggleFavorite = { onToggleFavorite(favoriteKey) },
                                onFocused = { onItemFocused(favoriteKey) },
                                modifier = focusAt(favoriteKey).width(channelWidth),
                            )
                        } else {
                            MobilePosterCard(
                                title = card.entry.title,
                                subtitle = card.entry.subtitle.takeIf { it.isNotBlank() },
                                imageUrl = card.entry.imageUrl,
                                favorite = favorites.contains(favoriteKey),
                                progress = card.entry.progress,
                                onClick = {
                                    when {
                                        movie != null -> onPlayMovie(movie)
                                        itemSeries != null ->
                                            onOpenSeries(itemSeries, card.episodeId)
                                    }
                                },
                                onToggleFavorite = { onToggleFavorite(favoriteKey) },
                                onFocused = { onItemFocused(favoriteKey) },
                                modifier = focusAt(favoriteKey).width(posterWidth),
                            )
                        }
                    }
                }
            }
        }

        if (favoriteChannels.isNotEmpty()) {
            item(key = "favourite_channels") {
                Rail(title = stringResource(R.string.home_row_favorite_channels)) {
                    items(favoriteChannels, key = { it.id }) { channel ->
                        MediaCard(
                            title = channel.name,
                            subtitle = channel.groupTitle,
                            imageUrl = channel.logoUrl,
                            favorite = true,
                            poster = false,
                            onClick = { onPlayChannel(channel) },
                            onToggleFavorite = { onToggleFavorite("live:${channel.id}") },
                            onFocused = { onItemFocused("live:${channel.id}") },
                            modifier = focusAt("live:${channel.id}").width(channelWidth),
                        )
                    }
                }
            }
        }

        if (favoriteMovies.isNotEmpty()) {
            item(key = "favourite_movies") {
                Rail(title = stringResource(R.string.home_row_favorite_movies)) {
                    items(favoriteMovies, key = { it.id }) { movie ->
                        MobilePosterCard(
                            title = movie.name,
                            subtitle = movie.year,
                            imageUrl = movie.logoUrl,
                            rating = formatRating(movie.rating),
                            favorite = true,
                            onClick = { onPlayMovie(movie) },
                            onToggleFavorite = { onToggleFavorite("vod:${movie.id}") },
                            onFocused = { onItemFocused("vod:${movie.id}") },
                            modifier = focusAt("vod:${movie.id}").width(posterWidth),
                        )
                    }
                }
            }
        }

        if (favoriteSeries.isNotEmpty()) {
            item(key = "favourite_series") {
                Rail(title = stringResource(R.string.home_row_favorite_series)) {
                    items(favoriteSeries, key = { it.id }) { item ->
                        MobilePosterCard(
                            title = item.name,
                            subtitle = item.year ?: item.groupTitle,
                            imageUrl = item.coverUrl,
                            rating = formatRating(item.rating),
                            favorite = true,
                            onClick = { onOpenSeries(item, null) },
                            onToggleFavorite = { onToggleFavorite("series:${item.id}") },
                            onFocused = { onItemFocused("series:${item.id}") },
                            modifier = focusAt("series:${item.id}").width(posterWidth),
                        )
                    }
                }
            }
        }

        if (newestMovies.isNotEmpty()) {
            item(key = "new_movies") {
                Rail(
                    title = stringResource(R.string.home_row_new_movies),
                    onShowAll = onOpenMovies,
                ) {
                    items(newestMovies, key = { it.id }) { movie ->
                        MobilePosterCard(
                            title = movie.name,
                            subtitle = movie.groupTitle,
                            imageUrl = movie.logoUrl,
                            rating = formatRating(movie.rating),
                            favorite = favorites.contains("vod:${movie.id}"),
                            onClick = { onPlayMovie(movie) },
                            onToggleFavorite = { onToggleFavorite("vod:${movie.id}") },
                            onFocused = { onItemFocused("vod:${movie.id}") },
                            modifier = focusAt("vod:${movie.id}").width(posterWidth),
                        )
                    }
                }
            }
        }

        if (newestSeries.isNotEmpty()) {
            item(key = "new_series") {
                Rail(
                    title = stringResource(R.string.home_row_new_series),
                    onShowAll = onOpenSeriesTab,
                ) {
                    items(newestSeries, key = { it.id }) { item ->
                        MobilePosterCard(
                            title = item.name,
                            subtitle = item.year ?: item.groupTitle,
                            imageUrl = item.coverUrl,
                            rating = formatRating(item.rating),
                            favorite = favorites.contains("series:${item.id}"),
                            onClick = { onOpenSeries(item, null) },
                            onToggleFavorite = { onToggleFavorite("series:${item.id}") },
                            onFocused = { onItemFocused("series:${item.id}") },
                            modifier = focusAt("series:${item.id}").width(posterWidth),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Rail(
    title: String,
    onShowAll: (() -> Unit)? = null,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    Column {
        MobileSectionHeader(
            title = title,
            action = if (onShowAll != null) {
                {
                    MobileTextAction(
                        label = stringResource(R.string.home_show_all),
                        onClick = onShowAll,
                    )
                }
            } else {
                null
            },
        )
        Spacer(modifier = Modifier.height(Space.md))
        LazyRow(
            contentPadding = PaddingValues(horizontal = Space.lg),
            horizontalArrangement = Arrangement.spacedBy(Space.md),
            content = content,
        )
    }
}

