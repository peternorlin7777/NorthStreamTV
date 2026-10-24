package com.northstream.tv.ui.library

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.data.local.FavoriteKind
import com.northstream.tv.data.local.GroupKey
import com.northstream.tv.data.local.GroupScope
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
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

/** One favourite resolved against the loaded catalogs. */
private data class FavoriteCard(
    val key: String,
    val kind: FavoriteKind,
    val title: String,
    val subtitle: String?,
    val imageUrl: String?,
    val request: PlaybackRequest? = null,
    val series: SeriesSummary? = null,
)

/**
 * One grid slot: a saved group (a shortcut to that category) or a saved item. Groups come first
 * so a viewer who saves whole categories reaches them without scrolling past every single item.
 */
private sealed interface FavoriteEntry {
    val key: String

    data class Item(val card: FavoriteCard) : FavoriteEntry {
        override val key: String get() = card.key
    }

    data class Group(
        val scope: GroupScope,
        val name: String,
        val itemCount: Int,
    ) : FavoriteEntry {
        override val key: String get() = GroupKey(scope, name).key

        val subtitle: String
            get() = when (scope) {
                GroupScope.LIVE -> "${scope.label} · " + countLabel(itemCount, "kanal", "kanaler")
                GroupScope.MOVIES -> "${scope.label} · " + countLabel(itemCount, "film", "filmer")
                GroupScope.SERIES -> "${scope.label} · " + countLabel(itemCount, "serie", "serier")
            }

        private fun countLabel(count: Int, singular: String, plural: String): String =
            "$count ${if (count == 1) singular else plural}"
    }
}

