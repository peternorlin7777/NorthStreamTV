package com.northstream.tv.ui.mobile

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.northstream.tv.R
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.valueOrNull
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface MobileSearchHit {
    val key: String
    val title: String
    val subtitle: String
    @get:StringRes val badgeRes: Int

    data class ChannelHit(val channel: Channel) : MobileSearchHit {
        override val key = "mobile_search_channel_${channel.id}"
        override val title = channel.name
        override val subtitle = channel.groupTitle
        override val badgeRes = R.string.search_badge_channel
    }

    data class MovieHit(val movie: Movie) : MobileSearchHit {
        override val key = "mobile_search_movie_${movie.id}"
        override val title = movie.name
        override val subtitle = listOfNotNull(
            movie.groupTitle,
            movie.year,
            formatRating(movie.rating)?.let { "★ $it" },
        ).joinToString(" · ")
        override val badgeRes = R.string.search_badge_movie
    }

    data class SeriesHit(val series: SeriesSummary) : MobileSearchHit {
        override val key = "mobile_search_series_${series.id}"
        override val title = series.name
        override val subtitle = listOfNotNull(series.groupTitle, series.year).joinToString(" · ")
        override val badgeRes = R.string.search_badge_series
    }
}

private data class SearchGroup(
    @param:StringRes val titleRes: Int,
    val hits: List<MobileSearchHit>,
)

/**
 * Local search over the catalogs the profile has already loaded. The query is debounced by
 * running the scan on a background dispatcher; the previous results stay visible until the next
 * answer is ready, and every hit opens the same player or detail pane as the rest of the app.
 */
@Composable
fun MobileSearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    live: Loadable<CatalogData<Channel>>,
    movies: Loadable<CatalogData<Movie>>,
    series: Loadable<CatalogData<SeriesSummary>>,
    onPlayChannel: (Channel) -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val channels = live.valueOrNull()?.items.orEmpty()
    val movieItems = movies.valueOrNull()?.items.orEmpty()
    val seriesItems = series.valueOrNull()?.items.orEmpty()
    val trimmed = query.trim()
    val loading = live is Loadable.Loading || movies is Loadable.Loading || series is Loadable.Loading

    val groups by produceState(
        initialValue = emptyList<SearchGroup>(),
        trimmed,
        channels,
        movieItems,
        seriesItems,
    ) {
        value = if (trimmed.length < MIN_QUERY_LENGTH) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) {
                buildGroups(trimmed, channels, movieItems, seriesItems)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("mobile_search"),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Text(
            text = stringResource(
                R.string.search_stats,
                channels.size,
                movieItems.size,
                seriesItems.size,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        when {
            trimmed.length < MIN_QUERY_LENGTH -> EmptyPane(
                message = stringResource(R.string.search_prompt),
                hint = stringResource(R.string.search_prompt_hint_mobile, MIN_QUERY_LENGTH),
                modifier = Modifier.weight(1f),
            )

            loading && groups.isEmpty() -> LoadingPane(
                message = stringResource(R.string.search_loading),
                modifier = Modifier.weight(1f),
            )

            groups.isEmpty() -> EmptyPane(
                message = stringResource(R.string.search_no_hits, trimmed),
                hint = stringResource(R.string.search_no_hits_hint),
                modifier = Modifier.weight(1f),
            )

            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                groups.forEach { group ->
                    item(key = "header_${group.titleRes}") {
                        Text(
                            text = stringResource(group.titleRes),
                            style = MaterialTheme.typography.titleSmall,
                            color = Accent,
                            modifier = Modifier.padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 14.dp,
                                bottom = 4.dp,
                            ),
                        )
                    }
                    items(group.hits, key = { it.key }) { hit ->
                        SearchHitRow(
                            hit = hit,
                            onClick = {
                                when (hit) {
                                    is MobileSearchHit.ChannelHit -> onPlayChannel(hit.channel)
                                    is MobileSearchHit.MovieHit -> onOpenMovie(hit.movie)
                                    is MobileSearchHit.SeriesHit -> onOpenSeries(hit.series)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchHitRow(
    hit: MobileSearchHit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(hit.badgeRes),
            style = MaterialTheme.typography.labelSmall,
            color = Accent,
            modifier = Modifier.width(66.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = hit.title,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = hit.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun buildGroups(
    query: String,
    channels: List<Channel>,
    movies: List<Movie>,
    series: List<SeriesSummary>,
): List<SearchGroup> {
    fun String.matches(): Boolean = contains(query, ignoreCase = true)

    val channelHits = channels
        .asSequence()
        .filter { it.name.matches() || it.groupTitle.matches() }
        .take(MAX_PER_GROUP)
        .map { MobileSearchHit.ChannelHit(it) }
        .toList()

    val movieHits = movies
        .asSequence()
        .filter { it.name.matches() || it.genre?.matches() == true }
        .take(MAX_PER_GROUP)
        .map { MobileSearchHit.MovieHit(it) }
        .toList()

    val seriesHits = series
        .asSequence()
        .filter { it.name.matches() }
        .take(MAX_PER_GROUP)
        .map { MobileSearchHit.SeriesHit(it) }
        .toList()

    return listOfNotNull(
        SearchGroup(R.string.search_group_channels, channelHits)
            .takeIf { it.hits.isNotEmpty() },
        SearchGroup(R.string.search_group_movies, movieHits)
            .takeIf { it.hits.isNotEmpty() },
        SearchGroup(R.string.search_group_series, seriesHits)
            .takeIf { it.hits.isNotEmpty() },
    )
}

private const val MIN_QUERY_LENGTH = 2
private const val MAX_PER_GROUP = 30
