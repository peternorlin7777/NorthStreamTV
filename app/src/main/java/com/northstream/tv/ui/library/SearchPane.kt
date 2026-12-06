package com.northstream.tv.ui.library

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.annotation.StringRes
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.data.epg.GuideProgramme
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.GlassPanel
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.PageHeader
import com.northstream.tv.ui.components.StatusBadge
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.AccentSoft
import com.northstream.tv.ui.theme.Rating
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.TextSecondary
import com.northstream.tv.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** One hit in the unified search, already resolved against the loaded catalogs. */
private sealed interface SearchHit {
    val key: String
    val title: String
    val subtitle: String
    @get:StringRes val badgeRes: Int

    data class ChannelHit(val channel: Channel) : SearchHit {
        override val key = "search_channel_${channel.id}"
        override val title = channel.name
        override val subtitle = channel.groupTitle
        override val badgeRes = R.string.search_badge_channel
    }

    data class MovieHit(val movie: Movie) : SearchHit {
        override val key = "search_movie_${movie.id}"
        override val title = movie.name
        override val subtitle = listOfNotNull(
            movie.groupTitle,
            movie.year,
            formatRating(movie.rating)?.let { "★ $it" },
        ).joinToString(" · ")
        override val badgeRes = R.string.search_badge_movie
    }

    data class SeriesHit(val series: SeriesSummary) : SearchHit {
        override val key = "search_series_${series.id}"
        override val title = series.name
        override val subtitle = listOfNotNull(series.groupTitle, series.year).joinToString(" · ")
        override val badgeRes = R.string.search_badge_series
    }

    data class ProgrammeHit(
        val channel: Channel,
        val programme: GuideProgramme,
    ) : SearchHit {
        override val key = "search_programme_${channel.id}_${programme.id}"
        override val title = programme.title
        override val subtitle = "${channel.name} · ${formatTime(programme.startMillis)}–" +
            formatTime(programme.endMillis)
        override val badgeRes = R.string.search_badge_program
    }
}

/** A titled group of hits. Groups with no hits never exist, so no empty headings are shown. */
private data class SearchGroup(
    @param:StringRes val titleRes: Int,
    val tag: String,
    val hits: List<SearchHit>,
)

/**
 * Unified search over everything the profile has loaded: channels, movies, series and — when the
 * provider publishes a guide — programmes. Hits open directly: a channel or programme starts
 * playback, a movie or series opens its information view.
 *
 * The search is local and bounded ([MAX_PER_GROUP]) so a catalog with tens of thousands of movies
 * costs one scan per query, never a network request.
 */
