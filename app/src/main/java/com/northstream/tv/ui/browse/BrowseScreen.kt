package com.northstream.tv.ui.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.PlaylistRepository
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.ui.components.ChannelLogo
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

@Composable
fun BrowseScreen(
    source: PlaylistSource,
    repository: PlaylistRepository,
    onBack: () -> Unit,
    onChannelClick: (Channel) -> Unit,
    /** Optional: starts playback with the channel list so the player can zap like Live-TV. */
    onChannelPlay: ((Channel, List<Channel>) -> Unit)? = null,
    favoritesStore: FavoritesStore? = null,
) {
    val viewModel: BrowseViewModel = viewModel(
        key = "browse_${source.id}",
        factory = remember(repository) { BrowseViewModelFactory(repository) },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val categoryFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    var focusGranted by remember(source.id) { mutableStateOf(false) }
    // M3U channels use their own ids, so the same key format as Xtream keeps them isolated.
    var favorites by remember(source.id) {
        mutableStateOf(favoritesStore?.load(source.id).orEmpty())
    }
    var onlyFavorites by remember(source.id) { mutableStateOf(false) }

    LaunchedEffect(source.id) {
        viewModel.load(source)
    }

    // The category tile only exists in the Ready state, so focus is requested once it appears.
    // Retrying replaces the old swallowed `runCatching { requestFocus() }` in LaunchedEffect(Unit).
    LaunchedEffect(state) {
        when (state) {
            is BrowseUiState.Ready -> {
                if (!focusGranted) focusGranted = categoryFocus.requestFocusWhenReady()
            }
            is BrowseUiState.Error -> retryFocus.requestFocusWhenReady()
            BrowseUiState.Loading -> Unit
        }
    }

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp, vertical = 28.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            TvButton(
                label = stringResource(R.string.action_back),
                onClick = onBack,
                modifier = Modifier.testTag("btn_back"),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when (val current = state) {
                        is BrowseUiState.Ready -> pluralStringResource(
                            R.plurals.browse_channel_count,
                            current.totalChannels,
                            current.totalChannels,
                        )
                        is BrowseUiState.Error -> stringResource(R.string.browse_error_short)
                        BrowseUiState.Loading -> stringResource(R.string.loading)
                    },
                    style = TextStyle(fontSize = 13.sp, color = TextMuted),
                )
            }
            TvTextField(
                value = (state as? BrowseUiState.Ready)?.query.orEmpty(),
                onValueChange = viewModel::search,
                label = stringResource(R.string.live_search_hint),
                modifier = Modifier
                    .width(320.dp)
                    .testTag("field_search"),
            )
            if (favoritesStore != null) {
                TvButton(
                    label = stringResource(
                        if (onlyFavorites) R.string.catalog_favorites_on else R.string.catalog_favorites_off,
                    ),
                    onClick = { onlyFavorites = !onlyFavorites },
                    modifier = Modifier.testTag("btn_browse_favorites"),
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        when (val current = state) {
            BrowseUiState.Loading -> CenteredMessage(
                stringResource(R.string.browse_loading),
                Modifier.weight(1f),
            )
            is BrowseUiState.Error -> ErrorMessage(
                message = current.message.text(),
                onRetry = viewModel::retry,
                onBack = onBack,
                retryFocus = retryFocus,
                modifier = Modifier.weight(1f),
            )
            is BrowseUiState.Ready -> Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                CategoryColumn(
                    state = current,
                    onSelect = viewModel::selectCategory,
                    firstFocusRequester = categoryFocus,
                )
                Spacer(modifier = Modifier.width(24.dp))
                val visible = if (onlyFavorites) {
                    current.channels.filter { favorites.contains("live:${it.id}") }
                } else {
                    current.channels
                }
                if (visible.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.browse_no_favorites),
                            style = TextStyle(fontSize = 16.sp, color = TextMuted),
                        )
                    }
                } else {
                    ChannelGrid(
                        channels = visible,
                        favorites = favorites,
                        onChannelClick = { channel ->
                            onChannelPlay?.invoke(channel, visible) ?: onChannelClick(channel)
                        },
                        onToggleFavorite = { channel ->
                            val key = "live:${channel.id}"
                            favorites = favoritesStore?.toggle(source.id, key) ?: favorites
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryColumn(
    state: BrowseUiState.Ready,
    onSelect: (String?) -> Unit,
    firstFocusRequester: FocusRequester,
) {
    LazyColumn(
        modifier = Modifier
            .width(230.dp)
            .fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 8.dp),
    ) {
        item {
            FocusableTile(
                onClick = { onSelect(null) },
                selected = state.selectedCategory == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(firstFocusRequester)
                    .testTag("category_all"),
            ) {
                Text(
                    text = stringResource(R.string.browse_all_channels),
                    style = TextStyle(fontSize = 15.sp, color = TextPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        items(state.categories, key = { it.id }) { category ->
            FocusableTile(
                onClick = { onSelect(category.name) },
                selected = state.selectedCategory == category.name,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = category.name,
                    style = TextStyle(fontSize = 15.sp, color = TextPrimary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ChannelGrid(
    channels: List<Channel>,
    favorites: Set<String>,
    onChannelClick: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (channels.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.browse_no_channels),
                style = TextStyle(fontSize = 16.sp, color = TextMuted),
            )
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 190.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(channels, key = { it.id }) { channel ->
            ChannelCard(
                channel = channel,
                favorite = favorites.contains("live:${channel.id}"),
                onClick = { onChannelClick(channel) },
                onToggleFavorite = { onToggleFavorite(channel) },
            )
        }
    }
}

@Composable
private fun ChannelCard(
    channel: Channel,
    favorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val favoriteDescription = stringResource(
        if (favorite) R.string.favorite_remove_channel else R.string.favorite_add_channel,
    )
    FocusableTile(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .testTag("channel_${channel.id}"),
        contentPadding = 10,
    ) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            ChannelLogo(
                logoUrl = channel.logoUrl,
                name = channel.name,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .testTag("channel_fav_${channel.id}")
                    .clickable(onClick = onToggleFavorite)
                    .semantics {
                        contentDescription = favoriteDescription
                    }
                    .padding(4.dp),
            ) {
                Text(
                    text = if (favorite) "★" else "☆",
                    style = TextStyle(
                        fontSize = 16.sp,
                        color = if (favorite) Accent else TextMuted,
                    ),
                )
            }
        }
        Text(
            text = channel.name,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextPrimary),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CenteredMessage(message: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = message,
            style = TextStyle(fontSize = 17.sp, color = TextMuted),
        )
    }
}

/** Clear failure state: what failed, why, and two ways out (retry / back to sources). */
@Composable
private fun ErrorMessage(
    message: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    retryFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.browse_error),
                style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
            )
            Text(
                text = message,
                style = TextStyle(fontSize = 16.sp, color = Accent),
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.browse_error_hint),
                style = TextStyle(fontSize = 13.sp, color = TextMuted),
                textAlign = TextAlign.Center,
            )
            TvButton(
                label = stringResource(R.string.retry),
                onClick = onRetry,
                modifier = Modifier
                    .focusRequester(retryFocus)
                    .testTag("btn_retry"),
            )
            TvButton(
                label = stringResource(R.string.browse_back_to_sources),
                onClick = onBack,
                modifier = Modifier.testTag("btn_error_back"),
            )
        }
    }
}
