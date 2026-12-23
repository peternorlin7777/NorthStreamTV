package com.northstream.tv.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.epg.GuideChannel
import com.northstream.tv.data.epg.GuideProgramme
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.epg.GuideWindow
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.FocusableTile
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
import com.northstream.tv.ui.theme.PanelEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.SurfaceElevated
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * TV guide.
 *
 * Primary view is a time-based grid (channels down the left column, programmes on a timeline with
 * the current time marked), fed by the provider's bulk XMLTV answer. Only channels that actually
 * have programmes appear, and every programme block carries its provider data — nothing is
 * invented.
 *
 * When the panel has no XMLTV guide (or it fails), the pane degrades to the previous per-channel
 * listing (`get_short_epg` / `get_simple_data_table`), which keeps working exactly as before.
 */
@Composable
fun GuidePane(
    live: Loadable<CatalogData<Channel>>,
    guide: Loadable<GuideResult>?,
    favorites: FavoriteKeys,
    onToggleFavorite: (String) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onRefreshGuide: () -> Unit,
    selectedChannel: Channel?,
    epg: Loadable<EpgData>?,
    onSelectChannel: (Channel) -> Unit,
    onRetryLive: () -> Unit,
    onRetryEpg: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var onlyFavorites by remember { mutableStateOf(false) }
    var selectedProgramme by remember { mutableStateOf<SelectedProgramme?>(null) }
    // Bumped when the programme card closes, so the grid puts the focus back on its block.
    var guideRestoreToken by remember { mutableIntStateOf(0) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Panning is purely local: the whole day is already cached, so moving the viewport never
    // triggers another XMLTV request and never reloads the grid.
    var panMinutes by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            nowMillis = System.currentTimeMillis()
        }
    }

    val liveChannels = live.valueOrNull()?.items.orEmpty()
    val guideResult = (guide as? Loadable.Ready)?.value
    val readyGuide = guideResult as? GuideResult.Ready
    val guideWindow = readyGuide?.let { GuideWindow(it.windowStartMillis, it.windowEndMillis) }
    // Where the grid's viewport actually starts, reported by the grid itself. The header, the span
    // line and the ruler then always describe the same interval.
    var viewportStartMillis by remember(guideWindow?.startMillis) { mutableStateOf<Long?>(null) }
    // Fallback target when the grid has no programme block to focus (empty or programme-less
    // guide): the favourites control in the header keeps the remote usable.
    val headerFocus = remember { FocusRequester() }
    // The retry action is the only way out of a failed guide. A DPAD search from the header row does
    // not reach into the state card, so the card's action is both the explicit `down` target of the
    // header controls and the initial focus once the failure is on screen.
    val guideRetryFocus = remember { FocusRequester() }
    val guideFailed = guideResult is GuideResult.Failed || guide is Loadable.Failed
    // Only while the guide has failed: DOWN from any header control belongs to the retry action.
    // With a working guide the header keeps its normal geometric navigation into the grid.
    val headerDownToRetry = Modifier.focusProperties {
        if (guideFailed) down = guideRetryFocus
    }
    val maxPanMinutes = guideWindow
        ?.let { ((it.durationMillis / 60_000L) - VISIBLE_SPAN_MINUTES).coerceAtLeast(0L) }
        ?: 0L

    LaunchedEffect(guideFailed) {
        if (guideFailed) guideRetryFocus.requestFocusWhenReady()
    }

    val statusLine = when (val current = guideResult) {
        is GuideResult.Ready ->
            // The fetched window is 24 hours long, so printing "01:30–01:30" said nothing: the
            // span line below already shows the hours the viewer is looking at.
            "${formatDate(current.windowStartMillis)} · " +
                stringResource(
                    R.string.guide_window_hours,
                    ((current.windowEndMillis - current.windowStartMillis) / 3_600_000L).toInt(),
                ) +
                if (current.truncated) stringResource(R.string.guide_partial) else ""
        is GuideResult.Empty -> stringResource(R.string.guide_status_unavailable)
        is GuideResult.Failed -> stringResource(R.string.guide_status_failed)
        null -> stringResource(R.string.guide_status_loading)
    }

    Column(modifier = modifier.fillMaxSize().testTag("guide_pane")) {
        PageHeader(
            title = stringResource(R.string.guide_title),
            subtitle = statusLine,
            actions = {
                TvButton(
                    label = stringResource(R.string.guide_pan_back),
                    onClick = { panMinutes = (panMinutes - PAN_STEP_MINUTES).coerceIn(0L, maxPanMinutes) },
                    variant = ButtonVariant.GHOST,
                    compact = true,
                    modifier = headerDownToRetry.testTag("guide_pan_back"),
                )
                TvButton(
                    label = stringResource(R.string.guide_pan_now),
                    onClick = { panMinutes = 0L },
                    variant = ButtonVariant.PRIMARY,
                    compact = true,
                    modifier = headerDownToRetry.testTag("guide_pan_now"),
                )
                TvButton(
                    label = stringResource(R.string.guide_pan_forward),
                    onClick = { panMinutes = (panMinutes + PAN_STEP_MINUTES).coerceIn(0L, maxPanMinutes) },
                    variant = ButtonVariant.GHOST,
                    compact = true,
                    modifier = headerDownToRetry.testTag("guide_pan_forward"),
                )
                TvButton(
                    label = stringResource(
                        if (onlyFavorites) R.string.guide_favorites_on else R.string.guide_favorites_off,
                    ),
                    onClick = { onlyFavorites = !onlyFavorites },
                    selected = onlyFavorites,
                    compact = true,
                    modifier = headerDownToRetry
                        .focusRequester(headerFocus)
                        .testTag("guide_filter_favorites"),
                )
                TvButton(
                    label = stringResource(R.string.refresh),
                    onClick = onRefreshGuide,
                    variant = ButtonVariant.GHOST,
                    compact = true,
                    modifier = headerDownToRetry.testTag("guide_refresh"),
                )
            },
        )

        guideWindow?.let { window ->
            val viewStart = viewportStartMillis
                ?: (window.startMillis + panMinutes * 60_000L)
            Text(
                text = stringResource(
                    R.string.guide_visible_span,
                    formatTime(viewStart),
                    formatTime(viewStart + VISIBLE_SPAN_MINUTES * 60_000L),
                ),
                style = Type.numeric,
                modifier = Modifier
                    .padding(top = Space.xs)
                    .testTag("guide_visible_span"),
            )
        }

        Spacer(modifier = Modifier.height(Space.md))

        when (live) {
            Loadable.Loading -> LoadingPane(
                message = stringResource(R.string.guide_loading_channels),
                modifier = Modifier.weight(1f),
            )

            is Loadable.Failed -> ErrorPane(
                title = stringResource(R.string.guide_error_channels),
                message = live.message.text(),
                onRetry = onRetryLive,
                modifier = Modifier.weight(1f),
            )

            is Loadable.Ready -> when {
                liveChannels.isEmpty() -> EmptyPane(
                    message = stringResource(R.string.guide_empty_channels),
                    hint = stringResource(R.string.guide_empty_channels_hint),
                    modifier = Modifier.weight(1f),
                )

                guide == null || guide is Loadable.Loading -> LoadingPane(
                    message = stringResource(R.string.guide_loading_schedule),
                    modifier = Modifier.weight(1f),
                )

                guide is Loadable.Failed -> ErrorPane(
                    title = stringResource(R.string.guide_error_title),
                    message = guide.message.text(),
                    hint = stringResource(R.string.guide_error_hint),
                    onRetry = onRefreshGuide,
                    retryFocus = guideRetryFocus,
                    modifier = Modifier.weight(1f),
                )

                guideResult is GuideResult.Failed -> ErrorPane(
                    title = stringResource(R.string.guide_error_title),
                    message = guideResult.message.text(),
                    hint = stringResource(R.string.guide_error_hint_alt),
                    onRetry = onRefreshGuide,
                    retryFocus = guideRetryFocus,
                    modifier = Modifier.weight(1f),
                    testTag = "btn_guide_retry",
                )

                readyGuide is GuideResult.Ready -> {
                    val rows = if (onlyFavorites) {
                        readyGuide.channels.filter { favorites.contains("live:${it.channel.id}") }
                    } else {
                        readyGuide.channels
                    }
                    if (rows.isEmpty()) {
                        EmptyPane(
                            message = stringResource(R.string.guide_no_favorites),
                            hint = stringResource(R.string.guide_no_favorites_hint),
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        GuideGrid(
                            rows = rows,
                            window = GuideWindow(readyGuide.windowStartMillis, readyGuide.windowEndMillis),
                            favorites = favorites,
                            nowMillis = nowMillis,
                            panMinutes = panMinutes,
                            onViewportStartChange = { viewportStartMillis = it },
                            onToggleFavorite = onToggleFavorite,
                            onOpenProgramme = { channel, programme ->
                                selectedProgramme = SelectedProgramme(channel, programme)
                            },
                            restoreToken = guideRestoreToken,
                            filterKey = onlyFavorites,
                            emptyFocus = headerFocus,
                            modifier = Modifier.weight(1f),
                        )
                        if (readyGuide.channelsWithoutEpg > 0) {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.guide_channels_without_epg,
                                    readyGuide.channelsWithoutEpg,
                                    readyGuide.channelsWithoutEpg,
                                ),
                                style = Type.caption,
                                modifier = Modifier.padding(top = Space.xs),
                            )
                        }
                    }
                }

                else -> PerChannelGuide(
                    liveChannels = liveChannels,
                    message = (guideResult as? GuideResult.Empty)?.message?.text(),
                    favorites = favorites,
                    onToggleFavorite = onToggleFavorite,
                    selectedChannel = selectedChannel,
                    epg = epg,
                    onSelectChannel = onSelectChannel,
                    onRetryEpg = onRetryEpg,
                    modifier = Modifier.weight(1f),
                )
            }

            else -> Unit
        }
    }

    selectedProgramme?.let { selection ->
        ProgrammeDetails(
            selection = selection,
            nowMillis = nowMillis,
            favorite = favorites.contains("live:${selection.channel.id}"),
            onToggleFavorite = { onToggleFavorite("live:${selection.channel.id}") },
            onPlayChannel = {
                selectedProgramme = null
                onPlayChannel(selection.channel)
            },
            onDismiss = {
                selectedProgramme = null
                // Closing the card gives the focus back to the block that opened it: a dialog is
                // its own window, so the app window does not restore it by itself.
                guideRestoreToken++
            },
        )
    }
}

