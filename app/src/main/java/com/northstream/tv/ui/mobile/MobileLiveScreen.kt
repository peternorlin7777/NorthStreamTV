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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.epg.MiniEpg
import com.northstream.tv.data.epg.miniEpgByChannel
import com.northstream.tv.data.model.Channel
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.CatalogRefresh
import com.northstream.tv.ui.library.CatalogUiState
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.valueOrNull
import com.northstream.tv.ui.theme.TextMuted
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Phone Live TV: a vertically scrolling channel list instead of the TV's EPG grid. Each row
 * carries the logo, channel number and name, the programme that is on now with its progress, and
 * the favourite star; tapping the row zaps straight into the player.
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
) {
    val channels = state.valueOrNull()?.items.orEmpty()
    val categories = remember(state) {
        state.valueOrNull()?.categories?.map { it.name }?.distinct().orEmpty()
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
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.live_count, visible.size, channels.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.weight(1f),
                )
                if (refresh.available) {
                    TextButton(
                        onClick = refresh.onRefresh,
                        enabled = !refresh.busy,
                    ) {
                        Text(
                            stringResource(
                                if (refresh.busy) R.string.updating else R.string.update_now,
                            ),
                        )
                    }
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { onUiStateChange(uiState.copy(query = it)) },
                placeholder = { Text(stringResource(R.string.live_search_hint)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mobile_live_search"),
            )

            Spacer(modifier = Modifier.height(8.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "all") {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { onUiStateChange(uiState.copy(category = null)) },
                        label = { Text(stringResource(R.string.catalog_all_groups)) },
                    )
                }
                item(key = "favourites") {
                    FilterChip(
                        selected = onlyFavorites,
                        onClick = {
                            onUiStateChange(uiState.copy(onlyFavorites = !onlyFavorites))
                        },
                        label = {
                            Text(
                                stringResource(
                                    if (onlyFavorites) {
                                        R.string.catalog_favorites_on
                                    } else {
                                        R.string.catalog_favorites_off
                                    },
                                ),
                            )
                        },
                    )
                }
                items(categories, key = { it }) { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = {
                            onUiStateChange(
                                uiState.copy(
                                    category = if (selectedCategory == category) null else category,
                                ),
                            )
                        },
                        label = { Text(category) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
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
                        contentPadding = PaddingValues(bottom = 16.dp),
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
