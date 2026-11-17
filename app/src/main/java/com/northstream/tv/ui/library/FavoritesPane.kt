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

/**
 * One grid slot: a group shortcut (the whole category) or a single item from the catalogue.
 * Gruppkorten sorteras först i varje kategori, så hela kategorier nås utan att scrolla förbi
 * varje enskild kanal, film eller serie.
 */
private sealed interface FavoritesEntry {
    val key: String

    data class Group(
        val scope: GroupScope,
        val name: String,
        val itemCount: Int,
    ) : FavoritesEntry {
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
 * Channels, movies and series in one place, split into the three categories of the provider
 * instead of a single mixed list.
 *
 * Everything the catalogue returns is filed here automatically: there is no star to press and no
 * stored key that can go missing, so the counts are the catalogues' own totals. The list is built
 * from the data that is already in memory, so opening this view costs no network request.
 */
@Composable
fun FavoritesPane(
    source: PlaylistSource,
    live: Loadable<CatalogData<Channel>>,
    movies: Loadable<CatalogData<Movie>>,
    series: Loadable<CatalogData<SeriesSummary>>,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
    onOpenGroup: (GroupScope, String) -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    modifier: Modifier = Modifier,
) {
    var kind by remember(source.id) { mutableStateOf(FavoriteKind.CHANNEL) }
    val firstFocus = remember { FocusRequester() }
    var focusGranted by remember { mutableStateOf(false) }

    val channels = live.valueOrNull()?.items.orEmpty()
    val movieItems = movies.valueOrNull()?.items.orEmpty()
    val seriesItems = series.valueOrNull()?.items.orEmpty()

    val entries = remember(source.id, kind, channels, movieItems, seriesItems) {
        buildEntries(source, kind, channels, movieItems, seriesItems)
    }
    val total = channels.size + movieItems.size + seriesItems.size
    val loading = live is Loadable.Loading || movies is Loadable.Loading || series is Loadable.Loading

    // Switching category moves the focus onto the first card of the new list.
    LaunchedEffect(kind) { focusGranted = false }
    LaunchedEffect(kind, entries) {
        if (entries.isNotEmpty() && !focusGranted) {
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
                text = "$total objekt",
                style = TextStyle(fontSize = 12.sp, color = TextMuted),
            )
            Spacer(modifier = Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            categoryOrder.forEach { category ->
                val count = when (category) {
                    FavoriteKind.CHANNEL -> channels.size
                    FavoriteKind.MOVIE -> movieItems.size
                    else -> seriesItems.size
                }
                TvButton(
                    label = "${category.label} ($count)",
                    onClick = { kind = category },
                    selected = kind == category,
                    modifier = Modifier.testTag("favorites_filter_${category.prefix}"),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                entries.isNotEmpty() -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(entries, key = { _, entry -> entry.key }) { index, entry ->
                        val focusModifier =
                            if (index == 0) Modifier.focusRequester(firstFocus) else Modifier
                        when (entry) {
                            is FavoritesEntry.Group -> MediaCard(
                                title = entry.name,
                                subtitle = entry.subtitle,
                                imageUrl = null,
                                favorite = false,
                                poster = false,
                                badge = "GRUPP",
                                onClick = { onOpenGroup(entry.scope, entry.name) },
                                modifier = Modifier.width(220.dp).then(focusModifier),
                                testTag = "favorites_group_${entry.scope.id}_${entry.name}",
                            )

                            is FavoritesEntry.Item -> MediaCard(
                                title = entry.title,
                                subtitle = entry.subtitle,
                                imageUrl = entry.imageUrl,
                                favorite = false,
                                poster = entry.poster,
                                onClick = {
                                    entry.series?.let(onOpenSeries) ?: entry.request?.let(onPlay)
                                },
                                modifier = Modifier
                                    .width(if (entry.poster) 160.dp else 200.dp)
                                    .then(focusModifier),
                                testTag = "favorites_item_${entry.key.replace(':', '_')}",
                            )
                        }
                    }
                }

                loading -> LoadingPane(
                    message = "Hämtar katalogerna…",
                    modifier = Modifier.fillMaxSize(),
                )

                else -> EmptyPane(
                    message = "Inga ${kind.label.lowercase()} i panelen",
                    hint = "Favoriter visar allt panelen skickar. Kontrollera kontot eller ladda om.",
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

/** The chips, in the order a viewer thinks of the content. Groups live inside each of them. */
private val categoryOrder = listOf(FavoriteKind.CHANNEL, FavoriteKind.MOVIE, FavoriteKind.SERIES)

/** Groups first (one card per category that has items), then every item of that category. */
private fun buildEntries(
    source: PlaylistSource,
    kind: FavoriteKind,
    channels: List<Channel>,
    movies: List<Movie>,
    series: List<SeriesSummary>,
): List<FavoritesEntry> = when (kind) {
    FavoriteKind.CHANNEL -> groupEntries(GroupScope.LIVE, channels.map { it.groupTitle }) +
        channels.map { channel ->
            FavoritesEntry.Item(
                key = FavoriteKind.CHANNEL.key(channel.id),
                title = channel.name,
                subtitle = channel.groupTitle.takeIf { it.isNotBlank() },
                imageUrl = channel.logoUrl,
                poster = false,
                request = PlaybackRequests.live(source, channel),
            )
        }

    FavoriteKind.MOVIE -> groupEntries(GroupScope.MOVIES, movies.map { it.groupTitle }) +
        movies.map { movie ->
            FavoritesEntry.Item(
                key = FavoriteKind.MOVIE.key(movie.id),
                title = movie.name,
                subtitle = movie.rating?.takeIf { it.isNotBlank() }?.let { "★ $it" }
                    ?: movie.groupTitle.takeIf { it.isNotBlank() },
                imageUrl = movie.logoUrl,
                poster = true,
                request = PlaybackRequests.movie(movie),
            )
        }

    FavoriteKind.SERIES -> groupEntries(GroupScope.SERIES, series.map { it.groupTitle }) +
        series.map { summary ->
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

/** One card per group that actually has items, in the order the provider listed them. */
private fun groupEntries(scope: GroupScope, groupTitles: List<String>): List<FavoritesEntry.Group> {
    val counts = groupTitles.filter { it.isNotBlank() }.groupingBy { it }.eachCount()
    val ordered = linkedMapOf<String, Int>()
    groupTitles.filter { it.isNotBlank() }.forEach { ordered.putIfAbsent(it, counts.getValue(it)) }
    return ordered.map { (name, count) -> FavoritesEntry.Group(scope, name, count) }
}