/**
 * All favourites in one place, split into saved groups, channels, movies and series.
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
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
    onOpenGroup: (GroupScope, String) -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    modifier: Modifier = Modifier,
) {
    var filter by remember(source.id) { mutableStateOf<FavoriteKind?>(null) }
    val firstFocus = remember { FocusRequester() }
    var focusGranted by remember { mutableStateOf(false) }

    val channels = live.valueOrNull()?.items.orEmpty()
    val movieItems = movies.valueOrNull()?.items.orEmpty()
    val seriesItems = series.valueOrNull()?.items.orEmpty()

    val cards = remember(source.id, channels, movieItems, seriesItems, favorites) {
        buildFavoriteCards(
            source = source,
            channels = channels,
            movies = movieItems,
            series = seriesItems,
            favorites = favorites,
        )
    }
    // Saved groups are resolved by name against the catalogs that are already in memory, so the
    // shortcut can show how much is behind it without a request of its own.
    // Count each catalog in one pass rather than scanning a large catalogue once per saved group.
    val groupItemCounts = remember(channels, movieItems, seriesItems) {
        mapOf(
            GroupScope.LIVE to channels.groupingBy { it.groupTitle }.eachCount(),
            GroupScope.MOVIES to movieItems.groupingBy { it.groupTitle }.eachCount(),
            GroupScope.SERIES to seriesItems.groupingBy { it.groupTitle }.eachCount(),
        )
    }
    val groups = remember(favorites, groupItemCounts) {
        favorites.mapNotNull(GroupKey::parse).map { group ->
            FavoriteEntry.Group(
                scope = group.scope,
                name = group.name,
                itemCount = groupItemCounts[group.scope]?.get(group.name) ?: 0,
            )
        }
    }
    val entries = remember(groups, cards) {
        buildList {
            addAll(groups)
            addAll(cards.map(FavoriteEntry::Item))
        }
    }
    val visible = remember(entries, cards, groups, filter) {
        when (filter) {
            null -> entries
            FavoriteKind.GROUP -> groups
            else -> cards.filter { it.kind == filter }.map(FavoriteEntry::Item)
        }
    }
    val savedItems = remember(favorites) {
        favorites.count { FavoriteKind.fromKey(it) != FavoriteKind.GROUP }
    }
    val missing = savedItems - cards.size
    val loading = live is Loadable.Loading || movies is Loadable.Loading || series is Loadable.Loading

    fun countOf(kind: FavoriteKind): Int =
        if (kind == FavoriteKind.GROUP) groups.size else cards.count { it.kind == kind }

    LaunchedEffect(visible, filter) {
        if (visible.isNotEmpty() && !focusGranted) {
            focusGranted = firstFocus.requestFocusWhenReady()
        }
    }

    Column(modifier = modifier.fillMaxSize().testTag("favorites_pane")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Favoriter",
                style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
            )
            Text(
                text = "${entries.size} sparade",
                style = TextStyle(fontSize = 12.sp, color = TextMuted),
            )
            Spacer(modifier = Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton(
                label = "Alla",
                onClick = { filter = null },
                modifier = Modifier.testTag("favorites_filter_all"),
            )
            FavoriteKind.entries.forEach { kind ->
                val count = countOf(kind)
                TvButton(
                    label = "${kind.label} ($count)",
                    onClick = { filter = kind },
                    modifier = Modifier.testTag("favorites_filter_${kind.prefix}"),
                )
            }
        }

        if (missing > 0) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "$missing favorit(er) finns inte i den inlästa katalogen just nu och visas därför inte.",
                style = TextStyle(fontSize = 11.sp, color = TextMuted),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                visible.isNotEmpty() -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(visible, key = { _, entry -> entry.key }) { index, entry ->
                        when (entry) {
                            is FavoriteEntry.Group -> MediaCard(
                                title = entry.name,
                                subtitle = entry.subtitle,
                                imageUrl = null,
                                favorite = true,
                                poster = false,
                                badge = "GRUPP",
                                onClick = { onOpenGroup(entry.scope, entry.name) },
                                onToggleFavorite = { onToggleFavorite(entry.key) },
                                modifier = Modifier
                                    .width(220.dp)
                                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                                testTag = "favorites_group_${entry.scope.id}_${entry.name}",
                                favoriteTestTag = "favorites_group_toggle_${entry.scope.id}_${entry.name}",
                            )

                            is FavoriteEntry.Item -> {
                                val card = entry.card
                                MediaCard(
                                    title = card.title,
                                    subtitle = card.subtitle,
                                    imageUrl = card.imageUrl,
                                    favorite = true,
                                    poster = card.kind != FavoriteKind.CHANNEL,
                                    onClick = {
                                        card.series?.let(onOpenSeries) ?: card.request?.let(onPlay)
                                    },
                                    onToggleFavorite = { onToggleFavorite(card.key) },
                                    modifier = Modifier
                                        .width(if (card.kind == FavoriteKind.CHANNEL) 200.dp else 160.dp)
                                        .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                                    testTag = "favorites_item_${card.key.replace(':', '_')}",
                                    favoriteTestTag = "favorites_toggle_${card.key.replace(':', '_')}",
                                )
                            }
                        }
                    }
                }

                loading -> LoadingPane(
                    message = "Hämtar katalogerna…",
                    modifier = Modifier.fillMaxSize(),
                )

                favorites.isEmpty() -> EmptyPane(
                    message = "Inga favoriter ännu",
                    hint = "Markera stjärnan på en kanal, film eller serie så samlas den här, " +
                        "eller välj en grupp i listan och spara hela kategorin. " +
                        "Favoriterna sparas per profil och finns kvar efter omstart.",
                    modifier = Modifier.fillMaxSize(),
                )

                else -> EmptyPane(
                    message = if (filter == null) "Favoriterna kunde inte matchas" else "Inga favoriter i den här kategorin",
                    hint = "Öppna Live-TV, Filmer eller Serier och markera en stjärna eller en grupp.",
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton(
                label = "Till Live-TV",
                onClick = { onOpenSection(LibrarySection.LIVE) },
                modifier = Modifier.testTag("favorites_open_live"),
            )
            TvButton(
                label = "Till filmer",
                onClick = { onOpenSection(LibrarySection.MOVIES) },
                modifier = Modifier.testTag("favorites_open_movies"),
            )
            TvButton(
                label = "Till serier",
                onClick = { onOpenSection(LibrarySection.SERIES) },
                modifier = Modifier.testTag("favorites_open_series"),
            )
        }
    }
}

private fun buildFavoriteCards(
    source: PlaylistSource,
    channels: List<Channel>,
    movies: List<Movie>,
    series: List<SeriesSummary>,
    favorites: Set<String>,
): List<FavoriteCard> {
    val cards = mutableListOf<FavoriteCard>()

    channels.forEach { channel ->
        val key = FavoriteKind.CHANNEL.key(channel.id)
        if (favorites.contains(key)) {
            cards += FavoriteCard(
                key = key,
                kind = FavoriteKind.CHANNEL,
                title = channel.name,
                subtitle = channel.groupTitle,
                imageUrl = channel.logoUrl,
                request = PlaybackRequests.live(source, channel),
            )
        }
    }
    movies.forEach { movie ->
        val key = FavoriteKind.MOVIE.key(movie.id)
        if (favorites.contains(key)) {
            cards += FavoriteCard(
                key = key,
                kind = FavoriteKind.MOVIE,
                title = movie.name,
                subtitle = movie.rating?.takeIf { it.isNotBlank() }?.let { "★ $it" },
                imageUrl = movie.logoUrl,
                request = PlaybackRequests.movie(movie),
            )
        }
    }
    series.forEach { summary ->
        val key = FavoriteKind.SERIES.key(summary.id)
        if (favorites.contains(key)) {
            cards += FavoriteCard(
                key = key,
                kind = FavoriteKind.SERIES,
                title = summary.name,
                subtitle = summary.year ?: summary.groupTitle,
                imageUrl = summary.coverUrl,
                series = summary,
            )
        }
    }
    return cards
}
