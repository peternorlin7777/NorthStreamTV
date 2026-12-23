package com.northstream.tv.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.data.local.FavoriteKind
import com.northstream.tv.data.local.GroupKey
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.MediaCard
import com.northstream.tv.ui.components.PageHeader
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.CardSize
import com.northstream.tv.ui.theme.Divider
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type

/**
 * One grid slot: a saved group (a shortcut to that category) or a starred item. Groups come first
 * so a viewer who saves whole categories reaches them without scrolling past every single item.
 */
private sealed interface FavoritesEntry {
    val key: String

    data class Group(
        val scope: GroupScope,
        val name: String,
        val itemCount: Int,
    ) : FavoritesEntry {
        override val key: String get() = GroupKey(scope, name).key
    }

    data class Item(
        override val key: String,
        val title: String,
        val subtitle: String?,
        val imageUrl: String?,
        val poster: Boolean,
        val request: PlaybackRequest? = null,
        val series: SeriesSummary? = null,
    ) : FavoritesEntry
}

/**
 * The starred channels, movies and series, split into one category each instead of a single mixed
 * list: `Kanaler`, `Filmer` and `Serier` are the only chips, and a saved group shows up first in
 * its own category.
 *
 * Favourites are resolved by key against the catalogs that are already in memory, so opening this
 * view costs no network request and a temporarily failing catalog never deletes anything: the
 * stored key simply stays until the item is available again.
 */
