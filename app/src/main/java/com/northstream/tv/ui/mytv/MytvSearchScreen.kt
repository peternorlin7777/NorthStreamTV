package com.northstream.tv.ui.mytv

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.data.local.MytvRecentSearchStore
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.valueOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private sealed interface SearchHit {
    val key: String
    val title: String
    val subtitle: String
    val poster: Boolean

    data class ChannelHit(val channel: Channel) : SearchHit {
        override val key = "channel_${channel.id}"
        override val title = channel.name
        override val subtitle = channel.groupTitle
        override val poster = false
    }

    data class MovieHit(val movie: Movie) : SearchHit {
        override val key = "movie_${movie.id}"
        override val title = movie.name
        override val subtitle = listOfNotNull(
            movie.year,
            movie.groupTitle.takeIf { it.isNotBlank() && it != "—" },
            formatRating(movie.rating)?.let { "★ $it" },
        ).joinToString(" · ")
        override val poster = true
    }

    data class SeriesHit(val series: SeriesSummary) : SearchHit {
        override val key = "series_${series.id}"
        override val title = series.name
        override val subtitle = listOfNotNull(
            series.year,
            series.groupTitle.takeIf { it.isNotBlank() && it != "—" },
        ).joinToString(" · ")
        override val poster = true
    }
}

private data class SearchGroup(
    @param:StringRes val titleRes: Int,
    val hits: List<SearchHit>,
)

/**
 * Search in the MYTVOnline+ layout: a wide dark-grey search bar, "Senaste sökningar" and the
 * centred "Ingen historia" when nothing has been searched yet. No bottom navigation and no ads.
 */
