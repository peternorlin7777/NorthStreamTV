package com.northstream.tv.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.epg.GuideProgramme
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.epg.MiniEpg
import com.northstream.tv.data.epg.miniEpgByChannel
import com.northstream.tv.data.local.GroupKey
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.ui.components.ChannelLogo
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.GroupSavePill
import com.northstream.tv.ui.components.InfoPanel
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.MetaChipRow
import com.northstream.tv.ui.components.NavIconKind
import com.northstream.tv.ui.components.NavPill
import com.northstream.tv.ui.components.StatusBadge
import com.northstream.tv.ui.components.ProgressTrack
import com.northstream.tv.ui.components.StarButton
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceRaised
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import kotlinx.coroutines.delay

/**
 * Live-TV as a dedicated receiver screen rather than a generic poster grid.
 *
 * Structure: groups on the left, the channel list in the middle (channel number, logo, name and
 * the mini EPG with what is on now / next), and a channel info panel on the right. Selecting a
 * channel starts playback; the panel's up/down buttons zap through the provider's channel order.
 *
 * Everything is fed by data that is already loaded — no request is made per visible channel. The
 * mini EPG simply reads the bulk guide that the profile loads for the TV guide, and a channel
 * without guide data shows only its group name.
 */
@Composable
fun LivePane(
    state: Loadable<CatalogData<Channel>>,
    guide: Loadable<GuideResult>?,
    favorites: Set<String>,
    uiState: CatalogUiState,
    onUiStateChange: (CatalogUiState) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPlay: (Channel) -> Unit,
    onRetry: () -> Unit,
    onOpenGuide: () -> Unit,
    focusRestore: FocusRestoreRequest = FocusRestoreRequest(),
    refresh: CatalogRefresh = CatalogRefresh(),
    sort: CatalogSort<Channel>? = null,
    onSortChange: (ContentSort) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    var showInfo by remember { mutableStateOf(true) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            nowMillis = System.currentTimeMillis()
        }
    }

    val channels = state.valueOrNull()?.items.orEmpty()
    val readyGuide = (guide as? Loadable.Ready)?.value as? GuideResult.Ready
    val miniEpg = remember(readyGuide, nowMillis / 30_000) {
        readyGuide?.miniEpgByChannel(nowMillis).orEmpty()
    }
    // Provider channel numbers; a channel without `num` is numbered by its provider position.
    val numbers = remember(channels) {
        channels.mapIndexed { index, channel -> channel.id to (channel.number ?: (index + 1)) }.toMap()
    }
    val categories = state.valueOrNull()?.categories?.map { it.name }?.distinct().orEmpty()
    val categoryFilter = rememberCategoryFilter(categories)
    // -1 means "Alla grupper" or a group the provider no longer sends.
    val categoryIndex = uiState.category?.let { categoryFilter.matches.indexOf(it) } ?: -1
    val visible = remember(channels, uiState.query, uiState.category, uiState.onlyFavorites, favorites) {
        if (uiState.query.isBlank() && uiState.category == null && !uiState.onlyFavorites) {
            channels
        } else {
            channels.filter { channel ->
                val matchesCategory = uiState.category == null || channel.groupTitle == uiState.category
                val matchesQuery = uiState.query.isBlank() ||
                    channel.name.contains(uiState.query.trim(), ignoreCase = true)
                val matchesFavorite = !uiState.onlyFavorites || favorites.contains("live:${channel.id}")
                matchesCategory && matchesQuery && matchesFavorite
            }
        }
    }

    // The list can be ordered by name; the channel numbers stay the provider's numbers.
    val sorter = sort
    val ordered = if (sorter == null) {
        visible
    } else {
        remember(visible, sorter.selected) { sorter.apply(visible) }
    }

    val selected = channels.firstOrNull { it.id == selectedId }
        ?: ordered.firstOrNull()
        ?: channels.firstOrNull()

    val listState = rememberLazyListState()
    val groupListState = rememberLazyListState()
    val firstChannelFocus = remember { FocusRequester() }
    val selectedGroupFocus = remember { FocusRequester() }
    val restoreFocus = remember { FocusRequester() }
    var focusGranted by remember { mutableStateOf(false) }

    LaunchedEffect(focusRestore.token, ordered) {
        val key = focusRestore.key ?: return@LaunchedEffect
        val index = ordered.indexOfFirst { it.id == key }
        if (index >= 0) {
            listState.scrollToItem(index)
            restoreFocus.requestFocusWhenReady()
        }
    }

    // Opening a saved group from Favoriter arrives with the group already selected: scroll the
    // group column to it and put focus there, so the highlighted group is the one being shown.
    // Keyed on the selected group, not on its index: typing in the group filter must not pull
    // focus out of the field and scroll the rail away under the viewer.
    LaunchedEffect(state, ordered, focusRestore.key, uiState.category) {
        if (state !is Loadable.Ready || ordered.isEmpty() || focusRestore.key != null) return@LaunchedEffect
        val index = uiState.category?.let { categoryFilter.matches.indexOf(it) } ?: -1
        if (index >= 0) {
            groupListState.scrollToItem(index + 3)
            if (!focusGranted) focusGranted = selectedGroupFocus.requestFocusWhenReady()
        } else if (!focusGranted) {
            focusGranted = firstChannelFocus.requestFocusWhenReady()
        }
    }

    fun selectAndPlay(channel: Channel) {
        selectedId = channel.id
        onPlay(channel)
    }

    /** Next/previous channel in the provider's own order, wrapping at the ends. */
    fun zap(delta: Int) {
        if (channels.isEmpty()) return
        val index = channels.indexOfFirst { it.id == selected?.id }
        val next = if (index < 0) {
            channels.first()
        } else {
            channels[(index + delta + channels.size) % channels.size]
        }
        selectAndPlay(next)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            // The remote's channel keys zap in the provider's order, the same order the info
            // panel's buttons use, so a viewer never has to reach the panel to change channel.
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.ChannelUp, Key.PageUp -> {
                        zap(-1)
                        true
                    }
                    Key.ChannelDown, Key.PageDown -> {
                        zap(1)
                        true
                    }
                    else -> false
                }
            }
            .testTag("live_pane"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.nav_live),
                style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
            )
            Text(
                text = when (state) {
                    is Loadable.Ready -> buildString {
                        append(stringResource(R.string.live_count, visible.size, channels.size))
                        refresh.lastFetchedAtMillis?.let { fetchedAt ->
                            append(" · ")
                            append(
                                stringResource(
                                    R.string.catalog_fetched_at,
                                    formatFetchedAt(fetchedAt),
                                ),
                            )
                        }
                    }
                    is Loadable.Failed -> stringResource(R.string.error_short)
                    Loadable.Loading -> stringResource(R.string.catalog_loading_short)
                },
                style = TextStyle(fontSize = 13.sp, color = TextMuted),
            )
            Spacer(modifier = Modifier.weight(1f))
            if (sorter != null) {
                SortButton(
                    sort = sorter,
                    onSortChange = onSortChange,
                    title = stringResource(R.string.nav_live),
                    testTagPrefix = "live",
                )
            }
            TvTextField(
                value = uiState.query,
                onValueChange = { onUiStateChange(uiState.copy(query = it)) },
                label = stringResource(R.string.live_search_hint),
                modifier = Modifier
                    .width(230.dp)
                    .testTag("live_search"),
            )
            TvButton(
                label = stringResource(
                    if (showInfo) R.string.live_hide_info else R.string.live_show_info,
                ),
                onClick = { showInfo = !showInfo },
                modifier = Modifier.testTag("live_toggle_info"),
            )
            TvButton(
                label = stringResource(R.string.nav_guide),
                onClick = onOpenGuide,
                modifier = Modifier.testTag("live_open_guide"),
            )
            // The catalogs are downloaded again by themselves only after 72 hours.
            if (refresh.available) {
                TvButton(
                    label = stringResource(
                        if (refresh.busy) R.string.updating else R.string.update_now,
                    ),
                    onClick = refresh.onRefresh,
                    enabled = !refresh.busy,
                    modifier = Modifier.testTag("live_refresh_catalog"),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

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
                testTag = "btn_retry",
            )

            is Loadable.Ready -> when {
                channels.isEmpty() -> EmptyPane(
                    message = stringResource(R.string.live_empty),
                    hint = stringResource(R.string.live_empty_hint),
                    modifier = Modifier.weight(1f),
                )

                else -> Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    LazyColumn(
                        state = groupListState,
                        modifier = Modifier
                            .width(206.dp)
                            .fillMaxHeight()
                            .testTag("live_groups"),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        contentPadding = PaddingValues(end = 10.dp),
                    ) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 6.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.live_channels_header),
                                    style = TextStyle(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = channels.size.toString(),
                                    style = TextStyle(fontSize = 12.sp, color = TextMuted),
                                )
                            }
                        }
                        item {
                            TvTextField(
                                value = categoryFilter.query,
                                onValueChange = categoryFilter.onQueryChange,
                                label = stringResource(R.string.catalog_filter_groups),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .testTag("live_category_filter"),
                            )
                        }
                        item {
                            NavPill(
                                label = stringResource(R.string.live_all_groups),
                                selected = uiState.category == null,
                                onClick = { onUiStateChange(uiState.copy(category = null)) },
                                trailing = channels.size.takeIf { it > 0 }?.toString(),
                                modifier = Modifier.testTag("live_category_all"),
                            )
                        }
                        item {
                            NavPill(
                                label = stringResource(R.string.nav_favorites),
                                selected = uiState.onlyFavorites,
                                onClick = {
                                    onUiStateChange(uiState.copy(onlyFavorites = !uiState.onlyFavorites))
                                },
                                icon = NavIconKind.FAVORITES,
                                trailing = favorites.count { it.startsWith("live:") }
                                    .takeIf { it > 0 }
                                    ?.toString(),
                                modifier = Modifier.testTag("live_fav_filter"),
                            )
                        }
                        if (categoryFilter.matches.isEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.live_no_groups),
                                    style = TextStyle(fontSize = 12.sp, color = TextMuted),
                                    modifier = Modifier.padding(start = 6.dp, top = 4.dp),
                                )
                            }
                        }
                        items(categoryFilter.matches, key = { it }) { category ->
                            val groupKey = GroupKey.of(GroupScope.LIVE, category)
                            val selectedGroup = uiState.category == category
                            Column {
                                NavPill(
                                    label = category,
                                    selected = selectedGroup,
                                    onClick = { onUiStateChange(uiState.copy(category = category)) },
                                    starred = groupKey != null && favorites.contains(groupKey.key),
                                    modifier = Modifier
                                        .then(
                                            if (selectedGroup) {
                                                Modifier.focusRequester(selectedGroupFocus)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .testTag("live_category_$category"),
                                )
                                // The save action sits under the selected group, so it is one press
                                // away wherever in a long list the viewer picked the group.
                                if (selectedGroup && groupKey != null) {
                                    GroupSavePill(
                                        saved = favorites.contains(groupKey.key),
                                        onClick = { onToggleFavorite(groupKey.key) },
                                        testTag = "live_group_save",
                                        modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(18.dp))

                    if (ordered.isEmpty()) {
                        EmptyPane(
                            message = stringResource(R.string.live_no_channels),
                            hint = stringResource(R.string.live_no_channels_hint),
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(if (showInfo) 1.25f else 1f)
                                .fillMaxHeight()
                                .testTag("live_channel_list"),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(end = 6.dp, bottom = 12.dp),
                        ) {
                            itemsIndexed(ordered, key = { _, channel -> channel.id }) { index, channel ->
                                val isSelected = selected?.id == channel.id
                                val epg = miniEpg[channel.id]
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FocusableTile(
                                        onClick = {
                                            selectedId = channel.id
                                            selectAndPlay(channel)
                                        },
                                        selected = isSelected,
                                        contentPadding = 10,
                                        modifier = Modifier
                                            .weight(1f)
                                            .then(
                                                if (focusRestore.key != null && channel.id == focusRestore.key) {
                                                    Modifier.focusRequester(restoreFocus)
                                                } else if (index == 0) {
                                                    Modifier.focusRequester(firstChannelFocus)
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .testTag("live_channel_${channel.id}"),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = (numbers[channel.id] ?: (index + 1)).toString(),
                                                style = TextStyle(
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isSelected) Accent else TextMuted,
                                                ),
                                                modifier = Modifier.width(32.dp),
                                            )
                                            ChannelLogo(
                                                logoUrl = channel.logoUrl,
                                                name = channel.name,
                                                modifier = Modifier
                                                    .width(54.dp)
                                                    .height(32.dp),
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = channel.name,
                                                        style = TextStyle(
                                                            fontSize = 14.sp,
                                                            fontWeight = if (isSelected) {
                                                                FontWeight.SemiBold
                                                            } else {
                                                                FontWeight.Normal
                                                            },
                                                            color = TextPrimary,
                                                        ),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    if (isSelected) {
                                                        StatusBadge(
                                                            text = stringResource(R.string.live_badge_playing),
                                                        )
                                                    }
                                                }
                                                if (showInfo) {
                                                    MiniEpgLines(
                                                        epg = epg,
                                                        fallback = channel.groupTitle,
                                                        nowMillis = nowMillis,
                                                    )
                                                } else {
                                                    Text(
                                                        text = channel.groupTitle,
                                                        style = TextStyle(fontSize = 11.sp, color = TextMuted),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    StarButton(
                                        favorite = favorites.contains("live:${channel.id}"),
                                        onClick = { onToggleFavorite("live:${channel.id}") },
                                        testTag = "live_fav_${channel.id}",
                                    )
                                }
                            }
                        }

                        if (showInfo) {
                            Spacer(modifier = Modifier.width(16.dp))
                            LiveInfoPanel(
                                channel = selected,
                                number = selected?.let { numbers[it.id] },
                                epg = selected?.let { miniEpg[it.id] },
                                favorite = selected != null && favorites.contains("live:${selected.id}"),
                                nowMillis = nowMillis,
                                onPlay = { selected?.let(::selectAndPlay) },
                                onPrevious = { zap(-1) },
                                onNext = { zap(1) },
                                onToggleFavorite = {
                                    selected?.let { onToggleFavorite("live:${it.id}") }
                                },
                                onOpenGuide = onOpenGuide,
                                modifier = Modifier
                                    .width(330.dp)
                                    .fillMaxHeight()
                                    .testTag("live_info"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniEpgLines(
    epg: MiniEpg?,
    fallback: String,
    nowMillis: Long,
) {
    val current = epg?.current
    if (current == null) {
        Text(
            text = fallback,
            style = TextStyle(fontSize = 11.sp, color = TextMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    Text(
        text = "${formatTime(current.startMillis)} ${current.title}",
        style = TextStyle(fontSize = 11.sp, color = TextPrimary),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    epg.next?.let { next ->
        Text(
            text = stringResource(R.string.live_next, formatTime(next.startMillis), next.title),
            style = TextStyle(fontSize = 10.sp, color = TextMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val duration = (current.endMillis - current.startMillis).coerceAtLeast(1)
    val progress = ((nowMillis - current.startMillis).toFloat() / duration).coerceIn(0f, 1f)
    ProgressTrack(progress = progress, modifier = Modifier.padding(top = 3.dp), height = 2)
}

@Composable
private fun LiveInfoPanel(
    channel: Channel?,
    number: Int?,
    epg: MiniEpg?,
    favorite: Boolean,
    nowMillis: Long,
    onPlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenGuide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    InfoPanel(modifier = modifier) {
        if (channel == null) {
            Text(
                text = stringResource(R.string.live_select_channel),
                style = TextStyle(fontSize = 15.sp, color = TextMuted),
            )
            return@InfoPanel
        }

        // Programme details scroll inside their own block; the buttons below stay pinned, which
        // keeps every action reachable with the remote even for long descriptions.
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Channel artwork block: the provider logo on the panel's own gradient. No programme
            // still is invented when the panel does not deliver one.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(SurfaceRaised, SurfaceDark))),
                contentAlignment = Alignment.Center,
            ) {
                ChannelLogo(
                    logoUrl = channel.logoUrl,
                    name = channel.name,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp),
                )
            }
            Text(
                text = channel.name,
                style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            MetaChipRow(
                values = listOf(
                    number?.let { stringResource(R.string.live_channel_number, it) },
                    channel.groupTitle,
                    epg?.current?.let { stringResource(R.string.live_on_air) },
                ),
                highlightFirst = true,
            )

            CurrentProgrammeBlock(epg = epg, nowMillis = nowMillis)
        }

        TvButton(
            label = stringResource(R.string.live_play_channel),
            onClick = onPlay,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_info_play"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvButton(
                label = stringResource(R.string.live_channel_up),
                onClick = onPrevious,
                modifier = Modifier
                    .weight(1f)
                    .testTag("live_info_prev"),
            )
            TvButton(
                label = stringResource(R.string.live_channel_down),
                onClick = onNext,
                modifier = Modifier
                    .weight(1f)
                    .testTag("live_info_next"),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvButton(
                label = stringResource(
                    if (favorite) R.string.guide_favorite_on else R.string.guide_favorite_off,
                ),
                onClick = onToggleFavorite,
                modifier = Modifier
                    .weight(1f)
                    .testTag("live_info_favorite"),
            )
            TvButton(
                label = stringResource(R.string.nav_guide),
                onClick = onOpenGuide,
                modifier = Modifier
                    .weight(1f)
                    .testTag("live_info_guide"),
            )
        }
    }
}

@Composable
private fun CurrentProgrammeBlock(epg: MiniEpg?, nowMillis: Long) {
    val current = epg?.current
    if (current == null) {
        Text(
            text = stringResource(R.string.live_no_epg),
            style = TextStyle(fontSize = 12.sp, color = TextMuted),
            modifier = Modifier.testTag("live_info_no_epg"),
        )
        return
    }

    Text(
        text = stringResource(
            R.string.live_now,
            formatTime(current.startMillis),
            formatTime(current.endMillis),
        ),
        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Accent),
    )
    Text(
        text = current.title,
        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    if (current.description.isNotBlank()) {
        Text(
            text = current.description,
            style = TextStyle(fontSize = 11.sp, color = TextMuted),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val duration = (current.endMillis - current.startMillis).coerceAtLeast(1)
    ProgressTrack(
        progress = ((nowMillis - current.startMillis).toFloat() / duration).coerceIn(0f, 1f),
        height = 3,
    )

    epg?.next?.let { next ->
        NextProgrammeLine(next = next)
    }
}

@Composable
private fun NextProgrammeLine(next: GuideProgramme) {
    Text(
        text = stringResource(
            R.string.live_next_program,
            formatTime(next.startMillis),
            formatTime(next.endMillis),
        ),
        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = TextMuted),
        modifier = Modifier.padding(top = 4.dp),
    )
    Text(
        text = next.title,
        style = TextStyle(fontSize = 13.sp, color = TextPrimary),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}
