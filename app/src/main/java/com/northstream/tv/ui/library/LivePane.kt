package com.northstream.tv.ui.library

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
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
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.ChannelLogo
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.components.GroupSavePill
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.PageHeader
import com.northstream.tv.ui.components.ProgressTrack
import com.northstream.tv.ui.components.StatusBadge
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.isLargeText
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Divider
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.PanelEdge
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceRaised
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.TextSecondary
import com.northstream.tv.ui.theme.Type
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
    favorites: FavoriteKeys,
    uiState: CatalogUiState,
    onUiStateChange: (CatalogUiState) -> Unit,
    onToggleFavorite: (String) -> Unit,
    /**
     * Plays [Channel]; the second argument is exactly the list the viewer is looking at, so the
     * player's channel keys zap through the same order.
     */
    onPlay: (Channel, List<Channel>) -> Unit,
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
    // Saved groups first, the provider's own order kept inside both halves. The filtered list is
    // ordered too, so searching groups never changes the reading order a viewer has learned.
    val orderedGroupNames = remember(categoryFilter.matches, favorites) {
        orderGroups(categoryFilter.matches, GroupScope.LIVE, favorites.asSet())
    }
    // Same rule as the catalog: favourites only narrow this list while the favourite filter is
    // on, so a star must not re-filter the channels the viewer is searching in.
    val favouriteFilterKey = if (uiState.onlyFavorites) favorites else null
    val visible = remember(
        channels,
        uiState.query,
        uiState.category,
        uiState.onlyFavorites,
        favouriteFilterKey,
    ) {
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
    // A focused programme from a channel the current filter hides must not describe the header
    // of the channel that is actually on screen.
    val programme = focusedProgramme
        ?.takeIf { focusedChannelId != null && ordered.any { channel -> channel.id == focusedChannelId } }
        ?: activeMini?.current

    val guideRows = remember(ordered, readyGuide) {
        val rows = readyGuide?.channels?.associateBy { it.channel.id }.orEmpty()
        ordered.map { channel -> channel to rows[channel.id]?.programmes.orEmpty() }
    }

    val groupListState = rememberLazyListState()
    val gridState = rememberLazyListState()
    val selectedGroupFocus = remember { FocusRequester() }
    val firstChannelFocus = remember { FocusRequester() }
    val allGroupsFocus = remember { FocusRequester() }
    // The channel search field and the header star name each other: UP from the field reaches the
    // star, and UP from the star comes back into the column instead of stopping in the corner.
    // The grid's first row is what RIGHT from either field hands the remote to.
    val headerStarFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    // Separate from firstChannelFocus: that one is the "open the pane on the first channel"
    // grant, this one is only the RIGHT target of the two filter fields.
    val contentFocus = remember { FocusRequester() }
    // The group filter itself: LEFT off the first channel row comes back here, so the RIGHT
    // hand-over has a return path instead of leaving the viewer in the list.
    val filterFocus = remember { FocusRequester() }
    // V3: the update button, the loading status that holds the focus while the download runs, and
    // the retry button of a failed download. The viewer's own update is the only thing that moves
    // the focus here, so opening the pane is unchanged.
    val refreshFocus = remember { FocusRequester() }
    val loadingFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    // True from the viewer's press on Update now until the answer is on screen again.
    var refocusAfterRefresh by remember { mutableStateOf(false) }
    // The loading status draws its own ring: a focus owner the viewer cannot see looks like a
    // lost focus, which is the very thing V3 is about.
    var loadingFocused by remember { mutableStateOf(false) }
    // The viewer moved the focus off the loading status themselves. The restore then stands down:
    // a download that ends later must not pull the focus back from a control the viewer chose.
    // A D-pad press on the status is the reliable signal. It arrives before the focus system
    // moves on, so the flag is already set when the answer comes back in the same few frames.
    // Not every press moves the focus, though: RIGHT and DOWN have no target next to the status.
    // Each press is counted, and one frame later the flag comes down again when the status still
    // holds the focus. The count also tells a newer press from an older one.
    var focusLeftLoading by remember { mutableStateOf(false) }
    var focusMovePresses by remember { mutableIntStateOf(0) }
    // True while the download the viewer started is on screen. The press and the download state
    // arrive in different frames, so this is what tells an answer from the state before the press.
    var downloadStarted by remember { mutableStateOf(false) }
    var focusGranted by remember { mutableStateOf(false) }
    // The state as the focus callback sees it. A loss that comes from the status leaving the tree
    // is not a move, and by then the answer is already in: the state is no longer Loading.
    val currentState by rememberUpdatedState(state)

    // How many list items come before the first group row. Both layouts have exactly two: at 1x the
    // filter field and the Alla grupper/Favoriter item, with the larger text sizes the controls item
    // and the channel keys/filter/Alla grupper/Favoriter item. Scrolling to `index + 2` puts the
    // named group at the top of the rail, so the row that then takes the focus sits on the top edge
    // and not one row above it. `index + 3` (12.9.3) stopped one row short at 1x and left the
    // focused star clipped outside the rail.
    val groupRowOffset = 2

    // Opening a saved group from Favoriter arrives with the group already selected: scroll the
    // group column to it and put focus there. Otherwise the first channel row owns the focus.
    LaunchedEffect(state, ordered, focusRestore.key, uiState.category) {
        if (state !is Loadable.Ready || ordered.isEmpty() || focusRestore.key != null) {
            return@LaunchedEffect
        }
        val index = uiState.category?.let { orderedGroupNames.indexOf(it) } ?: -1
        if (index >= 0) {
            groupListState.scrollToItem(index + groupRowOffset)
            if (!focusGranted) focusGranted = selectedGroupFocus.requestFocusWhenReady()
        } else if (!focusGranted) {
            focusGranted = firstChannelFocus.requestFocusWhenReady()
        }
    }

    // LEFT from any channel row hands the remote back to the group column. The target is the
    // selected group row (or Alla grupper when no group is selected); the list is scrolled to it
    // first, because a row outside the viewport is not composed and cannot take the focus. The
    // request is retried for a few frames, so a focus that arrives while the list is still
    // scrolling is not lost.
    var groupFocusRequest by remember { mutableIntStateOf(0) }
    LaunchedEffect(groupFocusRequest) {
        if (groupFocusRequest == 0) return@LaunchedEffect
        val index = uiState.category?.let { orderedGroupNames.indexOf(it) } ?: -1
        groupListState.scrollToItem(if (index >= 0) index + groupRowOffset else 1)
        val target = if (index >= 0) selectedGroupFocus else allGroupsFocus
        target.requestFocusWhenReady()
    }

    fun select(channel: Channel) {
        selectedId = channel.id
        focusedChannelId = channel.id
        focusedProgramme = null
        onPlay(channel, ordered)
    }

    /**
     * Next/previous channel in the list the viewer is looking at, wrapping at the ends.
     *
     * The step is taken in [ordered] - filters and sort applied - never in the whole catalog: a
     * zap must land on a channel that is on screen, and a channel hidden by a filter must not be
     * played by a channel key. When the current channel is not in the filtered list (the filter
     * was just changed) the zap starts on the first visible one, so no stale position survives.
     */
    fun zap(delta: Int) {
        if (ordered.isEmpty()) return
        val index = ordered.indexOfFirst { it.id == active?.id }
        val next = if (index < 0) {
            ordered.first()
        } else {
            ordered[(index + delta + ordered.size) % ordered.size]
        }
        select(next)
    }

    // A lazy row's star can outlive the composition that created its click handler, so the
    // toggle reads the current filter state instead of a value captured when the row was built.
    val latestUiState by rememberUpdatedState(uiState)
    val latestFavorites by rememberUpdatedState(favorites)
    val favoriteFilterFocus = remember { FocusRequester() }

    /**
     * Toggles a favourite and keeps the focus somewhere useful.
     *
     * In the favourites-only list an un-starred channel row disappears together with the focused
     * star. The focus therefore moves to the favourites control before the list is rebuilt; left
     * alone it would be restored outside the grid and the remote would appear stuck.
     */
    fun toggleFavorite(key: String) {
        val leavingList = latestFavorites.contains(key) &&
            latestUiState.onlyFavorites &&
            key.startsWith("live:")
        if (leavingList) {
            focusedChannelId = null
            focusedProgramme = null
            runCatching { favoriteFilterFocus.requestFocus() }
        }
        onToggleFavorite(key)
    }

    // Typing in the search box owns the page keys: PageUp/PageDown are text navigation the moment
    // the field has the focus, and a channel change behind the keyboard would lose the search. The
    // dedicated channel keys are not text input and keep zapping.
    var searchFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            // The remote's channel keys zap in the order on screen (filters and sort applied),
            // so a viewer never has to reach a button to change channel and never lands on a
            // channel the filter hid.
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.ChannelUp -> {
                        zap(-1)
                        true
                    }
                    Key.ChannelDown -> {
                        zap(1)
                        true
                    }
                    Key.PageUp -> if (searchFocused) {
                        false
                    } else {
                        zap(-1)
                        true
                    }
                    Key.PageDown -> if (searchFocused) {
                        false
                    } else {
                        zap(1)
                        true
                    }
                    else -> false
                }
            }
            .testTag("live_pane"),
    ) {
        // The section names itself. The rail is icons only while the content has the focus and the
        // channel column opens with a count, so "Live TV" was nowhere on screen (12.1). The header
        // carries no actions: every control stays in the column below.
        PageHeader(
            title = stringResource(R.string.nav_live),
            modifier = Modifier.testTag("live_header"),
        )

        Spacer(modifier = Modifier.height(Space.sm))

        // V3: a download replaces the whole column, so the button the viewer pressed is gone while
        // it runs. The loading status holds the focus, and the focus goes back to Update now (or
        // to Try again after a failure) when the answer is on screen. Nothing here runs unless the
        // viewer started the update, and nothing here runs once the viewer has moved the focus
        // away: one restore per download, never a pull back from a control the viewer chose.
        // `refocusAfterRefresh` is read here but is not a key: clearing it would restart this
        // effect and cancel the focus request that is still waiting for a frame.
        LaunchedEffect(state, refresh.busy) {
            if (!refocusAfterRefresh) return@LaunchedEffect
            // The answer can arrive a few frames after the press: the state is still the old one
            // when the flag goes up. Only a download that has started counts, and the hand-over
            // waits until it has ended.
            if (refresh.busy || state is Loadable.Loading) {
                downloadStarted = true
                if (state is Loadable.Loading && !focusLeftLoading) {
                    loadingFocus.requestFocusWhenReady()
                }
                return@LaunchedEffect
            }
            if (!downloadStarted) return@LaunchedEffect
            downloadStarted = false
            // The viewer moved the focus away: the control they chose keeps it.
            if (!focusLeftLoading) {
                when (state) {
                    is Loadable.Ready -> refreshFocus.requestFocusWhenReady()
                    is Loadable.Failed -> retryFocus.requestFocusWhenReady()
                    else -> Unit
                }
            }
            refocusAfterRefresh = false
        }

        // The key arrives before the focus system moves, so the flag goes up at once and the
        // answer that ends the download is never misread. One frame later Compose has either
        // moved the focus or kept it on the status: a status that still holds the focus means
        // nothing moved, and the flag comes down again so the hand-over stays on. A counter
        // decides which press the check belongs to, so a check left over from an earlier press
        // can never clear the flag of a later move or of a new download.
        LaunchedEffect(focusMovePresses) {
            if (focusMovePresses == 0) return@LaunchedEffect
            val press = focusMovePresses
            withFrameNanos { }
            if (press != focusMovePresses) return@LaunchedEffect
            if (loadingFocused) focusLeftLoading = false
        }

        when (state) {
            Loadable.Loading -> LoadingPane(
                message = stringResource(R.string.live_loading),
                modifier = Modifier
                    .weight(1f)
                    .testTag("live_loading")
                    // A focus stop of its own while a download runs: the status text is the
                    // semantics, so the remote has a named place to stay instead of Home.
                    .then(
                        if (refocusAfterRefresh) {
                            Modifier
                                .focusRequester(loadingFocus)
                                .onFocusChanged {
                                    // A loss only counts when the status had the focus: the first
                                    // callback comes when it enters the tree without it.
                                    val hadFocus = loadingFocused
                                    loadingFocused = it.isFocused
                                    // Back on the status: the viewer wants it again, so the
                                    // hand-over at the end of the download is on again too.
                                    if (it.isFocused) {
                                        focusLeftLoading = false
                                    } else if (hadFocus && currentState is Loadable.Loading) {
                                        // A real loss while the download runs. The focus system
                                        // can take a few hundred milliseconds to find the next
                                        // node, so this is the signal that catches a move the
                                        // one-frame check was too early to see.
                                        focusLeftLoading = true
                                    }
                                }
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key.isDpadDirection()) {
                                        focusLeftLoading = true
                                        focusMovePresses++
                                    }
                                    false
                                }
                                .focusable()
                        } else {
                            Modifier
                        },
                    )
                    .border(
                        width = if (loadingFocused) 2.dp else 0.dp,
                        color = if (loadingFocused) Accent else Color.Transparent,
                        shape = RoundedCornerShape(Radius.lg),
                    ),
            )

            is Loadable.Failed -> ErrorPane(
                title = stringResource(R.string.live_error),
                message = state.message.text(),
                hint = stringResource(R.string.catalog_error_hint),
                onRetry = {
                    refocusAfterRefresh = true
                    focusLeftLoading = false
                    onRetry()
                },
                retryFocus = retryFocus,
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
                        categories = orderedGroupNames,
                        providerOrder = categoryFilter.matches,
                        categoryQuery = categoryFilter.query,
                        onCategoryQueryChange = categoryFilter.onQueryChange,
                        uiState = uiState,
                        onUiStateChange = onUiStateChange,
                        onSearchFocusChange = { searchFocused = it },
                        favorites = favorites,
                        onToggleFavorite = ::toggleFavorite,
                        allGroupsFocus = allGroupsFocus,
                        favoriteFilterFocus = favoriteFilterFocus,
                        searchFocus = searchFocus,
                        contentFocus = contentFocus,
                        filterFocus = filterFocus,
                        refreshFocus = refreshFocus,
                        onRefreshRequested = {
                            refocusAfterRefresh = true
                            focusLeftLoading = false
                            refresh.onRefresh()
                        },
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

                    Spacer(modifier = Modifier.width(Space.lg))

                    // The end padding keeps the header's channel name and the timeline's last
                    // column off the screen edge instead of clipping them flush against it.
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(end = Space.md),
                    ) {
                        if (showInfo) {
                            LiveChannelHeader(
                                channel = active,
                                number = active?.let { numbers[it.id] },
                                programme = programme,
                                next = activeMini?.next,
                                favorite = active != null && favorites.contains("live:${active.id}"),
                                nowMillis = nowMillis,
                                onToggleFavorite = {
                                    active?.let { toggleFavorite("live:${it.id}") }
                                },
                                starFocus = headerStarFocus,
                                upFocus = searchFocus,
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
                                onToggleFavorite = ::toggleFavorite,
                                focusRestoreKey = focusRestore.key,
                                firstChannelFocus = firstChannelFocus,
                                contentFocus = contentFocus,
                                onBackToGroups = { groupFocusRequest++ },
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
    /**
     * The same groups in the provider's own order, without the favourites-first reordering. It is
     * only used to work out which group follows the one a viewer just starred; the rail keeps
     * showing [categories].
     */
    providerOrder: List<String>,
    categoryQuery: String,
    onCategoryQueryChange: (String) -> Unit,
    uiState: CatalogUiState,
    onUiStateChange: (CatalogUiState) -> Unit,
    onSearchFocusChange: (Boolean) -> Unit,
    favorites: FavoriteKeys,
    onToggleFavorite: (String) -> Unit,
    allGroupsFocus: FocusRequester,
    favoriteFilterFocus: FocusRequester,
    /** The channel search field, so the header star can name it as its UP neighbour. */
    searchFocus: FocusRequester,
    /** The channel list: what RIGHT from either filter field hands the remote to. */
    contentFocus: FocusRequester,
    /** The group filter's own focus stop, so the column can reach it with UP/DOWN. */
    filterFocus: FocusRequester,
    /** The Update now button, so the focus can come back to it after a download. */
    refreshFocus: FocusRequester,
    /** Starts the viewer's own update; the pane remembers to put the focus back afterwards. */
    onRefreshRequested: () -> Unit,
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
    // Toggling a star moves the row to the top of the list. Once the new order is composed the
    // focus is handed to a named row: the same star after an undo, the next unstarred group after
    // a save. It is never restored by position, because the positions are exactly what changed.
    // Two list items precede the groups in both layouts, so the named row lands on the top edge of
    // the rail and stays visible (see the matching offset in LivePane).
    val groupRowOffset = 2
    val starFocus = remember { FocusRequester() }
    val pillFocus = remember { FocusRequester() }
    // The group filter names its own neighbours: the remote must be able to walk into the field and
    // straight out of it again, without the keyboard taking the arrows.
    val channelDownFocus = remember { FocusRequester() }
    var pendingStarFocus by remember { mutableStateOf<String?>(null) }
    var pendingPillFocus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(favorites, categories, pendingStarFocus, pendingPillFocus) {
        val starName = pendingStarFocus
        val pillName = pendingPillFocus
        val name = starName ?: pillName ?: return@LaunchedEffect
        val index = categories.indexOf(name)
        if (index >= 0) {
            // Two list items precede the groups in both layouts: at 1x the filter field and the
            // Alla grupper/Favoriter item; with larger text the controls item and the channel
            // keys/filter/Alla grupper/Favoriter item.
            listState.scrollToItem(index + groupRowOffset)
            if (starName != null) {
                starFocus.requestFocusWhenReady()
            } else {
                pillFocus.requestFocusWhenReady()
            }
        }
        pendingStarFocus = null
        pendingPillFocus = null
    }

    val countText = buildString {
        append(stringResource(R.string.live_count, visibleCount, channels.size))
        fetchedAt?.let { fetched ->
            append(" · ")
            append(stringResource(R.string.catalog_fetched_at, formatFetchedAt(fetched)))
        }
    }

    // At 1x the controls sit above the list and only the group rows scroll, which is the shape
    // phases 12.9.1-12.9.3 approved. At 1,5x/2x the controls alone are taller than the column (they
    // measured about 400 dp of 540 dp at 1,5x), so the list under them got a sliver: the filter was
    // cut at its lower edge and Alla grupper/Favoriter sat below the screen. The whole column then
    // scrolls as one list. The D-pad scrolls it, the focus ring follows the focused row, and the
    // channel buttons share an item with the filter, so UP from the field always has a neighbour.
    val largeText = isLargeText()

    val toggleGroupStar: (String, String) -> Unit = { category, key ->
        pendingStarFocus = focusAfterGroupStar(
            providerOrder = providerOrder,
            scope = GroupScope.LIVE,
            name = category,
            starred = favorites.contains(key),
            favorites = favorites.asSet(),
        )
        onToggleFavorite(key)
    }
    val saveGroup: (String, String) -> Unit = { category, key ->
        pendingPillFocus = category
        onToggleFavorite(key)
    }

    Column(modifier = Modifier.width(LIVE_GROUP_COLUMN).fillMaxHeight()) {
        if (largeText) {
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
                    GroupColumnControls(
                        countText = countText,
                        query = uiState.query,
                        onQueryChange = { onUiStateChange(uiState.copy(query = it)) },
                        onSearchFocusChange = onSearchFocusChange,
                        sort = sort,
                        onSortChange = onSortChange,
                        refresh = refresh,
                        showInfo = showInfo,
                        onToggleInfo = onToggleInfo,
                        onOpenGuide = onOpenGuide,
                        searchFocus = searchFocus,
                        contentFocus = contentFocus,
                        refreshFocus = refreshFocus,
                        onRefreshRequested = onRefreshRequested,
                        stacked = true,
                    )
                }
                // The channel keys and the group filter are one item on purpose: the field names
                // the down button as its UP neighbour, and a neighbour in a separate lazy item
                // could be disposed while the field has the focus.
                item {
                    Column {
                        ChannelStepper(
                            onPrevious = onPrevious,
                            onNext = onNext,
                            channelDownFocus = channelDownFocus,
                            stacked = true,
                        )
                        GroupColumnDivider()
                        GroupFilterField(
                            value = categoryQuery,
                            onValueChange = onCategoryQueryChange,
                            upFocus = channelDownFocus,
                            downFocus = allGroupsFocus,
                            rightFocus = contentFocus,
                            focusRequester = filterFocus,
                        )
                        // Alla grupper and Favoriter share this item with the field: a lazy item
                        // below the viewport is not composed, and a neighbour that is not composed
                        // cannot take the focus, so DOWN from the field would have nowhere to go.
                        AllGroupsAndFavorites(
                            uiState = uiState,
                            favorites = favorites,
                            onUiStateChange = onUiStateChange,
                            allGroupsFocus = allGroupsFocus,
                            favoriteFilterFocus = favoriteFilterFocus,
                            contentFocus = contentFocus,
                        )
                    }
                }
                groupRows(
                    categories = categories,
                    favorites = favorites,
                    uiState = uiState,
                    onUiStateChange = onUiStateChange,
                    selectedGroupFocus = selectedGroupFocus,
                    starFocus = starFocus,
                    pillFocus = pillFocus,
                    pendingStarFocus = pendingStarFocus,
                    pendingPillFocus = pendingPillFocus,
                    onStar = toggleGroupStar,
                    onPill = saveGroup,
                )
            }
        } else {
            GroupColumnControls(
                countText = countText,
                query = uiState.query,
                onQueryChange = { onUiStateChange(uiState.copy(query = it)) },
                onSearchFocusChange = onSearchFocusChange,
                sort = sort,
                onSortChange = onSortChange,
                refresh = refresh,
                showInfo = showInfo,
                onToggleInfo = onToggleInfo,
                onOpenGuide = onOpenGuide,
                searchFocus = searchFocus,
                contentFocus = contentFocus,
                refreshFocus = refreshFocus,
                onRefreshRequested = onRefreshRequested,
                stacked = false,
            )
            ChannelStepper(
                onPrevious = onPrevious,
                onNext = onNext,
                channelDownFocus = channelDownFocus,
                stacked = false,
            )
            GroupColumnDivider()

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
                    GroupFilterField(
                        value = categoryQuery,
                        onValueChange = onCategoryQueryChange,
                        upFocus = channelDownFocus,
                        downFocus = allGroupsFocus,
                        rightFocus = contentFocus,
                        focusRequester = filterFocus,
                    )
                }
                item {
                    AllGroupsAndFavorites(
                        uiState = uiState,
                        favorites = favorites,
                        onUiStateChange = onUiStateChange,
                        allGroupsFocus = allGroupsFocus,
                        favoriteFilterFocus = favoriteFilterFocus,
                        contentFocus = contentFocus,
                    )
                }
                groupRows(
                    categories = categories,
                    favorites = favorites,
                    uiState = uiState,
                    onUiStateChange = onUiStateChange,
                    selectedGroupFocus = selectedGroupFocus,
                    starFocus = starFocus,
                    pillFocus = pillFocus,
                    pendingStarFocus = pendingStarFocus,
                    pendingPillFocus = pendingPillFocus,
                    onStar = toggleGroupStar,
                    onPill = saveGroup,
                )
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
    /** Focus stop of the star itself. */
    starFocus: FocusRequester,
    /**
     * The channel search field. UP from the star goes back into the column: the star is the top of
     * the pane, so a geometric UP found nothing and the remote stopped dead in the corner.
     */
    upFocus: FocusRequester,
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
                // 26 % of the row left the programme title about 155 dp, so "Nordisk dokumentar"
                // was cut to "Nordisk dokumen…". 22 % plus the narrower name column below gives
                // the title room for two full lines.
                .fillMaxWidth(0.22f)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(Radius.md))
                .background(SurfaceDark)
                .border(1.dp, PanelEdge, RoundedCornerShape(Radius.md)),
            contentAlignment = Alignment.Center,
        ) {
            // 26 dp of padding left the artwork box 58x10 dp for a 16:9 preview, so a 480x180
            // provider logo was drawn as a thumb-sized smudge. 10 dp lets the logo fill the box
            // the way a receiver's preview does.
            ChannelLogo(
                logoUrl = channel.logoUrl,
                name = channel.name,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (programme == null) {
                Text(
                    text = stringResource(R.string.live_no_epg),
                    style = Type.headline.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("live_info_no_epg"),
                )
            } else {
                // What is on right now is the headline of this whole screen, with a "running" badge
                // so the state of the programme is readable from the sofa.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.sm),
                ) {
                    if (liveNow) {
                        StatusBadge(text = stringResource(R.string.live_on_air), color = Accent)
                    }
                    Text(
                        text = programme.title,
                        style = Type.headline.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.md),
                ) {
                    Text(
                        text = stringResource(
                            R.string.live_time_range,
                            formatTime(programme.startMillis),
                            formatTime(programme.endMillis),
                        ),
                        style = Type.body.copy(color = TextSecondary, fontWeight = FontWeight.Medium),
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
                            height = 5,
                            modifier = Modifier.weight(1f),
                        )
                        remainingMinutes?.let { minutes ->
                            Text(
                                text = stringResource(R.string.live_minutes_left, minutes),
                                style = Type.numeric.copy(color = TextSecondary),
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (programme.description.isNotBlank()) {
                    Text(
                        text = programme.description,
                        style = Type.body.copy(fontSize = 13.sp, color = TextMuted),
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
                    style = Type.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // A fixed range instead of a percentage: 26 % of a 960 dp screen left the channel name
        // about 100 dp, which clipped "NORDSK 1" at the screen edge. The cap follows the text
        // scale: at 1,5x/2x a 116 dp column wrapped the name into a second line pressed against
        // the right edge and cut the last word, so the column grows with the text and the name
        // keeps its two lines inside the row.
        val nameColumnMax = liveNameColumnMax(LocalDensity.current.fontScale)
        Column(
            modifier = Modifier
                .widthIn(min = 96.dp, max = nameColumnMax)
                .testTag("live_info_name_column"),
            horizontalAlignment = Alignment.End,
        ) {
            var favoriteFocused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .testTag("live_info_favorite")
                    .focusRequester(starFocus)
                    .focusProperties { up = upFocus }
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (favorite) Accent.copy(alpha = 0.14f) else Glass)
                    .border(1.dp, if (favorite) Accent.copy(alpha = 0.6f) else GlassEdge, CircleShape)
                    // A D-pad stop of its own: the remote must be able to favourite a channel, and
                    // OK here toggles the star without starting the channel.
                    .onFocusChanged { favoriteFocused = it.isFocused }
                    .border(
                        width = if (favoriteFocused) 2.dp else 0.dp,
                        color = if (favoriteFocused) TextPrimary else Color.Transparent,
                        shape = CircleShape,
                    )
                    // clickable is focusable, so OK/Enter toggles the star like any other button.
                    .clickable(onClick = onToggleFavorite)
                    .semantics { contentDescription = favoriteDescription },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (favorite) "★" else "☆",
                    style = Type.headline.copy(fontSize = 20.sp),
                    color = if (favorite) Accent else TextPrimary,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = channel.name,
                style = Type.section.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("live_info_name"),
            )
            Text(
                text = number?.let { stringResource(R.string.live_channel_number, it) }
                    ?: channel.groupTitle,
                style = Type.numeric,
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
    favorites: FavoriteKeys,
    nowMillis: Long,
    activeChannelId: String?,
    selectedId: String?,
    onFocusChannel: (Channel) -> Unit,
    onFocusProgramme: (Channel, GuideProgramme) -> Unit,
    onPlay: (Channel) -> Unit,
    onToggleFavorite: (String) -> Unit,
    focusRestoreKey: String?,
    firstChannelFocus: FocusRequester,
    /** The first row's content stop: where RIGHT from the filter fields lands. */
    contentFocus: FocusRequester,
    /** LEFT off any channel row: scroll the group column to the selected group and focus it. */
    onBackToGroups: () -> Unit,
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(LIVE_ROW_HEIGHT * LocalDensity.current.fontScale.coerceIn(1f, 2f)),
                ) {
                    LiveChannelCell(
                        channel = row.first,
                        number = numbers[row.first.id],
                        favorite = favorites.contains("live:${row.first.id}"),
                        active = activeChannelId == row.first.id,
                        onFocus = { onFocusChannel(row.first) },
                        onPlay = { onPlay(row.first) },
                        onToggleFavorite = { onToggleFavorite("live:${row.first.id}") },
                        modifier = Modifier.width(labelWidth).fillMaxHeight(),
                        contentFocusModifier = if (index == 0) {
                            Modifier.focusRequester(contentFocus)
                        } else {
                            Modifier
                        },
                        onLeft = onBackToGroups,
                        focusModifier = Modifier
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
                            .background(SurfaceDark.copy(alpha = 0.45f), RoundedCornerShape(Radius.xs)),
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
        val nowDotPx = nowOffsetPx - with(density) { 4.dp.toPx() }

        LaunchedEffect(window.startMillis, viewportPx, focusRestoreKey) {
            // "Now" opens near the left edge, but never *inside* a running programme: that pushed
            // the block's title off the left edge and every channel showed "Nordis…". Anchoring
            // on the start of the running programme keeps the whole block readable and still puts
            // the now line well inside the strip.
            val nowAligned = nowOffsetPx - viewportPx * NOW_VIEWPORT_FRACTION
            // The earliest running start, so no channel's current title begins left of the strip.
            val runningStartPx = rows.mapNotNull { row ->
                row.second.firstOrNull { it.isLiveAt(nowMillis) }?.startMillis
            }.minOrNull()?.let { ((it - window.startMillis) / 60_000f) * perMinutePx }
            scrollPx = min(nowAligned, runningStartPx ?: nowAligned).coerceIn(0f, maxScroll)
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f)),
            ) {
                Text(
                    text = "${formatLiveDate(nowMillis)} ${formatTime(nowMillis)}",
                    style = Type.eyebrow,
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
                                style = Type.numeric.copy(color = TextSecondary),
                                modifier = Modifier
                                    .offset { IntOffset(xPx.roundToInt(), 0) }
                                    .padding(start = Space.xs),
                            )
                            slot += LIVE_RULER_STEP_MILLIS
                        }
                        // The "now" marker lives on the ruler only. Drawing it in every channel
                        // row put one dot per row on the same x, which read as a dotted line
                        // instead of a single time marker.
                        if (nowOffsetPx in 0f..totalPx) {
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(nowOffsetPx.roundToInt(), 0) }
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(Accent),
                            )
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(nowDotPx.roundToInt(), 0) }
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Accent),
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Divider),
            )
            Spacer(modifier = Modifier.height(Space.xs))

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                itemsIndexed(rows, key = { _, row -> row.first.id }) { index, row ->
                    val channel = row.first
                    val programmes = row.second
                    Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(LIVE_ROW_HEIGHT * LocalDensity.current.fontScale.coerceIn(1f, 2f)),
                ) {
                        LiveChannelCell(
                            channel = channel,
                            number = numbers[channel.id],
                            favorite = favorites.contains("live:${channel.id}"),
                            active = activeChannelId == channel.id || selectedId == channel.id,
                            onFocus = { onFocusChannel(channel) },
                            onPlay = { onPlay(channel) },
                            onToggleFavorite = { onToggleFavorite("live:${channel.id}") },
                            modifier = Modifier.width(labelWidth).fillMaxHeight(),
                            contentFocusModifier = if (index == 0) {
                                Modifier.focusRequester(contentFocus)
                            } else {
                                Modifier
                            },
                            onLeft = onBackToGroups,
                            focusModifier = Modifier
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
                                .background(SurfaceDark.copy(alpha = 0.45f), RoundedCornerShape(Radius.xs)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(-scrollPx.roundToInt(), 0) }
                                    .width(with(density) { totalPx.toDp() })
                                    .fillMaxHeight(),
                            ) {
                                // Only the thin marker here: the dot sits on the ruler, so seven
                                // rows do not turn it into a dotted line.
                                if (nowOffsetPx in 0f..totalPx) {
                                    Box(
                                        modifier = Modifier
                                            .offset { IntOffset(nowOffsetPx.roundToInt(), 0) }
                                            .width(2.dp)
                                            .fillMaxHeight()
                                            .background(Accent.copy(alpha = 0.75f)),
                                    )
                                }
                                // Only the blocks that can be seen (plus a viewport of slack for
                                // the focus scroll) are composed. A day of half-hour blocks for
                                // every visible row was ~430 composables before this; the rest of
                                // the day only exists as data until the strip is scrolled to it.
                                val slackPx = perMinutePx * 15f
                                val fromPx = scrollPx - slackPx
                                val toPx = scrollPx + viewportPx + slackPx
                                programmes
                                    .filter { entry ->
                                        ((entry.endMillis - window.startMillis) / 60_000f) *
                                            perMinutePx >= fromPx &&
                                            ((entry.startMillis - window.startMillis) / 60_000f) *
                                            perMinutePx <= toPx
                                    }
                                    .forEach { entry ->
                                    val start = max(entry.startMillis, window.startMillis)
                                    val end = min(entry.endMillis, window.endMillis)
                                    if (end <= start) return@forEach
                                    val startPx = ((start - window.startMillis) / 60_000f) * perMinutePx
                                    val widthPx = (((end - start) / 60_000f) * perMinutePx) - 2f
                                    LiveProgrammeBlock(
                                        title = entry.title,
                                        isNow = entry.isLiveAt(nowMillis),
                                        progress = if (entry.isLiveAt(nowMillis)) {
                                            ((nowMillis - entry.startMillis).toFloat() /
                                                (entry.endMillis - entry.startMillis)
                                                    .coerceAtLeast(1L))
                                                .coerceIn(0f, 1f)
                                        } else {
                                            null
                                        },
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
    /** Tag and focus requester of the channel's own focus stop (the row is only a container). */
    focusModifier: Modifier = Modifier,
    /** Requester the filter fields aim RIGHT at: the first row of the list. */
    contentFocusModifier: Modifier = Modifier,
    /** LEFT goes back to the group column: the selected group row, or Alla grupper. */
    onLeft: (() -> Unit)? = null,
) {
    val favoriteDescription = stringResource(
        if (favorite) R.string.guide_favorite_remove_channel else R.string.guide_favorite_add_channel,
    )
    // The row is a container, not a focus stop: the channel area and the star are siblings, so
    // the remote can step right from the channel onto the star (a focus stop nested in the
    // focused row would never be reachable by a direction key).
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.sm))
            .background(if (active) SurfaceRaised.copy(alpha = 0.85f) else Color.Transparent)
            .border(
                1.dp,
                if (active) Accent.copy(alpha = 0.35f) else Color.Transparent,
                RoundedCornerShape(Radius.sm),
            )
            .padding(horizontal = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .onFocusChanged { if (it.isFocused) onFocus() }
                // A focusRequester only finds a focus target *inside* its own chain, so the
                // content hand-over has to sit before clickable (which is the row's focus stop).
                // The row's own tag and restore requester stay inside it, untouched.
                .then(contentFocusModifier)
                // LEFT is handled on every row, not only the first one: the remote must always
                // come back to the group column, even from a row that sits far down the list.
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        event.key == Key.DirectionLeft &&
                        onLeft != null
                    ) {
                        onLeft()
                        true
                    } else {
                        false
                    }
                }
                .clickable(onClick = onPlay)
                .then(focusModifier),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        Text(
            text = number?.toString().orEmpty(),
            style = Type.numeric.copy(
                fontWeight = FontWeight.Bold,
                color = if (active) Accent else TextMuted,
            ),
            modifier = Modifier.width(32.dp),
        )
        // A wider slot than 44x28 dp: a 480x180 provider logo is 8:3, so the row logo reads as a
        // mark instead of a two-pixel stripe.
        ChannelLogo(
            logoUrl = channel.logoUrl,
            name = channel.name,
            modifier = Modifier
                .width(52.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(Radius.xs))
                .background(SurfaceDark.copy(alpha = 0.35f)),
        )
        // Name over its group: two channels can share a name in a provider's catalog, and the
        // group is what tells them apart at a glance.
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = Type.cardTitle.copy(
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (active) Accent else TextPrimary,
                // The column is wide enough for the longest provider name on one line; two lines
                // let a longer one wrap instead of being cut to "Aurora N…".
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = channel.groupTitle,
                style = Type.caption.copy(fontSize = 10.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        }
        var rowFavoriteFocused by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .testTag("live_fav_${channel.id}")
                .size(28.dp)
                .clip(CircleShape)
                .background(if (favorite) Accent.copy(alpha = 0.14f) else Color.Transparent)
                // A D-pad stop: reachable from the channel row, OK toggles the star and never
                // starts the channel (the tap target stays as it was).
                .onFocusChanged { rowFavoriteFocused = it.isFocused }
                .border(
                    width = if (rowFavoriteFocused) 2.dp else 0.dp,
                    color = if (rowFavoriteFocused) TextPrimary else Color.Transparent,
                    shape = CircleShape,
                )
                // clickable is focusable, so OK/Enter toggles the star like any other button.
                .clickable(onClick = onToggleFavorite)
                .semantics { contentDescription = favoriteDescription },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (favorite) "★" else "☆",
                style = Type.caption.copy(fontSize = 13.sp),
                color = if (favorite) Accent else TextMuted,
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
    progress: Float? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Radius.xs)
    val background = when {
        focused -> Pill
        isNow -> Accent.copy(alpha = 0.18f)
        else -> SurfaceRaised.copy(alpha = 0.55f)
    }
    val contentColor = when {
        focused -> OnPill
        isNow -> Accent
        else -> TextPrimary
    }

    Column(
        modifier = modifier
            .padding(1.dp)
            .clip(shape)
            .background(background)
            .border(
                1.dp,
                if (isNow && !focused) Accent.copy(alpha = 0.45f) else Color.Transparent,
                shape,
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable(onClick = onClick)
            .padding(start = Space.sm, end = Space.sm, top = Space.xs, bottom = Space.xs),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            style = Type.buttonSmall.copy(
                fontSize = 12.sp,
                fontWeight = if (isNow) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // How far into the programme the viewer is; only the running one has a position.
        if (progress != null) {
            Spacer(modifier = Modifier.height(3.dp))
            ProgressTrack(progress = progress, height = 2)
        }
    }
}

private fun formatLiveDate(millis: Long): String =
    SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(millis))

/**
 * Width cap of the channel name column for a text scale.
 *
 * The column holds the favourite star and the channel name right-aligned. A fixed 116 dp wrapped
 * the name at 1,5x into a second line pressed against the right edge and cut the last word, so the
 * cap grows with the text and stops at twice the width.
 */
internal fun liveNameColumnMax(fontScale: Float): androidx.compose.ui.unit.Dp =
    116.dp * fontScale.coerceIn(1f, 2f)

/**
 * A channel label column wide enough for number, logo and a readable name: at 216 dp the four
 * parts needed more width than the column had, so the name got ~40 dp ("Aurora N…") and the
 * favourite star was drawn outside the cell. 248 dp holds number, 52 dp logo, two lines of name
 * and the star, and still leaves the strip about 242 dp.
 */
private val LIVE_CHANNEL_COLUMN = 248.dp
private val LIVE_ROW_HEIGHT = 56.dp

/** The row keeps 56 dp at 1x and grows with the text scale, so the two-line name never clips. */

/**
 * The group column shares the little width a 960 dp TV has, so it was narrowed from 258 dp.
 *
 * One scale for everything on the timeline: [LIVE_MINUTE_WIDTH] is the *only* place a duration
 * turns into pixels (blocks, half-hour ruler and the now line all derive from it through
 * `perMinutePx`). At 1.8 dp (3.6 px on a 2x TV) an hour is 108 dp = 216 px, so a two-hour
 * programme is 216 dp = 432 px -- narrower than the ~242 dp strip, which means a whole block is
 * always in view. The 24-hour window is 2592 dp = 5184 px of scrollable strip, and the half-hour
 * ruler marks land 54 dp apart.
 */
private val LIVE_GROUP_COLUMN = 208.dp
private val LIVE_MINUTE_WIDTH = 1.8.dp

/** Share of the timeline viewport that sits before "now" when the grid opens. */
private const val NOW_VIEWPORT_FRACTION = 0.12f
private const val LIVE_RULER_STEP_MILLIS = 30L * 60L * 1000L
/**
 * The controls above the group list: count, channel search, sort, refresh and the guide row.
 *
 * [stacked] gives every button the full column width. At 1,5x two buttons side by side left
 * "Channel up" as "Chann…", which hid what the button does; one button per row keeps both labels
 * whole and lets the column scroll instead of cutting them.
 */
@Composable
private fun GroupColumnControls(
    countText: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearchFocusChange: (Boolean) -> Unit,
    sort: CatalogSort<*>?,
    onSortChange: (ContentSort) -> Unit,
    refresh: CatalogRefresh,
    showInfo: Boolean,
    onToggleInfo: () -> Unit,
    onOpenGuide: () -> Unit,
    /** Focus stop of the channel search field, so the header star can come back to it. */
    searchFocus: FocusRequester,
    /** The channel list: RIGHT from the search field goes to the content, not to a button below. */
    contentFocus: FocusRequester,
    /** The Update now button's own focus stop. */
    refreshFocus: FocusRequester,
    /** Starts the viewer's update; the caller puts the focus back when the answer arrives. */
    onRefreshRequested: () -> Unit,
    stacked: Boolean,
) {
    Column {
        // The badge gets its own line so the count below it has the full column width: at 960 dp
        // the two on one line left the count ellipsised after four words.
        StatusBadge(text = stringResource(R.string.live_on_air), color = Accent)
        Spacer(modifier = Modifier.height(Space.xs))
        Text(
            text = countText,
            style = Type.numeric,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(Space.md))

        TvTextField(
            value = query,
            onValueChange = onQueryChange,
            label = stringResource(R.string.live_search_hint),
            showLabel = false,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(searchFocus)
                .testTag("live_search"),
            rightFocus = contentFocus,
            onFocusChange = onSearchFocusChange,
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
            // V3: the button used to be disabled while the download ran. `clickable(enabled =
            // false)` removes the node's focus target, so Compose invalidated the focus and took
            // the nearest one, which is Home in the rail, and the focus never came back. The
            // button now keeps the focus and only the action is held back, so the ring stays on
            // the control the viewer pressed and the same key retries after a failed download.
            TvButton(
                label = stringResource(
                    if (refresh.busy) R.string.updating else R.string.update_now,
                ),
                onClick = { if (!refresh.busy) onRefreshRequested() },
                compact = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(refreshFocus)
                    .testTag("live_refresh_catalog"),
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        ActionRow(
            stacked = stacked,
            first = { modifier ->
                TvButton(
                    label = stringResource(R.string.nav_guide),
                    onClick = onOpenGuide,
                    compact = true,
                    variant = ButtonVariant.PRIMARY,
                    modifier = modifier.testTag("live_open_guide"),
                )
            },
            second = { modifier ->
                TvButton(
                    label = stringResource(
                        if (showInfo) R.string.live_hide_info else R.string.live_show_info,
                    ),
                    onClick = onToggleInfo,
                    compact = true,
                    modifier = modifier.testTag("live_toggle_info"),
                )
            },
        )
        Spacer(modifier = Modifier.height(6.dp))
    }
}

/** The two channel keys under the guide row; the down key is the group filter's UP neighbour. */
@Composable
private fun ChannelStepper(
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    channelDownFocus: FocusRequester,
    stacked: Boolean,
) {
    ActionRow(
        stacked = stacked,
        first = { modifier ->
            TvButton(
                label = stringResource(R.string.live_channel_up),
                onClick = onPrevious,
                compact = true,
                variant = ButtonVariant.GHOST,
                modifier = modifier.testTag("live_info_prev"),
            )
        },
        second = { modifier ->
            TvButton(
                label = stringResource(R.string.live_channel_down),
                onClick = onNext,
                compact = true,
                variant = ButtonVariant.GHOST,
                modifier = modifier
                    .focusRequester(channelDownFocus)
                    .testTag("live_info_next"),
            )
        },
    )
}

/**
 * Two actions, side by side or one under the other. [stacked] is for the larger text sizes, where
 * half a 208 dp column is too narrow for a two-word label.
 */
@Composable
private fun ActionRow(
    stacked: Boolean,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    if (stacked) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

/** Hairline between the controls and the group list. */
@Composable
private fun GroupColumnDivider() {
    Spacer(modifier = Modifier.height(Space.md))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Divider),
    )
    Spacer(modifier = Modifier.height(Space.sm))
}

/**
 * The group filter field. UP returns to the channel buttons and DOWN goes on to the first row, so
 * the field is a stop on the way and never the end of it.
 */
@Composable
private fun GroupFilterField(
    value: String,
    onValueChange: (String) -> Unit,
    upFocus: FocusRequester,
    downFocus: FocusRequester,
    /** The channel list: RIGHT off the filter goes to the content, not to a button below it. */
    rightFocus: FocusRequester,
    /** The field's own focus stop, so the first channel row can come back here with LEFT. */
    focusRequester: FocusRequester,
) {
    TvTextField(
        value = value,
        onValueChange = onValueChange,
        label = stringResource(R.string.catalog_filter_groups),
        showLabel = false,
        upFocus = upFocus,
        downFocus = downFocus,
        rightFocus = rightFocus,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .focusRequester(focusRequester)
            .testTag("live_category_filter"),
    )
}

/** Alla grupper and Favoriter: the two rows that sit between the filter and the groups. */
@Composable
private fun AllGroupsAndFavorites(
    uiState: CatalogUiState,
    favorites: FavoriteKeys,
    onUiStateChange: (CatalogUiState) -> Unit,
    allGroupsFocus: FocusRequester,
    favoriteFilterFocus: FocusRequester,
    /** RIGHT goes into the channel list: the row itself carries no star to step onto. */
    contentFocus: FocusRequester,
) {
    Column {
        CategoryRow(
            label = stringResource(R.string.live_all_groups),
            selected = uiState.category == null,
            starred = false,
            onClick = { onUiStateChange(uiState.copy(category = null)) },
            modifier = Modifier
                .focusRequester(allGroupsFocus)
                .focusProperties { right = contentFocus }
                .testTag("live_category_all"),
        )
        CategoryRow(
            label = stringResource(R.string.nav_favorites),
            selected = uiState.onlyFavorites,
            starred = favorites.any { it.startsWith("live:") },
            onClick = {
                onUiStateChange(uiState.copy(onlyFavorites = !uiState.onlyFavorites))
            },
            modifier = Modifier
                .focusRequester(favoriteFilterFocus)
                .testTag("live_fav_filter"),
        )
    }
}

/**
 * Every group row, with its star and its save pill.
 *
 * The star is a sibling of its row, not a child: left/right on the remote moves between the group
 * and its favourite without selecting anything.
 */
private fun LazyListScope.groupRows(
    categories: List<String>,
    favorites: FavoriteKeys,
    uiState: CatalogUiState,
    onUiStateChange: (CatalogUiState) -> Unit,
    selectedGroupFocus: FocusRequester,
    starFocus: FocusRequester,
    pillFocus: FocusRequester,
    pendingStarFocus: String?,
    pendingPillFocus: String?,
    onStar: (category: String, key: String) -> Unit,
    onPill: (category: String, key: String) -> Unit,
) {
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryRow(
                    label = category,
                    selected = selectedGroup,
                    starred = false,
                    onClick = { onUiStateChange(uiState.copy(category = category)) },
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (selectedGroup) {
                                Modifier.focusRequester(selectedGroupFocus)
                            } else {
                                Modifier
                            },
                        )
                        .testTag("live_category_$category"),
                )
                if (groupKey != null) {
                    GroupFavoriteStar(
                        starred = favorites.contains(groupKey.key),
                        onClick = { onStar(category, groupKey.key) },
                        testTag = "live_group_star_$category",
                        focusRequester = starFocus.takeIf {
                            pendingStarFocus == category
                        },
                        modifier = Modifier.padding(end = 4.dp),
                    )
                }
            }
            if (selectedGroup && groupKey != null) {
                GroupSavePill(
                    saved = favorites.contains(groupKey.key),
                    onClick = { onPill(category, groupKey.key) },
                    testTag = "live_group_save",
                    modifier = Modifier
                        .padding(start = 10.dp, top = 4.dp, bottom = 6.dp)
                        .then(
                            if (pendingPillFocus == category) {
                                Modifier.focusRequester(pillFocus)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
    }
}

/** The four D-pad directions: a press of one of them takes the focus somewhere else. */
private fun Key.isDpadDirection(): Boolean =
    this == Key.DirectionUp ||
        this == Key.DirectionDown ||
        this == Key.DirectionLeft ||
        this == Key.DirectionRight