@Composable
fun MytvSearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    live: Loadable<CatalogData<Channel>>,
    movies: Loadable<CatalogData<Movie>>,
    series: Loadable<CatalogData<SeriesSummary>>,
    recents: List<String>,
    onAddRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val channels = live.valueOrNull()?.items.orEmpty()
    val movieItems = movies.valueOrNull()?.items.orEmpty()
    val seriesItems = series.valueOrNull()?.items.orEmpty()
    val trimmed = query.trim()
    val loading = live is Loadable.Loading || movies is Loadable.Loading || series is Loadable.Loading
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(120)
        runCatching { focusRequester.requestFocus() }
    }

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
                buildSearchGroups(trimmed, channels, movieItems, seriesItems)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_search"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MytvIconButton(
                icon = MytvIcons.Back,
                description = stringResource(R.string.back),
                onClick = onBack,
                modifier = Modifier.testTag("mytv_search_back"),
            )
            Spacer(modifier = Modifier.width(4.dp))
            MytvSearchField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.mytv_search_placeholder),
                onSearch = { if (trimmed.length >= MIN_QUERY_LENGTH) onAddRecent(trimmed) },
                fieldModifier = Modifier
                    .focusRequester(focusRequester)
                    .testTag("mytv_search_field"),
                modifier = Modifier.weight(1f),
            )
        }

        if (trimmed.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = stringResource(R.string.mytv_recent_searches),
                    style = MytvType.tab.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 8.dp),
                )
                if (recents.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.mytv_no_history),
                            style = MytvType.body.copy(
                                color = MytvColors.TextSecondary,
                                fontSize = 15.sp,
                            ),
                            modifier = Modifier.testTag("mytv_no_history"),
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        items(recents, key = { it }) { recent ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .mytvFocus(RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button) { onQueryChange(recent) }
                                    .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = MytvIcons.Search,
                                    contentDescription = null,
                                    tint = MytvColors.TextMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = recent,
                                    style = MytvType.body.copy(
                                        color = MytvColors.TextPrimary,
                                        fontSize = 15.sp,
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                MytvIconButton(
                                    icon = MytvIcons.Close,
                                    description = stringResource(R.string.mytv_remove_search),
                                    onClick = { onRemoveRecent(recent) },
                                    iconSize = 18.dp,
                                    tint = MytvColors.TextMuted,
                                    modifier = Modifier.testTag("mytv_recent_remove_$recent"),
                                )
                            }
                        }
                    }
                }
            }
        } else if (trimmed.length < MIN_QUERY_LENGTH) {
            MytvEmpty(
                message = stringResource(R.string.search_prompt_hint_mobile, MIN_QUERY_LENGTH),
                modifier = Modifier.weight(1f),
            )
        } else if (loading && groups.isEmpty()) {
            MytvLoading(
                message = stringResource(R.string.search_loading),
                modifier = Modifier.weight(1f),
            )
        } else if (groups.isEmpty()) {
            MytvEmpty(
                message = stringResource(R.string.search_no_hits, trimmed),
                hint = stringResource(R.string.search_no_hits_hint),
                modifier = Modifier.weight(1f),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            ) {
                groups.forEach { group ->
                    item(key = "header_${group.titleRes}") {
                        Text(
                            text = stringResource(group.titleRes).uppercase(),
                            style = MytvType.caption.copy(
                                letterSpacing = 1.2.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                        )
                    }
                    items(group.hits, key = { it.key }) { hit ->
                        SearchHitRow(
                            hit = hit,
                            onClick = {
                                onAddRecent(trimmed)
                                when (hit) {
                                    is SearchHit.ChannelHit -> onPlayChannel(hit.channel)
                                    is SearchHit.MovieHit -> onOpenMovie(hit.movie)
                                    is SearchHit.SeriesHit -> onOpenSeries(hit.series)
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
private fun SearchHitRow(hit: SearchHit, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .mytvFocus(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(if (hit.poster) 42.dp else 60.dp)
                .height(if (hit.poster) 56.dp else 38.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MytvColors.CardRaised),
            contentAlignment = Alignment.Center,
        ) {
            val imageUrl = when (hit) {
                is SearchHit.ChannelHit -> hit.channel.logoUrl
                is SearchHit.MovieHit -> hit.movie.logoUrl
                is SearchHit.SeriesHit -> hit.series.coverUrl
            }
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = if (hit.poster) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = hit.title.trim().take(1).uppercase().ifEmpty { "?" },
                    style = MytvType.caption,
                    color = MytvColors.TextMuted,
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = hit.title,
                style = MytvType.cardTitle.copy(fontSize = 14.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (hit.subtitle.isNotBlank()) {
                Text(
                    text = hit.subtitle,
                    style = MytvType.caption,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = MytvIcons.ChevronRight,
            contentDescription = null,
            tint = MytvColors.TextMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun buildSearchGroups(
    query: String,
    channels: List<Channel>,
    movies: List<Movie>,
    series: List<SeriesSummary>,
): List<SearchGroup> {
    fun String.matches(): Boolean = contains(query, ignoreCase = true)

    val channelHits = channels.asSequence()
        .filter { it.name.matches() || it.groupTitle.matches() }
        .take(MAX_PER_GROUP)
        .map { SearchHit.ChannelHit(it) }
        .toList()
    val movieHits = movies.asSequence()
        .filter { it.name.matches() || it.genre?.matches() == true }
        .take(MAX_PER_GROUP)
        .map { SearchHit.MovieHit(it) }
        .toList()
    val seriesHits = series.asSequence()
        .filter { it.name.matches() }
        .take(MAX_PER_GROUP)
        .map { SearchHit.SeriesHit(it) }
        .toList()

    return listOfNotNull(
        SearchGroup(R.string.search_group_channels, channelHits).takeIf { it.hits.isNotEmpty() },
        SearchGroup(R.string.search_group_movies, movieHits).takeIf { it.hits.isNotEmpty() },
        SearchGroup(R.string.search_group_series, seriesHits).takeIf { it.hits.isNotEmpty() },
    )
}

private const val MIN_QUERY_LENGTH = 2
private const val MAX_PER_GROUP = 30
