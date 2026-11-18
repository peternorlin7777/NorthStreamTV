package com.northstream.tv.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.epg.GuideProgramme
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.epg.GuideWindow
import com.northstream.tv.data.epg.miniEpgByChannel
import com.northstream.tv.data.local.GroupKey
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.ui.components.ChannelLogo
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.components.GroupSavePill
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.ProgressTrack
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Live-TV as a receiver screen: groups on the left, the focused channel's information above a
 * time-based programme grid.
 *
 * The grid is the channel list — number, logo, name and the programmes on the timeline — so the
 * viewer can both zap and see what is on later without changing screens. The information block
 * shows the artwork, the focused programme with its time span and remaining minutes, the channel
 * name and its favourite star.
 *
 * Everything is fed by data that is already loaded: the live catalog and the profile's bulk guide.
 * A provider without XMLTV simply gets channel rows without programme blocks; nothing is invented.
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
    var focusedChannelId by remember { mutableStateOf<String?>(null) }
    var focusedProgramme by remember { mutableStateOf<GuideProgramme?>(null) }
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

    val active = ordered.firstOrNull { it.id == focusedChannelId }
        ?: ordered.firstOrNull { it.id == selectedId }
        ?: ordered.firstOrNull()
    val activeMini = active?.let { miniEpg[it.id] }
    val programme = focusedProgramme ?: activeMini?.current

    val guideRows = remember(ordered, readyGuide) {
        val rows = readyGuide?.channels?.associateBy { it.channel.id }.orEmpty()
        ordered.map { channel -> channel to rows[channel.id]?.programmes.orEmpty() }
    }

    val groupListState = rememberLazyListState()
    val gridState = rememberLazyListState()
    val selectedGroupFocus = remember { FocusRequester() }
    val firstChannelFocus = remember { FocusRequester() }
    var focusGranted by remember { mutableStateOf(false) }

    // Opening a saved group from Favoriter arrives with the group already selected: scroll the
    // group column to it and put focus there. Otherwise the first channel row owns the focus.
    LaunchedEffect(state, ordered, focusRestore.key, uiState.category) {
        if (state !is Loadable.Ready || ordered.isEmpty() || focusRestore.key != null) {
            return@LaunchedEffect
        }
        val index = uiState.category?.let { categoryFilter.matches.indexOf(it) } ?: -1
        if (index >= 0) {
            groupListState.scrollToItem(index + 3)
            if (!focusGranted) focusGranted = selectedGroupFocus.requestFocusWhenReady()
        } else if (!focusGranted) {
            focusGranted = firstChannelFocus.requestFocusWhenReady()
        }
    }

    fun select(channel: Channel) {
        selectedId = channel.id
        focusedChannelId = channel.id
        focusedProgramme = null
        onPlay(channel)
    }

    /** Next/previous channel in the provider's own order, wrapping at the ends. */
    fun zap(delta: Int) {
        if (channels.isEmpty()) return
        val index = channels.indexOfFirst { it.id == active?.id }
        val next = if (index < 0) {
            channels.first()
        } else {
            channels[(index + delta + channels.size) % channels.size]
        }
        select(next)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            // The remote's channel keys zap in the provider's order, the same order the group
            // column's buttons use, so a viewer never has to reach a button to change channel.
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

            is Loadable.Ready -> if (channels.isEmpty()) {
                EmptyPane(
                    message = stringResource(R.string.live_empty),
                    hint = stringResource(R.string.live_empty_hint),
                    modifier = Modifier.weight(1f),
                )
            } else {
                Row(modifier = Modifier.fillMaxSize()) {
                    LiveGroupColumn(
                        channels = channels,
                        visibleCount = visible.size,
                        categories = categoryFilter.matches,
                        categoryQuery = categoryFilter.query,
                        onCategoryQueryChange = categoryFilter.onQueryChange,
                        uiState = uiState,
                        onUiStateChange = onUiStateChange,
                        favorites = favorites,
                        onToggleFavorite = onToggleFavorite,
                        listState = groupListState,
                        selectedGroupFocus = selectedGroupFocus,
                        fetchedAt = refresh.lastFetchedAtMillis,
                        refresh = refresh,
                        sort = sorter,
                        onSortChange = onSortChange,
                        showInfo = showInfo,
                        onToggleInfo = { showInfo = !showInfo },
                        onOpenGuide = onOpenGuide,
                        onPrevious = { zap(-1) },
                        onNext = { zap(1) },
                    )

                    Spacer(modifier = Modifier.width(20.dp))

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        if (showInfo) {
                            LiveChannelHeader(
                                channel = active,
                                number = active?.let { numbers[it.id] },
                                programme = programme,
                                next = activeMini?.next,
                                favorite = active != null && favorites.contains("live:${active.id}"),
                                nowMillis = nowMillis,
                                onToggleFavorite = {
                                    active?.let { onToggleFavorite("live:${it.id}") }
                                },
                                modifier = Modifier.testTag("live_info"),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        guideStatus(guide)?.let { status ->
                            Text(
                                text = status,
                                style = TextStyle(fontSize = 11.sp, color = TextMuted),
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }

                        if (ordered.isEmpty()) {
                            EmptyPane(
                                message = stringResource(R.string.live_no_channels),
                                hint = stringResource(R.string.live_no_channels_hint),
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            LiveGuideGrid(
                                rows = guideRows,
                                numbers = numbers,
                                window = readyGuide?.let {
                                    GuideWindow(it.windowStartMillis, it.windowEndMillis)
                                },
                                favorites = favorites,
                                nowMillis = nowMillis,
                                activeChannelId = active?.id,
                                selectedId = selectedId,
                                onFocusChannel = { channel ->
                                    focusedChannelId = channel.id
                                    focusedProgramme = null
                                },
                                onFocusProgramme = { channel, entry ->
                                    focusedChannelId = channel.id
                                    focusedProgramme = entry
                                },
                                onPlay = ::select,
                                onToggleFavorite = onToggleFavorite,
                                focusRestoreKey = focusRestore.key,
                                firstChannelFocus = firstChannelFocus,
                                listState = gridState,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Short local guide status shown above the grid, or null when programmes are available. */
@Composable
private fun guideStatus(guide: Loadable<GuideResult>?): String? = when (guide) {
    null, Loadable.Loading -> stringResource(R.string.guide_status_loading)
    is Loadable.Failed -> stringResource(R.string.guide_status_failed)
    is Loadable.Ready -> when (guide.value) {
        is GuideResult.Ready -> null
        is GuideResult.Empty -> stringResource(R.string.guide_status_unavailable)
        is GuideResult.Failed -> stringResource(R.string.guide_status_failed)
    }
}

/**
 * Group column: the catalog-style plain text list with the compact controls above it. It mirrors
 * the movie/series column so the two libraries feel like one receiver.
 */
@Composable
private fun LiveGroupColumn(
    channels: List<Channel>,
    visibleCount: Int,
    categories: List<String>,
    categoryQuery: String,
    onCategoryQueryChange: (String) -> Unit,
    uiState: CatalogUiState,
    onUiStateChange: (CatalogUiState) -> Unit,
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    listState: LazyListState,
    selectedGroupFocus: FocusRequester,
    fetchedAt: Long?,
    refresh: CatalogRefresh,
    sort: CatalogSort<*>?,
    onSortChange: (ContentSort) -> Unit,
    showInfo: Boolean,
    onToggleInfo: () -> Unit,
    onOpenGuide: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val countText = buildString {
        append(stringResource(R.string.live_count, visibleCount, channels.size))
        fetchedAt?.let { fetched ->
            append(" · ")
            append(stringResource(R.string.catalog_fetched_at, formatFetchedAt(fetched)))
        }
    }

    Column(modifier = Modifier.width(258.dp).fillMaxHeight()) {
        Text(
            text = countText,
            style = TextStyle(fontSize = 12.sp, color = TextMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(8.dp))

        TvTextField(
            value = uiState.query,
            onValueChange = { onUiStateChange(uiState.copy(query = it)) },
            label = stringResource(R.string.live_search_hint),
            showLabel = false,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_search"),
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (sort != null) {
            SortButton(
                sort = sort,
                onSortChange = onSortChange,
                title = stringResource(R.string.nav_live),
                testTagPrefix = "live",
                compact = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        if (refresh.available) {
            TvButton(
                label = stringResource(
                    if (refresh.busy) R.string.updating else R.string.update_now,
                ),
                onClick = refresh.onRefresh,
                enabled = !refresh.busy,
                compact = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_refresh_catalog"),
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TvButton(
                label = stringResource(R.string.nav_guide),
                onClick = onOpenGuide,
                compact = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("live_open_guide"),
            )
            TvButton(
                label = stringResource(
                    if (showInfo) R.string.live_hide_info else R.string.live_show_info,
                ),
                onClick = onToggleInfo,
                compact = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("live_toggle_info"),
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TvButton(
                label = stringResource(R.string.live_channel_up),
                onClick = onPrevious,
                compact = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("live_info_prev"),
            )
            TvButton(
                label = stringResource(R.string.live_channel_down),
                onClick = onNext,
                compact = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("live_info_next"),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("live_groups"),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item {
                TvTextField(
                    value = categoryQuery,
                    onValueChange = onCategoryQueryChange,
                    label = stringResource(R.string.catalog_filter_groups),
                    showLabel = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .testTag("live_category_filter"),
                )
            }
            item {
                CategoryRow(
                    label = stringResource(R.string.live_all_groups),
                    selected = uiState.category == null,
                    starred = false,
                    onClick = { onUiStateChange(uiState.copy(category = null)) },
                    modifier = Modifier.testTag("live_category_all"),
                )
            }
            item {
                CategoryRow(
                    label = stringResource(R.string.nav_favorites),
                    selected = uiState.onlyFavorites,
                    starred = favorites.any { it.startsWith("live:") },
                    onClick = {
                        onUiStateChange(uiState.copy(onlyFavorites = !uiState.onlyFavorites))
                    },
                    modifier = Modifier.testTag("live_fav_filter"),
                )
            }
            if (categories.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.live_no_groups),
                        style = TextStyle(fontSize = 12.sp, color = TextMuted),
                        modifier = Modifier.padding(start = 14.dp, top = 4.dp),
                    )
                }
            }
            items(categories, key = { it }) { category ->
                val groupKey = GroupKey.of(GroupScope.LIVE, category)
                val selectedGroup = uiState.category == category
                Column {
                    CategoryRow(
                        label = category,
                        selected = selectedGroup,
                        starred = groupKey != null && favorites.contains(groupKey.key),
                        onClick = { onUiStateChange(uiState.copy(category = category)) },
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
                    if (selectedGroup && groupKey != null) {
                        GroupSavePill(
                            saved = favorites.contains(groupKey.key),
                            onClick = { onToggleFavorite(groupKey.key) },
                            testTag = "live_group_save",
                            modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The focused channel's block: artwork, programme title, time span with progress and remaining
 * minutes, the channel name and its favourite star.
 */
@Composable
private fun LiveChannelHeader(
    channel: Channel?,
    number: Int?,
    programme: GuideProgramme?,
    next: GuideProgramme?,
    favorite: Boolean,
    nowMillis: Long,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (channel == null) {
        Text(
            text = stringResource(R.string.live_select_channel),
            style = TextStyle(fontSize = 15.sp, color = TextMuted),
            modifier = modifier,
        )
        return
    }

    val liveNow = programme?.isLiveAt(nowMillis) == true
    val remainingMinutes = programme?.takeIf { liveNow }
        ?.let { (((it.endMillis - nowMillis) + 59_999L) / 60_000L).toInt().coerceAtLeast(0) }
    val favoriteDescription = stringResource(
        if (favorite) R.string.guide_favorite_remove_channel else R.string.guide_favorite_add_channel,
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Channel artwork block. The provider's logo sits on black, exactly like the receiver's
        // preview area; no programme still is invented when the panel does not deliver one.
        Box(
            modifier = Modifier
                .fillMaxWidth(0.32f)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            ChannelLogo(
                logoUrl = channel.logoUrl,
                name = channel.name,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (programme == null) {
                Text(
                    text = stringResource(R.string.live_no_epg),
                    style = TextStyle(
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("live_info_no_epg"),
                )
            } else {
                Text(
                    text = programme.title,
                    style = TextStyle(
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.live_time_range,
                            formatTime(programme.startMillis),
                            formatTime(programme.endMillis),
                        ),
                        style = TextStyle(fontSize = 15.sp, color = TextSecondary),
                        maxLines = 1,
                    )
                    if (liveNow) {
                        val duration = (programme.endMillis - programme.startMillis)
                            .coerceAtLeast(1L)
                        // The line takes whatever the time and the remaining minutes leave
                        // over, so the row still fits a 960 dp wide TV without clipping.
                        ProgressTrack(
                            progress = ((nowMillis - programme.startMillis).toFloat() / duration)
                                .coerceIn(0f, 1f),
                            height = 3,
                            modifier = Modifier.weight(1f),
                        )
                        remainingMinutes?.let { minutes ->
                            Text(
                                text = stringResource(R.string.live_minutes_left, minutes),
                                style = TextStyle(fontSize = 14.sp, color = TextSecondary),
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (programme.description.isNotBlank()) {
                    Text(
                        text = programme.description,
                        style = TextStyle(fontSize = 13.sp, color = TextMuted),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (next != null) {
                Text(
                    text = stringResource(
                        R.string.live_next_program,
                        formatTime(next.startMillis),
                        formatTime(next.endMillis),
                    ) + " · " + next.title,
                    style = TextStyle(fontSize = 11.sp, color = TextMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(0.26f),
            horizontalAlignment = Alignment.End,
        ) {
            Box(
                modifier = Modifier
                    .testTag("live_info_favorite")
                    .clip(CircleShape)
                    .clickable(onClick = onToggleFavorite)
                    .semantics { contentDescription = favoriteDescription }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (favorite) "★" else "☆",
                    style = TextStyle(
                        fontSize = 21.sp,
                        color = if (favorite) Accent else TextPrimary,
                    ),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = channel.name,
                style = TextStyle(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                ),
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = number?.let { stringResource(R.string.live_channel_number, it) }
                    ?: channel.groupTitle,
                style = TextStyle(fontSize = 11.sp, color = TextMuted),
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Time-based channel grid: a fixed channel column (number, logo, name, favourite) and a
 * horizontally scrolled programme strip under a half-hour ruler.
 *
 * The viewport opens just before "now" instead of at the start of the fetched day, and the
 * focused programme is kept inside the visible strip the same way a receiver scrolls its guide.
 */
@Composable
private fun LiveGuideGrid(
    rows: List<Pair<Channel, List<GuideProgramme>>>,
    numbers: Map<String, Int>,
    window: GuideWindow?,
    favorites: Set<String>,
    nowMillis: Long,
    activeChannelId: String?,
    selectedId: String?,
    onFocusChannel: (Channel) -> Unit,
    onFocusProgramme: (Channel, GuideProgramme) -> Unit,
    onPlay: (Channel) -> Unit,
    onToggleFavorite: (String) -> Unit,
    focusRestoreKey: String?,
    firstChannelFocus: FocusRequester,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val minuteWidth = LIVE_MINUTE_WIDTH
    val perMinutePx = with(density) { minuteWidth.toPx() }
    val labelWidth = LIVE_CHANNEL_COLUMN
    val restoreFocus = remember { FocusRequester() }
    var scrollPx by remember(window?.startMillis) { mutableFloatStateOf(0f) }

    if (window == null) {
        // No guide at all: the channel column is still a usable channel list, with empty strips.
        LazyColumn(
            state = listState,
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            itemsIndexed(rows, key = { _, row -> row.first.id }) { index, row ->
                Row(modifier = Modifier.fillMaxWidth().height(LIVE_ROW_HEIGHT)) {
                    LiveChannelCell(
                        channel = row.first,
                        number = numbers[row.first.id],
                        favorite = favorites.contains("live:${row.first.id}"),
                        active = activeChannelId == row.first.id,
                        onFocus = { onFocusChannel(row.first) },
                        onPlay = { onPlay(row.first) },
                        onToggleFavorite = { onToggleFavorite("live:${row.first.id}") },
                        modifier = Modifier
                            .width(labelWidth)
                            .fillMaxHeight()
                            .then(
                                if (focusRestoreKey != null && row.first.id == focusRestoreKey) {
                                    Modifier.focusRequester(restoreFocus)
                                } else if (index == 0) {
                                    Modifier.focusRequester(firstChannelFocus)
                                } else {
                                    Modifier
                                },
                            )
                            .testTag("live_channel_${row.first.id}"),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clipToBounds()
                            .background(SurfaceDark.copy(alpha = 0.3f), RoundedCornerShape(5.dp)),
                    )
                }
            }
        }
        return
    }

    val nowOffsetPx = ((nowMillis - window.startMillis) / 60_000f) * perMinutePx
    val totalPx = ((window.durationMillis / 60_000f) * perMinutePx)
    val labelPx = with(density) { labelWidth.toPx() }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val availablePx = with(density) { maxWidth.toPx() }
        val viewportPx = (availablePx - labelPx).coerceAtLeast(1f)
        val maxScroll = max(0f, totalPx - viewportPx)

        LaunchedEffect(window.startMillis, viewportPx, focusRestoreKey) {
            scrollPx = (nowOffsetPx - viewportPx / 3f).coerceIn(0f, maxScroll)
            if (focusRestoreKey != null) {
                val index = rows.indexOfFirst { it.first.id == focusRestoreKey }
                if (index >= 0) {
                    listState.scrollToItem(index)
                    restoreFocus.requestFocusWhenReady()
                }
            }
        }

        fun ensureVisible(startPx: Float, widthPx: Float) {
            val padding = with(density) { 24.dp.toPx() }
            scrollPx = when {
                startPx < scrollPx -> (startPx - padding).coerceIn(0f, maxScroll)
                startPx + widthPx > scrollPx + viewportPx ->
                    (startPx + widthPx - viewportPx + padding).coerceIn(0f, maxScroll)
                else -> scrollPx
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Ruler: the date and current time on the left, half-hour labels over the strip.
            Row(modifier = Modifier.fillMaxWidth().height(26.dp)) {
                Text(
                    text = "${formatLiveDate(nowMillis)} ${formatTime(nowMillis)}",
                    style = TextStyle(fontSize = 12.sp, color = Accent),
                    maxLines = 1,
                    modifier = Modifier.width(labelWidth),
                )
                Box(modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(-scrollPx.roundToInt(), 0) }
                            .width(with(density) { totalPx.toDp() })
                            .fillMaxHeight(),
                    ) {
                        var slot = window.startMillis
                        while (slot < window.endMillis) {
                            val xPx = ((slot - window.startMillis) / 60_000f) * perMinutePx
                            Text(
                                text = formatTime(slot),
                                style = TextStyle(fontSize = 12.sp, color = TextSecondary),
                                modifier = Modifier.offset { IntOffset(xPx.roundToInt(), 0) },
                            )
                            slot += LIVE_RULER_STEP_MILLIS
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                itemsIndexed(rows, key = { _, row -> row.first.id }) { index, row ->
                    val channel = row.first
                    val programmes = row.second
                    Row(modifier = Modifier.fillMaxWidth().height(LIVE_ROW_HEIGHT)) {
                        LiveChannelCell(
                            channel = channel,
                            number = numbers[channel.id],
                            favorite = favorites.contains("live:${channel.id}"),
                            active = activeChannelId == channel.id || selectedId == channel.id,
                            onFocus = { onFocusChannel(channel) },
                            onPlay = { onPlay(channel) },
                            onToggleFavorite = { onToggleFavorite("live:${channel.id}") },
                            modifier = Modifier
                                .width(labelWidth)
                                .fillMaxHeight()
                                .then(
                                    if (focusRestoreKey != null && channel.id == focusRestoreKey) {
                                        Modifier.focusRequester(restoreFocus)
                                    } else if (index == 0) {
                                        Modifier.focusRequester(firstChannelFocus)
                                    } else {
                                        Modifier
                                    },
                                )
                                .testTag("live_channel_${channel.id}"),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clipToBounds()
                                .background(SurfaceDark.copy(alpha = 0.3f), RoundedCornerShape(5.dp)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(-scrollPx.roundToInt(), 0) }
                                    .width(with(density) { totalPx.toDp() })
                                    .fillMaxHeight(),
                            ) {
                                if (nowOffsetPx in 0f..totalPx) {
                                    Box(
                                        modifier = Modifier
                                            .offset { IntOffset(nowOffsetPx.roundToInt(), 0) }
                                            .width(2.dp)
                                            .fillMaxHeight()
                                            .background(Accent.copy(alpha = 0.9f)),
                                    )
                                }
                                programmes.forEach { entry ->
                                    val start = max(entry.startMillis, window.startMillis)
                                    val end = min(entry.endMillis, window.endMillis)
                                    if (end <= start) return@forEach
                                    val startPx = ((start - window.startMillis) / 60_000f) * perMinutePx
                                    val widthPx = (((end - start) / 60_000f) * perMinutePx) - 2f
                                    LiveProgrammeBlock(
                                        title = entry.title,
                                        isNow = entry.isLiveAt(nowMillis),
                                        onClick = { onPlay(channel) },
                                        onFocused = {
                                            onFocusProgramme(channel, entry)
                                            ensureVisible(startPx, widthPx)
                                        },
                                        modifier = Modifier
                                            .offset { IntOffset(startPx.roundToInt(), 0) }
                                            .width(with(density) { widthPx.toDp() })
                                            .fillMaxHeight()
                                            .testTag("live_programme_${entry.id}"),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveChannelCell(
    channel: Channel,
    number: Int?,
    favorite: Boolean,
    active: Boolean,
    onFocus: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val favoriteDescription = stringResource(
        if (favorite) R.string.guide_favorite_remove_channel else R.string.guide_favorite_add_channel,
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) Color(0x26FFFFFF) else Color.Transparent)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .clickable(onClick = onPlay)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = number?.toString().orEmpty(),
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (active) Accent else TextMuted,
            ),
            modifier = Modifier.width(30.dp),
        )
        ChannelLogo(
            logoUrl = channel.logoUrl,
            name = channel.name,
            modifier = Modifier.width(40.dp).height(26.dp),
        )
        Text(
            text = channel.name,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = if (active) Accent else TextPrimary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .testTag("live_fav_${channel.id}")
                .clip(CircleShape)
                .clickable(onClick = onToggleFavorite)
                .semantics { contentDescription = favoriteDescription }
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Text(
                text = if (favorite) "★" else "☆",
                style = TextStyle(fontSize = 13.sp, color = if (favorite) Accent else TextMuted),
            )
        }
    }
}

@Composable
private fun LiveProgrammeBlock(
    title: String,
    isNow: Boolean,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(5.dp)
    val background = when {
        focused -> Pill
        isNow -> Color(0x4DE3F1FA)
        else -> Color(0x2689B4D0)
    }
    val contentColor = if (focused) OnPill else TextPrimary

    Box(
        modifier = modifier
            .padding(1.dp)
            .clip(shape)
            .background(background)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = title,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = if (isNow) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatLiveDate(millis: Long): String =
    SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(millis))

/** A channel label column wide enough for number, logo and a readable name. */
private val LIVE_CHANNEL_COLUMN = 258.dp
private val LIVE_ROW_HEIGHT = 44.dp
private val LIVE_MINUTE_WIDTH = 3.dp
private const val LIVE_RULER_STEP_MILLIS = 30L * 60L * 1000L
