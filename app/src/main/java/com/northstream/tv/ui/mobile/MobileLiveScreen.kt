package com.northstream.tv.ui.mobile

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.epg.MiniEpg
import com.northstream.tv.data.epg.miniEpgByChannel
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.CatalogRefresh
import com.northstream.tv.ui.library.CatalogUiState
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.groupFavoriteKey
import com.northstream.tv.ui.library.orderGroups
import com.northstream.tv.ui.library.valueOrNull
import com.northstream.tv.ui.theme.Divider
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.Type
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Phone Live TV: a vertically scrolling channel list instead of the TV's EPG grid.
 *
 * Each row carries the logo, channel number and name, the programme that is on now with its
 * progress, and the favourite star; tapping the row zaps straight into the player. Rows are 72 dp
 * and separated by a hairline, so a long channel list stays scannable with a thumb.
 */
@Composable
fun MobileLiveScreen(
    state: Loadable<CatalogData<Channel>>,
    guide: Loadable<GuideResult>?,
    favorites: Set<String>,
    uiState: CatalogUiState,
    onUiStateChange: (CatalogUiState) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPlay: (Channel) -> Unit,
    onRetry: () -> Unit,
    refresh: CatalogRefresh = CatalogRefresh(),
    /** Low windows put the search field beside the title; see [mobileLayoutFor]. */
    compactHeader: Boolean = false,
) {
    val channels = state.valueOrNull()?.items.orEmpty()
    val categories = remember(state) {
        state.valueOrNull()?.categories?.map { it.name }?.distinct().orEmpty()
    }
    // Saved groups first, with the provider's own order kept inside both halves.
    val orderedCategories = remember(categories, favorites) {
        orderGroups(categories, GroupScope.LIVE, favorites)
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }

    val miniEpg = remember(guide, now) {
        val ready = (guide as? Loadable.Ready)?.value as? GuideResult.Ready
        ready?.miniEpgByChannel(now).orEmpty()
    }

    val query = uiState.query
    val selectedCategory = uiState.category
    val onlyFavorites = uiState.onlyFavorites
    val visible = remember(channels, query, selectedCategory, onlyFavorites, favorites) {
        channels.filter { channel ->
            val matchesCategory = selectedCategory == null || channel.groupTitle == selectedCategory
            val matchesQuery = query.isBlank() ||
                channel.name.contains(query.trim(), ignoreCase = true)
            val matchesFavourite = !onlyFavorites || favorites.contains("live:${channel.id}")
            matchesCategory && matchesQuery && matchesFavourite
        }
    }

    Column(modifier = Modifier.fillMaxSize().testTag("mobile_live")) {
        Column(modifier = Modifier.padding(horizontal = Space.lg)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.md),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    // One line each with an ellipsis: a window only a few characters wide must
                    // not turn the heading into a column of single words.
                    Text(
                        text = stringResource(R.string.nav_live).uppercase(),
                        style = Type.eyebrow,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.live_count, visible.size, channels.size),
                        style = Type.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (compactHeader) {
                    // The field shares the row with the title instead of claiming a fixed 280 dp:
                    // in a very narrow window both shrink, where the fixed width used to take the
                    // whole row and leave the title zero wide (M-07). Right aligned, so a wide
                    // landscape phone puts the field exactly where it has always been.
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        MobileSearchField(
                            value = query,
                            onValueChange = { onUiStateChange(uiState.copy(query = it)) },
                            placeholder = stringResource(R.string.live_search_hint),
                            modifier = Modifier
                                .widthIn(max = 280.dp)
                                .testTag("mobile_live_search"),
                        )
                    }
                }
                if (refresh.available) {
                    MobileTextAction(
                        label = stringResource(
                            if (refresh.busy) R.string.updating else R.string.update_now,
                        ),
                        onClick = refresh.onRefresh,
                        enabled = !refresh.busy,
                    )
                }
            }

            if (!compactHeader) {
                Spacer(modifier = Modifier.height(Space.md))

                MobileSearchField(
                    value = query,
                    onValueChange = { onUiStateChange(uiState.copy(query = it)) },
                    placeholder = stringResource(R.string.live_search_hint),
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .testTag("mobile_live_search"),
                )

                Spacer(modifier = Modifier.height(Space.md))
            } else {
                Spacer(modifier = Modifier.height(Space.sm))
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                item(key = "all") {
                    MobileFilterChip(
                        selected = selectedCategory == null,
                        label = stringResource(R.string.catalog_all_groups),
                        onClick = { onUiStateChange(uiState.copy(category = null)) },
                    )
                }
                item(key = "favourites") {
                    MobileFilterChip(
                        selected = onlyFavorites,
                        label = stringResource(
                            if (onlyFavorites) {
                                R.string.catalog_favorites_on
                            } else {
                                R.string.catalog_favorites_off
                            },
                        ),
                        onClick = {
                            onUiStateChange(uiState.copy(onlyFavorites = !onlyFavorites))
                        },
                    )
                }
                items(orderedCategories, key = { it }) { category ->
                    val groupKey = groupFavoriteKey(GroupScope.LIVE, category)
                    MobileFilterChip(
                        selected = selectedCategory == category,
                        label = category,
                        onClick = {
                            onUiStateChange(
                                uiState.copy(
                                    category = if (selectedCategory == category) null else category,
                                ),
                            )
                        },
                        starred = groupKey != null && favorites.contains(groupKey),
                        onToggleStar = if (groupKey != null) {
                            { onToggleFavorite(groupKey) }
                        } else {
                            null
                        },
                        starTestTag = "mobile_live_group_star_$category",
                        labelTestTag = "mobile_live_group_$category",
                    )
                }
            }

            Spacer(modifier = Modifier.height(Space.md))
        }

        when (state) {
            Loadable.Loading -> LoadingPane(
                message = stringResource(R.string.live_loading),
                modifier = Modifier.weight(1f),
            )

            is Loadable.Failed -> ErrorPane(
                title = stringResource(R.string.live_error),
                message = state.message.text(),
                hint = stringResource(R.string.catalog_error_hint),
                onRetry = onRetry,
                modifier = Modifier.weight(1f),
            )

            is Loadable.Ready -> {
                if (channels.isEmpty()) {
                    EmptyPane(
                        message = stringResource(R.string.live_empty),
                        hint = stringResource(R.string.live_empty_hint),
                        modifier = Modifier.weight(1f),
                    )
                } else if (visible.isEmpty()) {
                    EmptyPane(
                        message = stringResource(R.string.live_no_channels),
                        hint = stringResource(R.string.live_no_channels_hint),
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = Space.xl),
                    ) {
                        items(visible, key = { it.id }) { channel ->
                            val current = miniEpg[channel.id]
                            MobileChannelRow(
                                channel = channel,
                                favourite = favorites.contains("live:${channel.id}"),
                                currentProgrammeTitle = current?.current?.title,
                                currentProgrammeTime = current.timeLabel(),
                                progress = current.progressAt(now),
                                onClick = { onPlay(channel) },
                                onToggleFavorite = { onToggleFavorite("live:${channel.id}") },
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 86.dp, end = Space.lg)
                                    .height(1.dp)
                                    .background(Divider),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun MiniEpg?.timeLabel(): String? {
    val programme = this?.current ?: return null
    return "${formatTime(programme.startMillis)} – ${formatTime(programme.endMillis)}"
}

private fun MiniEpg?.progressAt(now: Long): Float? {
    val programme = this?.current ?: return null
    val duration = programme.endMillis - programme.startMillis
    if (duration <= 0) return null
    return ((now - programme.startMillis).toFloat() / duration).coerceIn(0f, 1f)
}

private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

private fun formatTime(millis: Long): String = timeFormat.format(Date(millis))