@Composable
fun FavoritesPane(
    source: PlaylistSource,
    live: Loadable<CatalogData<Channel>>,
    movies: Loadable<CatalogData<Movie>>,
    series: Loadable<CatalogData<SeriesSummary>>,
    favorites: FavoriteKeys,
    onToggleFavorite: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
    onOpenGroup: (GroupScope, String) -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    onKindSelected: (FavoriteKind) -> Unit = {},
    liveOrder: ContentSort = ContentSort.DEFAULT,
    movieOrder: ContentSort = ContentSort.DEFAULT,
    seriesOrder: ContentSort = ContentSort.DEFAULT,
    onSortChange: (FavoriteKind, ContentSort) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    var kind by remember(source.id) { mutableStateOf(FavoriteKind.CHANNEL) }
    val firstFocus = remember { FocusRequester() }
    var focusGranted by remember { mutableStateOf(false) }

    val channels = live.valueOrNull()?.items.orEmpty()
    val movieItems = movies.valueOrNull()?.items.orEmpty()
    val seriesItems = series.valueOrNull()?.items.orEmpty()

    // The favourites follow the order chosen in the matching catalog, so an alphabetical film
    // list gives an alphabetical favourites list for filmer without a second setting.
    val orderedChannels = remember(channels, liveOrder) { channelSort(liveOrder).apply(channels) }
    val orderedMovies = remember(movieItems, movieOrder) { movieSort(movieOrder).apply(movieItems) }
    val orderedSeries = remember(seriesItems, seriesOrder) {
        seriesSort(seriesOrder).apply(seriesItems)
    }
    val activeSort: CatalogSort<*> = when (kind) {
        FavoriteKind.CHANNEL, FavoriteKind.GROUP -> channelSort(liveOrder)
        FavoriteKind.MOVIE -> movieSort(movieOrder)
        FavoriteKind.SERIES -> seriesSort(seriesOrder)
    }

    // Count each catalog once instead of scanning a large catalogue per saved group.
    val groupCounts: Map<GroupScope, Map<String, Int>> = remember(channels, movieItems, seriesItems) {
        mapOf(
            GroupScope.LIVE to channels.groupingBy { it.groupTitle }.eachCount(),
            GroupScope.MOVIES to movieItems.groupingBy { it.groupTitle }.eachCount(),
            GroupScope.SERIES to seriesItems.groupingBy { it.groupTitle }.eachCount(),
        )
    }

    val entries = remember(
        source.id,
        kind,
        orderedChannels,
        orderedMovies,
        orderedSeries,
        favorites,
        groupCounts,
    ) {
        buildEntries(
            source = source,
            kind = kind,
            channels = orderedChannels,
            movies = orderedMovies,
            series = orderedSeries,
            favorites = favorites.asSet(),
            groupCounts = groupCounts,
        )
    }
    val counts = remember(favorites, channels, movieItems, seriesItems) {
        categoryOrder.associateWith { category ->
            countFor(category, channels, movieItems, seriesItems, favorites.asSet())
        }
    }
    val stranded = remember(kind, favorites, entries) {
        starredKeys(favorites.asSet(), kind).size - entries.count { it is FavoritesEntry.Item }
    }
    // Only the chosen chip's catalog matters: Serier is not loaded until its chip is opened, and
    // that must not look like the whole view is still loading.
    val loading = when (kind) {
        FavoriteKind.CHANNEL -> live is Loadable.Loading
        FavoriteKind.MOVIE -> movies is Loadable.Loading
        FavoriteKind.SERIES -> series is Loadable.Loading
        FavoriteKind.GROUP -> false
    }

    // Switching category moves the focus onto the first card of the new list.
    LaunchedEffect(kind) { focusGranted = false }
    LaunchedEffect(kind, entries) {
        if (entries.isNotEmpty() && !focusGranted) {
            focusGranted = firstFocus.requestFocusWhenReady()
        }
    }

    Column(modifier = modifier.fillMaxSize().testTag("favorites_pane")) {
        PageHeader(
            title = stringResource(R.string.favorites_title),
            subtitle = pluralStringResource(
                R.plurals.favorites_saved_count,
                favorites.size,
                favorites.size,
            ),
            actions = {
                SortButton(
                    sort = activeSort,
                    onSortChange = { chosen -> onSortChange(kind, chosen) },
                    title = stringResource(R.string.favorites_sort_title),
                    testTagPrefix = "favorites",
                )
            },
        )

        Spacer(modifier = Modifier.height(Space.md))

        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            categoryOrder.forEach { category ->
                val ready = when (category) {
                    FavoriteKind.CHANNEL -> live is Loadable.Ready
                    FavoriteKind.MOVIE -> movies is Loadable.Ready
                    FavoriteKind.SERIES -> series is Loadable.Ready
                    FavoriteKind.GROUP -> true
                }
                val chipLabel = stringResource(category.labelRes)
                TvButton(
                    label = if (ready) {
                        "$chipLabel (${counts[category] ?: 0})"
                    } else {
                        "$chipLabel (…)"
                    },
                    onClick = {
                        kind = category
                        onKindSelected(category)
                    },
                    variant = ButtonVariant.SECONDARY,
                    selected = kind == category,
                    modifier = Modifier.testTag("favorites_filter_${category.prefix}"),
                )
            }
        }

        if (stranded > 0) {
            Spacer(modifier = Modifier.height(Space.sm))
            Text(
                text = pluralStringResource(R.plurals.favorites_stranded, stranded, stranded),
                style = Type.caption,
            )
        }

        Spacer(modifier = Modifier.height(Space.md))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Divider),
        )
        Spacer(modifier = Modifier.height(Space.md))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                entries.isNotEmpty() -> {
                    // A saved group is a 16:9 card and a starred item is a 2:3 poster. They are
                    // never mixed in one row: the cells follow the shape the chip holds, and the
                    // groups get a row of their own as a full-width header item – so the row
                    // scrolls away with the grid instead of permanently shortening it.
                    val groups = entries.filterIsInstance<FavoritesEntry.Group>()
                    val items = entries.filterIsInstance<FavoritesEntry.Item>()
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = favoritesGridMinSize(kind)),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(Space.xs),
                        horizontalArrangement = Arrangement.spacedBy(Space.md),
                        verticalArrangement = Arrangement.spacedBy(Space.md),
                    ) {
                        if (groups.isNotEmpty()) {
                            item(key = "favorites_groups", span = { GridItemSpan(maxLineSpan) }) {
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(Space.md),
                                ) {
                                    itemsIndexed(groups, key = { _, group -> group.key }) { index, group ->
                                        MediaCard(
                                            title = group.name,
                                            subtitle = groupSubtitle(group.scope, group.itemCount),
                                            imageUrl = null,
                                            favorite = true,
                                            poster = false,
                                            badge = stringResource(R.string.favorites_group_badge),
                                            onClick = { onOpenGroup(group.scope, group.name) },
                                            onToggleFavorite = { onToggleFavorite(group.key) },
                                            modifier = Modifier
                                                .width(favoritesCardWidth(poster = false))
                                                .then(
                                                    if (index == 0) {
                                                        Modifier.focusRequester(firstFocus)
                                                    } else {
                                                        Modifier
                                                    },
                                                ),
                                            testTag = "favorites_group_${group.scope.id}_${group.name}",
                                            favoriteTestTag = "favorites_group_toggle_${group.scope.id}_${group.name}",
                                        )
                                    }
                                }
                            }
                        }

                        itemsIndexed(items, key = { _, entry -> entry.key }) { index, entry ->
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                MediaCard(
                                    title = entry.title,
                                    subtitle = entry.subtitle,
                                    imageUrl = entry.imageUrl,
                                    favorite = true,
                                    poster = entry.poster,
                                    onClick = {
                                        entry.series?.let(onOpenSeries) ?: entry.request?.let(onPlay)
                                    },
                                    onToggleFavorite = { onToggleFavorite(entry.key) },
                                    modifier = Modifier
                                        .width(favoritesCardWidth(entry.poster))
                                        .then(
                                            // Exactly one node owns the first focus: the group row
                                            // when there is one, otherwise the first item.
                                            if (index == 0 && groups.isEmpty()) {
                                                Modifier.focusRequester(firstFocus)
                                            } else {
                                                Modifier
                                            },
                                        ),
                                    testTag = "favorites_item_${entry.key.replace(':', '_')}",
                                    favoriteTestTag = "favorites_toggle_${entry.key.replace(':', '_')}",
                                )
                            }
                        }
                    }
                }

                loading -> LoadingPane(
                    message = stringResource(R.string.favorites_loading),
                    modifier = Modifier.fillMaxSize(),
                )

                else -> EmptyPane(
                    message = stringResource(
                        R.string.favorites_empty,
                        stringResource(kind.labelRes).lowercase(),
                    ),
                    hint = stringResource(R.string.favorites_empty_hint),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Spacer(modifier = Modifier.height(Space.sm))

        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            TvButton(
                label = stringResource(R.string.favorites_open_live),
                onClick = { onOpenSection(LibrarySection.LIVE) },
                variant = ButtonVariant.GHOST,
                modifier = Modifier.testTag("favorites_open_live"),
            )
            TvButton(
                label = stringResource(R.string.favorites_open_movies),
                onClick = { onOpenSection(LibrarySection.MOVIES) },
                variant = ButtonVariant.GHOST,
                modifier = Modifier.testTag("favorites_open_movies"),
            )
            TvButton(
                label = stringResource(R.string.favorites_open_series),
                onClick = { onOpenSection(LibrarySection.SERIES) },
                variant = ButtonVariant.GHOST,
                modifier = Modifier.testTag("favorites_open_series"),
            )
        }
    }
}

