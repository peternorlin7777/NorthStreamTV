package com.northstream.tv.ui.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.northstream.tv.ui.components.AppBackdrop
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.ChannelLogo
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.NavPill
import com.northstream.tv.ui.components.PageHeader
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Danger
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.PanelEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.Type

/**
 * Playlist browser for M3U sources and the bundled demo list.
 *
 * It shares the library's language on purpose: the same header shape, the same category pills and
 * the same rounded channel tiles, so opening a demo list feels like part of the product and not like
 * a separate fallback screen.
 */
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

    Box(modifier = Modifier.fillMaxSize()) {
        AppBackdrop()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Space.xxl, vertical = Space.xl),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.md),
            ) {
                TvButton(
                    label = stringResource(R.string.action_back),
                    onClick = onBack,
                    variant = ButtonVariant.GHOST,
                    modifier = Modifier.testTag("btn_back"),
                )
                PageHeader(
                    title = source.name,
                    subtitle = when (val current = state) {
                        is BrowseUiState.Ready -> pluralStringResource(
                            R.plurals.browse_channel_count,
                            current.totalChannels,
                            current.totalChannels,
                        )
                        is BrowseUiState.Error -> stringResource(R.string.browse_error_short)
                        BrowseUiState.Loading -> stringResource(R.string.loading)
                    },
                    modifier = Modifier.weight(1f),
                )
                TvTextField(
                    value = (state as? BrowseUiState.Ready)?.query.orEmpty(),
                    onValueChange = viewModel::search,
                    label = stringResource(R.string.live_search_hint),
                    showLabel = false,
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
                        variant = ButtonVariant.GHOST,
                        modifier = Modifier.testTag("btn_browse_favorites"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(Space.lg))

            when (val current = state) {
                BrowseUiState.Loading -> LoadingPane(
                    message = stringResource(R.string.browse_loading),
                    modifier = Modifier.weight(1f),
                )
                is BrowseUiState.Error -> BrowseError(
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
                    Spacer(modifier = Modifier.width(Space.xl))
                    val visible = if (onlyFavorites) {
                        current.channels.filter { favorites.contains("live:${it.id}") }
                    } else {
                        current.channels
                    }
                    if (visible.isEmpty()) {
                        EmptyPane(
                            message = stringResource(R.string.browse_no_favorites),
                            hint = stringResource(R.string.favorites_empty_hint),
                            modifier = Modifier.weight(1f),
                        )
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
}

@Composable
private fun CategoryColumn(
    state: BrowseUiState.Ready,
    onSelect: (String?) -> Unit,
    firstFocusRequester: FocusRequester,
) {
    Column(
        modifier = Modifier
            .width(236.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(Radius.md))
            .background(SurfaceDark.copy(alpha = 0.55f))
            .border(1.dp, PanelEdge, RoundedCornerShape(Radius.md))
            .padding(Space.sm),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(Space.xxs),
            contentPadding = PaddingValues(bottom = Space.sm),
        ) {
            item {
                NavPill(
                    label = stringResource(R.string.browse_all_channels),
                    selected = state.selectedCategory == null,
                    onClick = { onSelect(null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(firstFocusRequester)
                        .testTag("category_all"),
                )
            }
            items(state.categories, key = { it.id }) { category ->
                NavPill(
                    label = category.name,
                    selected = state.selectedCategory == category.name,
                    onClick = { onSelect(category.name) },
                    modifier = Modifier.fillMaxWidth(),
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
        EmptyPane(
            message = stringResource(R.string.browse_no_channels),
            modifier = modifier,
        )
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 190.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(Space.xs),
        horizontalArrangement = Arrangement.spacedBy(Space.md),
        verticalArrangement = Arrangement.spacedBy(Space.md),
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
            .height(156.dp)
            .testTag("channel_${channel.id}"),
        contentPadding = 8,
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
                    .clip(CircleShape)
                    .background(Glass)
                    .border(1.dp, GlassEdge, CircleShape)
                    .clickable(onClick = onToggleFavorite)
                    .semantics { contentDescription = favoriteDescription }
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            ) {
                Text(
                    text = if (favorite) "★" else "☆",
                    style = Type.caption.copy(fontSize = 14.sp),
                    color = if (favorite) Accent else TextMuted,
                )
            }
        }
        Spacer(modifier = Modifier.height(Space.xs))
        Text(
            text = channel.name,
            style = Type.cardTitle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Clear failure state: what failed, why, and the two ways out (retry / back to sources). */
@Composable
private fun BrowseError(
    message: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    retryFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.md),
            modifier = Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(Radius.lg))
                .background(Glass)
                .border(1.dp, GlassEdge, RoundedCornerShape(Radius.lg))
                .padding(Space.xl),
        ) {
            Text(
                text = stringResource(R.string.browse_error),
                style = Type.headline,
            )
            Text(
                text = message,
                style = Type.body.copy(color = Danger),
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.browse_error_hint),
                style = Type.caption,
                textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                TvButton(
                    label = stringResource(R.string.retry),
                    onClick = onRetry,
                    variant = ButtonVariant.PRIMARY,
                    modifier = Modifier
                        .focusRequester(retryFocus)
                        .testTag("btn_retry"),
                )
                TvButton(
                    label = stringResource(R.string.browse_back_to_sources),
                    onClick = onBack,
                    variant = ButtonVariant.GHOST,
                    modifier = Modifier.testTag("btn_error_back"),
                )
            }
        }
    }
}