@Composable
fun SearchPane(
    query: String,
    onQueryChange: (String) -> Unit,
    live: Loadable<CatalogData<Channel>>,
    movies: Loadable<CatalogData<Movie>>,
    series: Loadable<CatalogData<SeriesSummary>>,
    guide: Loadable<GuideResult>?,
    onPlayChannel: (Channel) -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
    focusRestore: FocusRestoreRequest = FocusRestoreRequest(),
    modifier: Modifier = Modifier,
) {
    // The query lives in the workspace, so a character typed outside the field can open Sök with
    // it already written, and the search survives a trip to a detail pane.
    val searchFocus = remember { FocusRequester() }

    val channels = live.valueOrNull()?.items.orEmpty()
    val movieItems = movies.valueOrNull()?.items.orEmpty()
    val seriesItems = series.valueOrNull()?.items.orEmpty()
    val readyGuide = (guide as? Loadable.Ready)?.value as? GuideResult.Ready

    val trimmed = query.trim()
    // One query scans every loaded catalog and the whole guide, so it runs off the UI thread after
    // a short debounce: the previous hits stay visible until the next result is ready.
    var groups by remember { mutableStateOf<List<SearchGroup>>(emptyList()) }
    LaunchedEffect(trimmed, channels, movieItems, seriesItems, readyGuide) {
        groups = if (trimmed.length < MIN_QUERY_LENGTH) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) {
                delay(SEARCH_DEBOUNCE_MILLIS)
                buildSearchGroups(trimmed, channels, movieItems, seriesItems, readyGuide)
            }
        }
    }
    val loading = live is Loadable.Loading || movies is Loadable.Loading || series is Loadable.Loading

    // Typing keeps focus in the field; D-pad Down moves into the results, which is what a remote
    // user expects. Returning from a player puts focus back on the field, but returning from a
    // detail pane has to land on the hit that was opened: the field must not swallow that focus.
    val resultsState = rememberLazyListState()
    val hitFocus = remember { FocusRequester() }
    var restoredHitKey by remember { mutableStateOf<String?>(null) }

    // The pane is recreated when the detail closes, so the result list is rebuilt here: the
    // restore waits for it (it re-runs when `groups` arrives) instead of falling back to the
    // field just because the first composition has no hits yet.
    LaunchedEffect(focusRestore.token, groups) {
        val wanted = focusRestore.key
        if (wanted == null) {
            restoredHitKey = null
            searchFocus.requestFocusWhenReady()
            return@LaunchedEffect
        }
        // A header sits above each group, so the flat row index already accounts for them.
        val rowIndex = groups
            .flatMap { group -> listOf<String?>(null) + group.hits.map { it.key } }
            .indexOf(wanted)
        if (rowIndex < 0) {
            if (groups.isEmpty()) return@LaunchedEffect
            restoredHitKey = null
            searchFocus.requestFocusWhenReady()
            return@LaunchedEffect
        }
        restoredHitKey = wanted
        resultsState.scrollToItem(rowIndex)
        hitFocus.requestFocusWhenReady()
    }

    Column(modifier = modifier.fillMaxSize().testTag("search_pane")) {
        PageHeader(title = stringResource(R.string.search_title))

        Spacer(modifier = Modifier.height(Space.md))

        // The field sits on its own glass bar: the one thing a viewer touches in this section, so it
        // is the only raised surface above the results.
        GlassPanel(modifier = Modifier.fillMaxWidth(), contentPadding = 10) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.md),
            ) {
                TvTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    label = stringResource(R.string.search_hint),
                    modifier = Modifier
                        .width(480.dp)
                        .focusRequester(searchFocus)
                        .testTag("search_field"),
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(
                        R.string.search_stats,
                        channels.size,
                        movieItems.size,
                        seriesItems.size,
                    ),
                    style = Type.numeric,
                )
            }
        }

        Spacer(modifier = Modifier.height(Space.lg))

        when {
            trimmed.length < MIN_QUERY_LENGTH -> EmptyPane(
                message = stringResource(R.string.search_prompt),
                hint = stringResource(R.string.search_prompt_hint, MIN_QUERY_LENGTH),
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
                state = resultsState,
                modifier = Modifier.fillMaxSize().testTag("search_results"),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
                contentPadding = PaddingValues(bottom = Space.xl),
            ) {
                groups.forEach { group ->
                    item(key = "header_${group.tag}") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = Space.sm, top = Space.md, bottom = Space.xs)
                                .testTag("search_group_${group.tag}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(group.titleRes),
                                style = Type.section.copy(color = Accent),
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${group.hits.size}",
                                style = Type.numeric,
                            )
                        }
                    }
                    items(group.hits, key = { hit -> hit.key }) { hit ->
                        SearchHitRow(
                            hit = hit,
                            modifier = if (hit.key == restoredHitKey) {
                                Modifier.focusRequester(hitFocus)
                            } else {
                                Modifier
                            },
                            onClick = {
                                when (hit) {
                                    is SearchHit.ChannelHit -> onPlayChannel(hit.channel)
                                    is SearchHit.MovieHit -> onOpenMovie(hit.movie)
                                    is SearchHit.SeriesHit -> onOpenSeries(hit.series)
                                    is SearchHit.ProgrammeHit -> onPlayChannel(hit.channel)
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
    hit: SearchHit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusableTile(
        onClick = onClick,
        contentPadding = 12,
        modifier = modifier
            .fillMaxWidth()
            .testTag(hit.key),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            StatusBadge(text = stringResource(hit.badgeRes), color = hit.badgeColor())
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = hit.title,
                    style = Type.cardTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = hit.subtitle,
                    style = Type.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(text = "›", style = Type.section, color = Accent)
        }
    }
}

/** Each kind of hit gets its own badge colour, so a mixed result list is scannable at a glance. */
private fun SearchHit.badgeColor(): androidx.compose.ui.graphics.Color = when (this) {
    is SearchHit.ChannelHit -> Accent
    is SearchHit.MovieHit -> Rating
    is SearchHit.SeriesHit -> AccentSoft
    is SearchHit.ProgrammeHit -> TextSecondary
}

private fun buildSearchGroups(
    query: String,
    channels: List<Channel>,
    movies: List<Movie>,
    series: List<SeriesSummary>,
    guide: GuideResult.Ready?,
): List<SearchGroup> {
    fun String.matches(): Boolean = contains(query, ignoreCase = true)

    val channelHits = channels
        .asSequence()
        .filter { it.name.matches() || it.groupTitle.matches() }
        .take(MAX_PER_GROUP)
        .map { SearchHit.ChannelHit(it) }
        .toList()

    val movieHits = movies
        .asSequence()
        .filter { it.name.matches() || it.genre?.matches() == true }
        .take(MAX_PER_GROUP)
        .map { SearchHit.MovieHit(it) }
        .toList()

    val seriesHits = series
        .asSequence()
        .filter { it.name.matches() }
        .take(MAX_PER_GROUP)
        .map { SearchHit.SeriesHit(it) }
        .toList()

    // Programme hits need the bulk guide; without it the group simply does not appear.
    val programmeHits = guide
        ?.channels
        .orEmpty()
        .asSequence()
        .flatMap { row ->
            row.programmes.asSequence()
                .filter { it.title.matches() || it.description.matches() }
                .map { SearchHit.ProgrammeHit(row.channel, it) }
        }
        .take(MAX_PER_GROUP)
        .toList()

    return listOfNotNull(
        SearchGroup(R.string.search_group_channels, "kanaler", channelHits)
            .takeIf { it.hits.isNotEmpty() },
        SearchGroup(R.string.search_group_movies, "filmer", movieHits)
            .takeIf { it.hits.isNotEmpty() },
        SearchGroup(R.string.search_group_series, "serier", seriesHits)
            .takeIf { it.hits.isNotEmpty() },
        SearchGroup(R.string.search_group_programs, "program", programmeHits)
            .takeIf { it.hits.isNotEmpty() },
    )
}

private const val MIN_QUERY_LENGTH = 2
private const val MAX_PER_GROUP = 40
private const val SEARCH_DEBOUNCE_MILLIS = 120L