/** Subtitle of a saved group: which catalog it belongs to and how many items it holds now. */
@Composable
private fun groupSubtitle(scope: GroupScope, count: Int): String {
    val quantity = when (scope) {
        GroupScope.LIVE -> R.plurals.group_count_channels
        GroupScope.MOVIES -> R.plurals.group_count_movies
        GroupScope.SERIES -> R.plurals.group_count_series
    }
    return stringResource(
        R.string.favorites_group_subtitle,
        stringResource(scope.labelRes),
        pluralStringResource(quantity, count, count),
    )
}

/** The chips, in the order a viewer thinks of the content. Saved groups live inside each of them. */
private val categoryOrder = listOf(FavoriteKind.CHANNEL, FavoriteKind.MOVIE, FavoriteKind.SERIES)

/** Starred keys of one type, in the order they were stored. */
private fun starredKeys(favorites: Set<String>, kind: FavoriteKind): List<String> =
    favorites.filter { FavoriteKind.fromKey(it) == kind }

private fun scopeOf(kind: FavoriteKind): GroupScope? = when (kind) {
    FavoriteKind.CHANNEL -> GroupScope.LIVE
    FavoriteKind.MOVIE -> GroupScope.MOVIES
    FavoriteKind.SERIES -> GroupScope.SERIES
    FavoriteKind.GROUP -> null
}

