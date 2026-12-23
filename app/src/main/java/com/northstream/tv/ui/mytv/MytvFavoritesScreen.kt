package com.northstream.tv.ui.mytv

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.northstream.tv.R
import com.northstream.tv.data.local.FavoriteKind
import com.northstream.tv.data.local.GroupKey
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.valueOrNull

/**
 * "Favorit": tabs Live-TV / VOD / TV Serier, a search icon and a pencil (edit) icon.
 *
 * Favourited categories are shown first with a star in front of the title, exactly as saved by
 * [com.northstream.tv.data.local.FavoritesStore] (the same `group:<scope>|<name>` keys the rest
 * of the app uses), followed by the favourited channels, movies or series. The saved keys survive
 * a provider update: an item that disappears from the catalog is simply hidden until it is back.
 */
@Composable
fun MytvFavoritesScreen(
    kind: FavoriteKind,
    onKindChange: (FavoriteKind) -> Unit,
    live: Loadable<CatalogData<Channel>>,
    movies: Loadable<CatalogData<Movie>>,
    series: Loadable<CatalogData<SeriesSummary>>,
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
    onOpenGroup: (FavoriteKind, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf(false) }

    val channels = live.valueOrNull()?.items.orEmpty()
    val movieItems = movies.valueOrNull()?.items.orEmpty()
    val seriesItems = series.valueOrNull()?.items.orEmpty()

    val scope = when (kind) {
        FavoriteKind.MOVIE -> GroupScope.MOVIES
        FavoriteKind.SERIES -> GroupScope.SERIES
        else -> GroupScope.LIVE
    }
    val favoriteGroups = remember(favorites, scope) {
        favorites.mapNotNull(GroupKey::parse)
            .filter { it.scope == scope }
            .map { it.name }
            .sorted()
    }
    val favoriteChannels = remember(channels, favorites) {
        channels.filter { favorites.contains("live:${it.id}") }
    }
    val favoriteMovies = remember(movieItems, favorites) {
        movieItems.filter { favorites.contains("vod:${it.id}") }
    }
    val favoriteSeries = remember(seriesItems, favorites) {
        seriesItems.filter { favorites.contains("series:${it.id}") }
    }
    val loading = when (kind) {
        FavoriteKind.MOVIE -> movies is Loadable.Loading
        FavoriteKind.SERIES -> series is Loadable.Loading
        else -> live is Loadable.Loading
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_favorites"),
    ) {
        MytvTopBar(
            title = stringResource(R.string.mytv_favorites),
            actions = {
                MytvIconButton(
                    icon = MytvIcons.Search,
                    description = stringResource(R.string.search),
                    onClick = onOpenSearch,
                )
                MytvIconButton(
                    icon = MytvIcons.Pencil,
                    description = stringResource(
                        if (editing) R.string.mytv_edit_done else R.string.mytv_edit_favorites,
                    ),
                    onClick = { editing = !editing },
                    tint = if (editing) MytvColors.Accent else MytvColors.TextPrimary,
                    modifier = Modifier.testTag("mytv_favorites_edit"),
                )
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            favoriteTab(stringResource(R.string.mytv_favorites_live), FavoriteKind.CHANNEL, kind, onKindChange)
            favoriteTab(stringResource(R.string.mytv_favorites_vod), FavoriteKind.MOVIE, kind, onKindChange)
            favoriteTab(stringResource(R.string.mytv_favorites_series), FavoriteKind.SERIES, kind, onKindChange)
        }
        MytvHairline()

        val isEmpty = favoriteGroups.isEmpty() && when (kind) {
            FavoriteKind.MOVIE -> favoriteMovies.isEmpty()
            FavoriteKind.SERIES -> favoriteSeries.isEmpty()
            else -> favoriteChannels.isEmpty()
        }

        when {
            loading && isEmpty -> MytvLoading(
                message = stringResource(R.string.favorites_loading),
                modifier = Modifier.weight(1f),
            )

            isEmpty -> Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        when (kind) {
                            FavoriteKind.MOVIE -> R.string.mytv_no_movie
                            FavoriteKind.SERIES -> R.string.mytv_no_series
                            else -> R.string.mytv_no_channel
                        },
                    ),
                    style = MytvType.body.copy(color = MytvColors.TextSecondary, fontSize = 15.sp),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("mytv_favorites_empty"),
                )
            }

            kind == FavoriteKind.CHANNEL -> LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            ) {
                items(favoriteGroups, key = { "group_$it" }) { name ->
                    MytvCategoryRow(
                        title = name,
                        favorite = true,
                        onClick = { onOpenGroup(kind, name) },
                        onToggleFavorite = {
                            GroupKey.of(scope, name)?.let { onToggleFavorite(it.key) }
                        },
                        trailingChevron = true,
                        testTag = "mytv_fav_group_$name",
                    )
                }
                items(favoriteChannels, key = { "ch_${it.id}" }) { channel ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .mytvFocus(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                if (editing) {
                                    onToggleFavorite("live:${channel.id}")
                                } else {
                                    onPlayChannel(channel)
                                }
                            }
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = channel.name.uppercase(),
                            style = MytvType.category.copy(
                                fontWeight = FontWeight.Normal,
                                letterSpacing = 0.7.sp,
                                color = MytvColors.TextSecondary,
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        MytvIconButton(
                            icon = if (editing) MytvIcons.Close else MytvIcons.StarFilled,
                            description = stringResource(R.string.favorite_remove_channel),
                            onClick = { onToggleFavorite("live:${channel.id}") },
                            tint = if (editing) MytvColors.Red else MytvColors.Accent,
                            iconSize = 18.dp,
                        )
                    }
                }
            }

            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(favoriteGroups.size, key = { "group_$it" }, span = { GridItemSpan(maxLineSpan) }) { index ->
                    val name = favoriteGroups[index]
                    MytvCategoryRow(
                        title = name,
                        favorite = true,
                        onClick = { onOpenGroup(kind, name) },
                        onToggleFavorite = {
                            GroupKey.of(scope, name)?.let { onToggleFavorite(it.key) }
                        },
                        trailingChevron = true,
                        testTag = "mytv_fav_group_$name",
                    )
                }
                if (kind == FavoriteKind.MOVIE) {
                    gridItems(favoriteMovies, key = { "mv_${it.id}" }) { movie ->
                        FavoritePoster(
                            title = movie.name,
                            imageUrl = movie.logoUrl,
                            editing = editing,
                            onRemove = { onToggleFavorite("vod:${movie.id}") },
                            onClick = { onOpenMovie(movie) },
                        )
                    }
                } else {
                    gridItems(favoriteSeries, key = { "sr_${it.id}" }) { item ->
                        FavoritePoster(
                            title = item.name,
                            imageUrl = item.coverUrl,
                            editing = editing,
                            onRemove = { onToggleFavorite("series:${item.id}") },
                            onClick = { onOpenSeries(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun favoriteTab(
    label: String,
    tabKind: FavoriteKind,
    selectedKind: FavoriteKind,
    onKindChange: (FavoriteKind) -> Unit,
) {
    MytvTextTab(
        label = label,
        selected = selectedKind == tabKind,
        onClick = { onKindChange(tabKind) },
        modifier = Modifier.testTag("mytv_fav_tab_${tabKind.prefix}"),
    )
}

@Composable
private fun FavoritePoster(
    title: String,
    imageUrl: String?,
    editing: Boolean,
    onRemove: () -> Unit,
    onClick: () -> Unit,
) {
    Box {
        MytvPosterCard(
            title = title,
            imageUrl = imageUrl,
            onClick = { if (editing) onRemove() else onClick() },
            modifier = Modifier.fillMaxWidth(),
        )
        if (editing) {
            val removeDescription = stringResource(R.string.favorite_remove)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .mytvFocus(CircleShape)
                    .clickable(role = Role.Button, onClick = onRemove)
                    .semantics { contentDescription = removeDescription }
                    .testTag("mytv_fav_remove_$title"),
                contentAlignment = Alignment.TopEnd,
            ) {
                Box(
                    modifier = Modifier
                        .padding(4.dp)
                        .size(28.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MytvColors.Red),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MytvIcons.Close,
                        contentDescription = null,
                        tint = MytvColors.TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/** One resolved entry of "Fortsätt titta", in the MYTVOnline+ list style. */
@Composable
fun MytvContinueScreen(
    resumes: List<MytvResume>,
    onPlayChannel: (Channel) -> Unit,
    onPlayMovie: (Movie) -> Unit,
    onOpenSeries: (SeriesSummary, String?) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_continue"),
    ) {
        MytvTopBar(
            title = stringResource(R.string.home_row_continue),
            actions = {
                MytvIconButton(
                    icon = MytvIcons.Search,
                    description = stringResource(R.string.search),
                    onClick = onOpenSearch,
                )
            },
        )
        if (resumes.isEmpty()) {
            MytvEmpty(
                message = stringResource(R.string.mytv_continue_empty),
                hint = stringResource(R.string.mytv_continue_empty_hint),
                modifier = Modifier.weight(1f),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(resumes, key = { it.key }) { resume ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .mytvFocus(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                when {
                                    resume.channel != null -> onPlayChannel(resume.channel)
                                    resume.movie != null -> onPlayMovie(resume.movie)
                                    resume.series != null ->
                                        onOpenSeries(resume.series, resume.episodeId)
                                }
                            }
                            .testTag("mytv_resume_${resume.key}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The whole row is the one click target; the cover itself is not focusable.
                        MytvLandscapeCard(
                            title = resume.title,
                            subtitle = resume.subtitle.takeIf { it.isNotBlank() },
                            imageUrl = resume.imageUrl,
                            progress = resume.progress,
                            onClick = null,
                            // The cover repeats the title next to it; read the row once.
                            modifier = Modifier.width(160.dp).clearAndSetSemantics {},
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = resume.title,
                                style = MytvType.cardTitle.copy(fontSize = 14.sp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (resume.subtitle.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = resume.subtitle,
                                    style = MytvType.caption,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(MytvColors.CardRaised),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(resume.progress.coerceIn(0f, 1f))
                                        .height(3.dp)
                                        .background(MytvColors.Red),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