private data class SelectedProgramme(val channel: Channel, val programme: GuideProgramme)

@Composable
private fun GuideGrid(
    rows: List<GuideChannel>,
    window: GuideWindow,
    favorites: FavoriteKeys,
    nowMillis: Long,
    panMinutes: Long,
    onViewportStartChange: (Long) -> Unit = {},
    onToggleFavorite: (String) -> Unit,
    onOpenProgramme: (Channel, GuideProgramme) -> Unit,
    restoreToken: Int = 0,
    filterKey: Any? = null,
    emptyFocus: FocusRequester = FocusRequester(),
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val perMinutePx = with(density) { MINUTE_WIDTH.toPx() }
    val labelWidth = 200.dp
    val nowOffsetPx = ((nowMillis - window.startMillis) / 60_000f) * perMinutePx
    // Where the little "now" dot sits, kept outside the offset lambda so the strip stays cheap.
    val nowDotPx = nowOffsetPx - with(density) { 4.dp.toPx() }
    var scrollPx by remember(window.startMillis) { mutableFloatStateOf(0f) }
    // Scroll position snapped to 16 px: a programme label only has to be re-inset when the visible
    // edge of its block moved a noticeable amount, not on every scrolled pixel.
    val scrollBucketPx by remember { derivedStateOf { (scrollPx / 16f).toInt() * 16f } }
    val cellRestoreFocus = remember { FocusRequester() }
    var focusedCellId by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    var focusGranted by remember(window.startMillis) { mutableStateOf(false) }
    var gridHasFocus by remember { mutableStateOf(false) }

    // Every open and every return from the programme card needs a cell that actually exists in
    // the current rows: the viewer's last cell, else the programme running now on the first row,
    // else the first programme. Without such a target the focus request used to fail silently
    // and the guide kept no focus at all.
    val restoreTargetId = focusedCellId
        ?.takeIf { id -> rows.any { row -> row.programmes.any { it.id == id } } }
        ?: rows.asSequence()
            .mapNotNull { row ->
                row.programmes.firstOrNull { it.isLiveAt(nowMillis) } ?: row.programmes.firstOrNull()
            }
            .firstOrNull()
            ?.id

    suspend fun focusOn(programmeId: String?): Boolean {
        if (programmeId == null) return emptyFocus.requestFocusWhenReady()
        val index = rows.indexOfFirst { row -> row.programmes.any { it.id == programmeId } }
        if (index >= 0) listState.scrollToItem(index)
        return cellRestoreFocus.requestFocusWhenReady()
    }

    LaunchedEffect(restoreToken, restoreTargetId) {
        if (restoreToken > 0) focusOn(restoreTargetId)
    }

    // Opening the guide switches the section while the rail still owns the focus, and the grid
    // needs a frame or two to compose its rows. Keep asking for the target cell until the grid
    // actually holds the focus, so the guide never opens with the remote on the rail.
    LaunchedEffect(restoreTargetId, restoreToken) {
        repeat(30) {
            if (gridHasFocus) return@LaunchedEffect
            focusGranted = focusOn(restoreTargetId) || focusGranted
            delay(50)
        }
    }

    // A filter can hide the row that holds the focused cell. Move the focus to a visible cell
    // instead of letting it disappear with the row, and leave it alone when its cell survived.
    LaunchedEffect(filterKey) {
        if (!focusGranted) return@LaunchedEffect
        val stillVisible = focusedCellId != null &&
            rows.any { row -> row.programmes.any { it.id == focusedCellId } }
        if (!stillVisible) focusGranted = focusOn(restoreTargetId)
    }

    // Report the viewport in 15-minute steps so the span line can never disagree with the ruler,
    // without recomposing the grid on every scrolled pixel.
    LaunchedEffect(window.startMillis, perMinutePx) {
        snapshotFlow {
            val minutes = ((scrollPx / perMinutePx).toLong() / 15L) * 15L
            window.startMillis + minutes * 60_000L
        }
            .distinctUntilChanged()
            .collect(onViewportStartChange)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onFocusChanged { gridHasFocus = it.hasFocus },
    ) {
        val viewportPx = with(density) { (maxWidth - labelWidth).toPx() }
        val totalPx = ((window.durationMillis / 60_000f) * perMinutePx)
        val maxScroll = max(0f, totalPx - viewportPx)

        // Open the guide with "now" visible instead of at the start of the window. Panning moves
        // the viewport inside the already fetched day, so it costs no network and no reload.
        LaunchedEffect(window.startMillis, viewportPx, panMinutes) {
            val panPx = (panMinutes * perMinutePx)
            scrollPx = (if (panMinutes > 0L) panPx else nowOffsetPx - viewportPx / 3f)
                .coerceIn(0f, maxScroll)
            if (!focusGranted) focusGranted = focusOn(restoreTargetId)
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
            // Time ruler
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f)),
            ) {
                Text(
                    text = stringResource(R.string.guide_channel_column).uppercase(),
                    style = Type.eyebrow.copy(color = TextMuted),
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
                                style = Type.numeric,
                                modifier = Modifier
                                    .offset { IntOffset(xPx.roundToInt(), 0) }
                                    .padding(start = Space.xs),
                            )
                            slot += RULER_STEP_MILLIS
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
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(rows, key = { _, row -> row.channel.id }) { _, row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(ROW_HEIGHT * LocalDensity.current.fontScale.coerceIn(1f, 2f)),
                    ) {
                        GuideChannelLabel(
                            channel = row.channel,
                            programme = row.liveProgramme(nowMillis),
                            favorite = favorites.contains("live:${row.channel.id}"),
                            onToggleFavorite = { onToggleFavorite("live:${row.channel.id}") },
                            onPlay = { onOpenProgramme(row.channel, row.liveProgramme(nowMillis) ?: row.programmes.first()) },
                            modifier = Modifier.width(labelWidth),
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
                                if (nowOffsetPx in 0f..totalPx) {
                                    // A bright line plus a dot at the top: on a wall of programme blocks
                                    // the current time has to be findable from the sofa.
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
                                // Compose the visible part of the day only, with one viewport of
                                // slack so a focus scroll never lands on a block that was not
                                // built. The restore target is kept even if it is off screen.
                                val slackPx = perMinutePx * 15f
                                val fromPx = scrollPx - slackPx
                                val toPx = scrollPx + viewportPx + slackPx
                                row.programmes
                                    .filter { programme ->
                                        programme.id == restoreTargetId ||
                                            (((programme.endMillis - window.startMillis) / 60_000f) *
                                                perMinutePx >= fromPx &&
                                                ((programme.startMillis - window.startMillis) / 60_000f) *
                                                perMinutePx <= toPx)
                                    }
                                    .forEach { programme ->
                                    val start = max(programme.startMillis, window.startMillis)
                                    val end = min(programme.endMillis, window.endMillis)
                                    if (end <= start) return@forEach
                                    val startPx = ((start - window.startMillis) / 60_000f) * perMinutePx
                                    val widthPx = (((end - start) / 60_000f) * perMinutePx) - 3f
                                    val isNow = programme.isLiveAt(nowMillis)
                                    // A block that starts left of the viewport keeps its title
                                    // readable: the label is inset by the clipped part instead of
                                    // scrolling out of view with it.
                                    val clippedPx = (scrollBucketPx - startPx).coerceAtLeast(0f)
                                    val labelInset = with(density) { clippedPx.toDp() }
                                    val nowSuffix = if (isNow) {
                                        stringResource(R.string.guide_on_now_suffix)
                                    } else {
                                        ""
                                    }
                                    FocusableTile(
                                        onClick = { onOpenProgramme(row.channel, programme) },
                                        modifier = Modifier
                                            .offset { IntOffset(startPx.roundToInt(), 0) }
                                            .width(with(density) { widthPx.toDp() })
                                            .fillMaxHeight()
                                            .then(
                                                if (programme.id == restoreTargetId) {
                                                    Modifier.focusRequester(cellRestoreFocus)
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .testTag("guide_programme_${programme.id}")
                                            .semantics {
                                                contentDescription =
                                                    "${programme.title}, " +
                                                        "${formatTime(programme.startMillis)}–" +
                                                        formatTime(programme.endMillis) +
                                                        nowSuffix
                                            },
                                        selected = isNow,
                                        contentPadding = 8,
                                        onFocused = {
                                            focusedCellId = programme.id
                                            ensureVisible(startPx, widthPx)
                                        },
                                    ) {
                                        Text(
                                            text = programme.title,
                                            style = Type.buttonSmall.copy(
                                                fontWeight = if (isNow) FontWeight.SemiBold else FontWeight.Medium,
                                                color = TextPrimary,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(start = labelInset),
                                        )
                                        Text(
                                            text = "${formatTime(programme.startMillis)}–${formatTime(programme.endMillis)}" +
                                                if (isNow) stringResource(R.string.guide_on_air_suffix) else "",
                                            style = Type.numeric.copy(
                                                fontSize = 10.sp,
                                                color = if (isNow) Accent else TextMuted,
                                            ),
                                            maxLines = 1,
                                            modifier = Modifier.padding(start = labelInset),
                                        )
                                        if (isNow) {
                                            ProgressTrack(
                                                progress = ((nowMillis - programme.startMillis).toFloat() /
                                                    (programme.endMillis - programme.startMillis)
                                                        .coerceAtLeast(1L))
                                                    .coerceIn(0f, 1f),
                                                height = 2,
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
    }
}

@Composable
private fun GuideChannelLabel(
    channel: Channel,
    programme: GuideProgramme?,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxHeight()
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = Type.cardTitle,
                // The channel column is one line by design at 1x; the second line is what keeps the
                // name readable at 1,5x/2x, where one line cut it to "Svensk T…".
                maxLines = if (isLargeText()) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = programme?.title ?: channel.groupTitle,
                style = Type.caption.copy(fontSize = 10.sp),
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val favoriteDescription = stringResource(
            if (favorite) R.string.guide_favorite_remove_channel else R.string.guide_favorite_add_channel,
        )
        // Both row actions were 30 dp tap targets with no focus state, so the remote could sit on
        // one without the viewer being able to see where it was. They keep `clickable` (which is
        // what makes them reachable) and draw the ring themselves now.
        var favoriteFocused by remember { mutableStateOf(false) }
        var playFocused by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .testTag("guide_fav_${channel.id}")
                .size(30.dp)
                .clip(CircleShape)
                .background(
                    when {
                        favoriteFocused -> Pill
                        favorite -> Accent.copy(alpha = 0.14f)
                        else -> Glass
                    },
                )
                .border(
                    width = if (favoriteFocused) 2.dp else 1.dp,
                    color = when {
                        favoriteFocused -> Color.White
                        favorite -> Accent.copy(alpha = 0.6f)
                        else -> GlassEdge
                    },
                    shape = CircleShape,
                )
                .onFocusChanged { favoriteFocused = it.isFocused }
                .clickable(onClick = onToggleFavorite)
                .semantics {
                    contentDescription = favoriteDescription
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (favorite) "★" else "☆",
                style = Type.caption.copy(fontSize = 13.sp),
                color = when {
                    favoriteFocused -> OnPill
                    favorite -> Accent
                    else -> TextMuted
                },
            )
        }
        val playDescription = stringResource(R.string.guide_play_channel)
        Box(
            modifier = Modifier
                .testTag("guide_play_${channel.id}")
                .size(30.dp)
                .clip(CircleShape)
                .background(if (playFocused) Pill else Glass)
                .border(
                    width = if (playFocused) 2.dp else 1.dp,
                    color = if (playFocused) Color.White else GlassEdge,
                    shape = CircleShape,
                )
                .onFocusChanged { playFocused = it.isFocused }
                .clickable(onClick = onPlay)
                .semantics { contentDescription = playDescription },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "▶",
                style = Type.caption.copy(fontSize = 11.sp),
                color = if (playFocused) OnPill else Accent,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProgrammeDetails(
    selection: SelectedProgramme,
    nowMillis: Long,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPlayChannel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val programme = selection.programme
    Dialog(onDismissRequest = onDismiss) {
        BoxWithConstraints {
            Surface(
                shape = RoundedCornerShape(Radius.lg),
                colors = SurfaceDefaults.colors(
                    containerColor = SurfaceElevated,
                    contentColor = TextPrimary,
                ),
                modifier = Modifier
                    .width(620.dp)
                    .heightIn(max = maxHeight)
                    .testTag("guide_details"),
            ) {
                Column {
                    // At 1,5x/2x the description is taller than the card may be, so only the text
                    // scrolls. The actions stay pinned underneath, which is what keeps "Spela
                    // kanal"/"Stäng" reachable when the explanation used to push them out of the
                    // dialog (P2).
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(Space.xl),
                        verticalArrangement = Arrangement.spacedBy(Space.md),
                    ) {
                        if (programme.isLiveAt(nowMillis)) {
                            StatusBadge(text = stringResource(R.string.live_on_air), color = Accent)
                        }
                        Text(text = programme.title, style = Type.headline)
                        Text(
                            text = "${selection.channel.name} · ${formatTime(programme.startMillis)}–" +
                                "${formatTime(programme.endMillis)}" +
                                if (programme.isLiveAt(nowMillis)) {
                                    stringResource(R.string.guide_now_playing_suffix)
                                } else {
                                    ""
                                },
                            style = Type.caption.copy(color = Accent),
                        )
                        Text(
                            text = programme.description.ifBlank {
                                stringResource(R.string.guide_no_description)
                            },
                            style = Type.body.copy(color = TextMuted),
                        )
                    }
                    FlowRow(
                        modifier = Modifier.padding(
                            start = Space.xl,
                            end = Space.xl,
                            bottom = Space.xl,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(Space.md),
                        verticalArrangement = Arrangement.spacedBy(Space.sm),
                    ) {
                        val playFocus = remember { FocusRequester() }
                        LaunchedEffect(Unit) { playFocus.requestFocusWhenReady() }
                        TvButton(
                            label = stringResource(R.string.guide_play_channel),
                            onClick = onPlayChannel,
                            variant = ButtonVariant.PRIMARY,
                            modifier = Modifier
                                .focusRequester(playFocus)
                                .testTag("guide_details_play"),
                        )
                        TvButton(
                            label = stringResource(
                                if (favorite) R.string.guide_favorite_on else R.string.guide_favorite_off,
                            ),
                            onClick = onToggleFavorite,
                            modifier = Modifier.testTag("guide_details_favorite"),
                        )
                        TvButton(
                            label = stringResource(R.string.close),
                            onClick = onDismiss,
                            variant = ButtonVariant.GHOST,
                            modifier = Modifier.testTag("guide_details_close"),
                        )
                    }
                }
            }
        }
    }
}

/** Fallback when the provider has no XMLTV guide: per-channel listings, as before. */
@Composable
private fun PerChannelGuide(
    liveChannels: List<Channel>,
    message: String?,
    favorites: FavoriteKeys,
    onToggleFavorite: (String) -> Unit,
    selectedChannel: Channel?,
    epg: Loadable<EpgData>?,
    onSelectChannel: (Channel) -> Unit,
    onRetryEpg: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    val firstChannelFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { firstChannelFocus.requestFocusWhenReady() }

    Column(modifier = modifier.fillMaxSize()) {
        message?.let {
            Text(
                text = it,
                style = Type.caption,
                modifier = Modifier.padding(bottom = Space.xs),
            )
        }
        Text(
            text = stringResource(R.string.guide_choose_channel),
            style = Type.body.copy(color = TextMuted),
        )
        Spacer(modifier = Modifier.height(Space.md))

        val filtered = liveChannels.filter {
            query.isBlank() || it.name.contains(query.trim(), ignoreCase = true)
        }

        Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Column(modifier = Modifier.width(300.dp).fillMaxHeight()) {
                TvTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = stringResource(R.string.live_search_hint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("field_guide_search"),
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 10.dp),
                ) {
                    items(filtered, key = { it.id }) { channel ->
                        FocusableTile(
                            onClick = { onSelectChannel(channel) },
                            selected = selectedChannel?.id == channel.id,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (selectedChannel == null && channel == filtered.firstOrNull()) {
                                        Modifier.focusRequester(firstChannelFocus)
                                    } else {
                                        Modifier
                                    },
                                )
                                .testTag("guide_channel_${channel.id}"),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = channel.name,
                                        style = Type.cardTitle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = channel.groupTitle,
                                        style = Type.caption,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .testTag("guide_channel_fav_${channel.id}")
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (favorites.contains("live:${channel.id}")) {
                                                Accent.copy(alpha = 0.14f)
                                            } else {
                                                Glass
                                            },
                                        )
                                        .clickable { onToggleFavorite("live:${channel.id}") },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (favorites.contains("live:${channel.id}")) "★" else "☆",
                                        style = Type.caption.copy(fontSize = 14.sp),
                                        color = if (favorites.contains("live:${channel.id}")) {
                                            Accent
                                        } else {
                                            TextMuted
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(20.dp))

            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when {
                    selectedChannel == null -> EmptyPane(
                        message = stringResource(R.string.guide_no_channel),
                        hint = stringResource(R.string.guide_no_channel_hint),
                    )

                    epg == null -> EmptyPane(
                        message = stringResource(R.string.guide_no_programs),
                        hint = stringResource(R.string.guide_no_programs_hint),
                    )

                    epg is Loadable.Loading -> LoadingPane(
                        message = stringResource(R.string.guide_loading_programs, selectedChannel.name),
                    )

                    epg is Loadable.Failed -> ErrorPane(
                        title = stringResource(R.string.guide_error_programs),
                        message = epg.message.text(),
                        onRetry = onRetryEpg,
                    )

                    epg is Loadable.Ready -> EpgList(
                        channel = selectedChannel,
                        entries = epg.value.entries,
                    )

                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun EpgList(channel: Channel, entries: List<EpgEntry>) {
    if (entries.isEmpty()) {
        EmptyPane(
            message = stringResource(R.string.guide_no_programs_channel, channel.name),
            hint = stringResource(R.string.guide_no_programs_channel_hint),
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(text = channel.name, style = Type.section.copy(fontSize = 18.sp))
        Text(
            text = pluralStringResource(R.plurals.guide_program_count, entries.size, entries.size),
            style = Type.numeric,
        )
        Spacer(modifier = Modifier.height(Space.sm))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 20.dp),
        ) {
            items(entries, key = { it.id }) { entry ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radius.sm))
                        .background(
                            if (entry.nowPlaying) Accent.copy(alpha = 0.08f) else SurfaceDark.copy(alpha = 0.6f),
                        )
                        .border(
                            1.dp,
                            if (entry.nowPlaying) Accent.copy(alpha = 0.35f) else PanelEdge,
                            RoundedCornerShape(Radius.sm),
                        )
                        .padding(horizontal = Space.md, vertical = Space.md)
                        .testTag("epg_${entry.id}"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.sm),
                    ) {
                        Text(
                            text = "${formatTime(entry.startMillis)}–${formatTime(entry.endMillis)}",
                            style = Type.numeric.copy(color = Accent),
                        )
                        Text(
                            text = entry.title,
                            style = Type.cardTitle.copy(fontSize = 14.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (entry.nowPlaying) {
                            StatusBadge(text = stringResource(R.string.guide_now_badge), color = Accent)
                        }
                    }
                    if (entry.description.isNotBlank()) {
                        Text(
                            text = entry.description,
                            style = Type.caption,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = Space.xs),
                        )
                    }
                }
            }
        }
    }
}

internal fun formatTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

private fun formatDate(millis: Long): String =
    SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(millis))

private val MINUTE_WIDTH = 4.dp
private val ROW_HEIGHT = 68.dp
private const val RULER_STEP_MILLIS = 30L * 60L * 1000L

/** How much of the day is on screen at once; also the step clamp for panning. */
private const val VISIBLE_SPAN_MINUTES = 6L * 60L
private const val PAN_STEP_MINUTES = 3L * 60L
