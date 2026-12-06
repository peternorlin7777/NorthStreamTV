package com.northstream.tv.ui.mobile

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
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
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type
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
 * Local search over the catalogs the profile has already loaded.
 *
 * The query is scanned on a background dispatcher; the previous results stay visible until the next
 * answer is ready, and every hit opens the same player or detail pane as the rest of the app. Hits
 * are 64 dp rows on a soft card, grouped by kind, with the kind shown as an accent label instead of
 * a Material list header.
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
    /** Bumped when a detail view closes: the hit that opened it takes focus back. */
    focusRestoreToken: Int = 0,
    /** Key of the hit that had focus last; see [focusRestoreToken]. */
    focusRestoreKey: String? = null,
    onItemFocused: (String) -> Unit = {},
) {
    val focusRequesters = remember { mutableMapOf<String, FocusRequester>() }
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

    LaunchedEffect(focusRestoreToken, groups) {
        if (focusRestoreToken == 0) return@LaunchedEffect
        val key = focusRestoreKey ?: return@LaunchedEffect
        // The hits are computed off the main thread, so the row may appear a few frames after the
        // screen returns; wait for it instead of giving up on the first frame.
        repeat(60) {
            val requester = focusRequesters[key]
            if (requester != null) {
                runCatching { requester.requestFocus() }
                return@LaunchedEffect
            }
            withFrameNanos { }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("mobile_search"),
    ) {
        Column(modifier = Modifier.padding(horizontal = Space.lg)) {
            Text(
                text = stringResource(R.string.search_title).uppercase(),
                style = Type.eyebrow,
            )
            Spacer(modifier = Modifier.height(Space.sm))
            MobileSearchField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.search_hint),
                modifier = Modifier.testTag("mobile_search_field"),
            )
            Spacer(modifier = Modifier.height(Space.sm))
            Text(
                text = stringResource(
                    R.string.search_stats,
                    channels.size,
                    movieItems.size,
                    seriesItems.size,
                ),
                style = Type.caption,
            )
            Spacer(modifier = Modifier.height(Space.md))
        }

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
                contentPadding = PaddingValues(
                    start = Space.lg,
                    end = Space.lg,
                    bottom = Space.xxl,
                ),
                verticalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                groups.forEach { group ->
                    item(key = "header_${group.titleRes}") {
                        Text(
                            text = stringResource(group.titleRes).uppercase(),
                            style = Type.eyebrow,
                            modifier = Modifier.padding(top = Space.md, bottom = Space.xs),
                        )
                    }
                    items(group.hits, key = { it.key }) { hit ->
                        SearchHitRow(
                            hit = hit,
                            modifier = Modifier.focusRequester(
                                focusRequesters.getOrPut(hit.key) { FocusRequester() },
                            ),
                            onFocused = { onItemFocused(hit.key) },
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
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .background(SurfaceDark.copy(alpha = 0.6f))
            .mobileFocusRing(RoundedCornerShape(Radius.md))
            .onFocusChanged { if (it.isFocused) onFocused() }
            .clickable(onClick = onClick)
            .padding(horizontal = Space.md, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(64.dp)
                .clip(RoundedCornerShape(Radius.xs))
                .background(Accent.copy(alpha = 0.12f))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(hit.badgeRes),
                style = Type.eyebrow.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.width(Space.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = hit.title,
                style = Type.cardTitle,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = hit.subtitle,
                style = Type.caption,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = "›",
            style = Type.section,
            color = TextMuted,
            modifier = Modifier.padding(start = Space.sm),
        )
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
