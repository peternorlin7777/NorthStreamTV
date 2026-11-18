package com.northstream.tv.ui.mobile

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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.northstream.tv.R
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.MediaCard
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.valueOrNull
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

/** A "continue watching" entry already resolved against the loaded catalogs. */
private data class ResumeCard(
    val entry: ContinueWatchingEntry,
    val channel: Channel? = null,
    val movie: Movie? = null,
    val series: SeriesSummary? = null,
    val episodeId: String? = null,
)

/**
 * Phone start screen: the profile name, a quick jump to Live TV, then only the rails that have
 * content. The same data the TV home uses, laid out for vertical scrolling and thumbs.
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
) {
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
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "header") {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    text = source.name,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
                if (summary.isNotBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenLive) {
                        Text(stringResource(R.string.home_live_cta))
                    }
                    OutlinedButton(onClick = onOpenMovies) {
                        Text(stringResource(R.string.nav_movies))
                    }
                }
            }
        }

        if (resumes.isNotEmpty()) {
            item(key = "continue") {
                Rail(
                    title = stringResource(R.string.home_row_continue),
                ) {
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
                                modifier = Modifier.width(190.dp),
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
                                modifier = Modifier.width(122.dp),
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
                            modifier = Modifier.width(190.dp),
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
                            modifier = Modifier.width(122.dp),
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
                            modifier = Modifier.width(122.dp),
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
                            modifier = Modifier.width(122.dp),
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
                            modifier = Modifier.width(122.dp),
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
                    TextButton(onClick = onShowAll) {
                        Text(stringResource(R.string.home_show_all))
                    }
                }
            } else {
                null
            },
        )
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}