/** Saved groups of one category first, then the starred items of that category. */
private fun buildEntries(
    source: PlaylistSource,
    kind: FavoriteKind,
    channels: List<Channel>,
    movies: List<Movie>,
    series: List<SeriesSummary>,
    favorites: Set<String>,
    groupCounts: Map<GroupScope, Map<String, Int>>,
): List<FavoritesEntry> {
    val scope = scopeOf(kind) ?: return emptyList()
    val groups = favorites.mapNotNull(GroupKey::parse)
        .filter { it.scope == scope }
        .sortedBy { it.name }
        .map { group ->
            FavoritesEntry.Group(
                scope = group.scope,
                name = group.name,
                itemCount = groupCounts[group.scope]?.get(group.name) ?: 0,
            )
        }

    val items = when (kind) {
        FavoriteKind.CHANNEL -> channels
            .filter { favorites.contains(FavoriteKind.CHANNEL.key(it.id)) }
            .map { channel ->
                FavoritesEntry.Item(
                    key = FavoriteKind.CHANNEL.key(channel.id),
                    title = channel.name,
                    subtitle = channel.groupTitle.takeIf { it.isNotBlank() },
                    imageUrl = channel.logoUrl,
                    poster = false,
                    request = PlaybackRequests.live(source, channel),
                )
            }

        FavoriteKind.MOVIE -> movies
            .filter { favorites.contains(FavoriteKind.MOVIE.key(it.id)) }
            .map { movie ->
                FavoritesEntry.Item(
                    key = FavoriteKind.MOVIE.key(movie.id),
                    title = movie.name,
                    subtitle = movie.rating?.takeIf { it.isNotBlank() }?.let { "★ $it" }
                        ?: movie.groupTitle.takeIf { it.isNotBlank() },
                    imageUrl = movie.logoUrl,
                    poster = true,
                    request = PlaybackRequests.movie(source, movie),
                )
            }

        FavoriteKind.SERIES -> series
            .filter { favorites.contains(FavoriteKind.SERIES.key(it.id)) }
            .map { summary ->
                FavoritesEntry.Item(
                    key = FavoriteKind.SERIES.key(summary.id),
                    title = summary.name,
                    subtitle = summary.year ?: summary.groupTitle.takeIf { it.isNotBlank() },
                    imageUrl = summary.coverUrl,
                    poster = true,
                    series = summary,
                )
            }

        FavoriteKind.GROUP -> emptyList()
    }

    return groups + items
}

/**
 * The grid's cell width for a chip.
 *
 * Posters and wide channel cards get their own arithmetic: a grid sized for the 164 dp poster
 * would squeeze a 240 dp channel card back towards the cell, which is exactly the mismatch this
 * phase removes. `GridCells.Adaptive` keeps the cell at or above this value, so the card always
 * fits with a symmetric gutter on both sides.
 */
internal fun favoritesGridMinSize(kind: FavoriteKind): Dp =
    if (kind == FavoriteKind.CHANNEL) CardSize.wide else CardSize.poster

/** The width of one favourites card: a 2:3 poster or a 16:9 wide card. */
internal fun favoritesCardWidth(poster: Boolean): Dp =
    if (poster) CardSize.poster else CardSize.wide

/** What the chip says: every starred item of that type plus its saved groups. */
private fun countFor(
    kind: FavoriteKind,
    channels: List<Channel>,
    movies: List<Movie>,
    series: List<SeriesSummary>,
    favorites: Set<String>,
): Int {
    val scope = scopeOf(kind) ?: return 0
    val groups = favorites.mapNotNull(GroupKey::parse).count { it.scope == scope }
    val items = when (kind) {
        FavoriteKind.CHANNEL -> channels.count { favorites.contains(FavoriteKind.CHANNEL.key(it.id)) }
        FavoriteKind.MOVIE -> movies.count { favorites.contains(FavoriteKind.MOVIE.key(it.id)) }
        FavoriteKind.SERIES -> series.count { favorites.contains(FavoriteKind.SERIES.key(it.id)) }
        FavoriteKind.GROUP -> 0
    }
    return items + groups
}
