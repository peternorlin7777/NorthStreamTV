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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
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
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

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
    favorites: Set<String>,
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
    val maxPanMinutes = guideWindow
        ?.let { ((it.durationMillis / 60_000L) - VISIBLE_SPAN_MINUTES).coerceAtLeast(0L) }
        ?: 0L

    Column(modifier = modifier.fillMaxSize().testTag("guide_pane")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.guide_title),
                    style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
                )
                Text(
                    text = when (val current = guideResult) {
                        is GuideResult.Ready ->
                            "${formatDate(current.windowStartMillis)} · " +
                                "${formatTime(current.windowStartMillis)}–${formatTime(current.windowEndMillis)}" +
                                if (current.truncated) stringResource(R.string.guide_partial) else ""
                        is GuideResult.Empty -> stringResource(R.string.guide_status_unavailable)
                        is GuideResult.Failed -> stringResource(R.string.guide_status_failed)
                        null -> stringResource(R.string.guide_status_loading)
                    },
                    style = TextStyle(fontSize = 12.sp, color = TextMuted),
                )
            }
            TvButton(
                label = stringResource(R.string.guide_pan_back),
                onClick = { panMinutes = (panMinutes - PAN_STEP_MINUTES).coerceIn(0L, maxPanMinutes) },
                modifier = Modifier.testTag("guide_pan_back"),
            )
            TvButton(
                label = stringResource(R.string.guide_pan_now),
                onClick = { panMinutes = 0L },
                modifier = Modifier.testTag("guide_pan_now"),
            )
            TvButton(
                label = stringResource(R.string.guide_pan_forward),
                onClick = { panMinutes = (panMinutes + PAN_STEP_MINUTES).coerceIn(0L, maxPanMinutes) },
                modifier = Modifier.testTag("guide_pan_forward"),
            )
            TvButton(
                label = stringResource(
                    if (onlyFavorites) R.string.guide_favorites_on else R.string.guide_favorites_off,
                ),
                onClick = { onlyFavorites = !onlyFavorites },
                modifier = Modifier.testTag("guide_filter_favorites"),
            )
            TvButton(
                label = stringResource(R.string.refresh),
                onClick = onRefreshGuide,
                modifier = Modifier.testTag("guide_refresh"),
            )
        }

        guideWindow?.let { window ->
            val viewStart = window.startMillis + panMinutes * 60_000L
            Text(
                text = stringResource(
                    R.string.guide_visible_span,
                    formatTime(viewStart),
                    formatTime(viewStart + VISIBLE_SPAN_MINUTES * 60_000L),
                ),
                style = TextStyle(fontSize = 11.sp, color = TextMuted),
                modifier = Modifier.testTag("guide_visible_span"),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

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
                    modifier = Modifier.weight(1f),
                )

                guideResult is GuideResult.Failed -> ErrorPane(
                    title = stringResource(R.string.guide_error_title),
                    message = guideResult.message.text(),
                    hint = stringResource(R.string.guide_error_hint_alt),
                    onRetry = onRefreshGuide,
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
                            onToggleFavorite = onToggleFavorite,
                            onOpenProgramme = { channel, programme ->
                                selectedProgramme = SelectedProgramme(channel, programme)
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (readyGuide.channelsWithoutEpg > 0) {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.guide_channels_without_epg,
                                    readyGuide.channelsWithoutEpg,
                                    readyGuide.channelsWithoutEpg,
                                ),
                                style = TextStyle(fontSize = 11.sp, color = TextMuted),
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
            onDismiss = { selectedProgramme = null },
        )
    }
}

private data class SelectedProgramme(val channel: Channel, val programme: GuideProgramme)

@Composable
private fun GuideGrid(
    rows: List<GuideChannel>,
    window: GuideWindow,
    favorites: Set<String>,
    nowMillis: Long,
    panMinutes: Long,
    onToggleFavorite: (String) -> Unit,
    onOpenProgramme: (Channel, GuideProgramme) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val perMinutePx = with(density) { MINUTE_WIDTH.toPx() }
    val labelWidth = 176.dp
    val nowOffsetPx = ((nowMillis - window.startMillis) / 60_000f) * perMinutePx
    var scrollPx by remember(window.startMillis) { mutableFloatStateOf(0f) }
    val firstFocus = remember { FocusRequester() }
    var focusGranted by remember(window.startMillis) { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val viewportPx = with(density) { (maxWidth - labelWidth).toPx() }
        val totalPx = ((window.durationMillis / 60_000f) * perMinutePx)
        val maxScroll = max(0f, totalPx - viewportPx)

        // Open the guide with "now" visible instead of at the start of the window. Panning moves
        // the viewport inside the already fetched day, so it costs no network and no reload.
        LaunchedEffect(window.startMillis, viewportPx, panMinutes) {
            val panPx = (panMinutes * perMinutePx)
            scrollPx = (if (panMinutes > 0L) panPx else nowOffsetPx - viewportPx / 3f)
                .coerceIn(0f, maxScroll)
            if (!focusGranted && rows.isNotEmpty()) {
                focusGranted = firstFocus.requestFocusWhenReady()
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
            // Time ruler
            Row(modifier = Modifier.fillMaxWidth().height(24.dp)) {
                Text(
                    text = stringResource(R.string.guide_channel_column),
                    style = TextStyle(fontSize = 11.sp, color = TextMuted),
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
                                style = TextStyle(fontSize = 11.sp, color = TextMuted),
                                modifier = Modifier.offset { IntOffset(xPx.roundToInt(), 0) },
                            )
                            slot += RULER_STEP_MILLIS
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(rows, key = { _, row -> row.channel.id }) { index, row ->
                    Row(modifier = Modifier.fillMaxWidth().height(ROW_HEIGHT)) {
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
                                .background(SurfaceDark.copy(alpha = 0.35f), RoundedCornerShape(6.dp)),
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
                                            .background(Accent.copy(alpha = 0.8f)),
                                    )
                                }
                                row.programmes.forEach { programme ->
                                    val start = max(programme.startMillis, window.startMillis)
                                    val end = min(programme.endMillis, window.endMillis)
                                    if (end <= start) return@forEach
                                    val startPx = ((start - window.startMillis) / 60_000f) * perMinutePx
                                    val widthPx = (((end - start) / 60_000f) * perMinutePx) - 3f
                                    val isNow = programme.isLiveAt(nowMillis)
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
                                                if (index == 0 && programme == row.programmes.first()) {
                                                    Modifier.focusRequester(firstFocus)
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
                                        onFocused = { ensureVisible(startPx, widthPx) },
                                    ) {
                                        Text(
                                            text = programme.title,
                                            style = TextStyle(
                                                fontSize = 12.sp,
                                                fontWeight = if (isNow) FontWeight.Bold else FontWeight.Medium,
                                                color = TextPrimary,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${formatTime(programme.startMillis)}–${formatTime(programme.endMillis)}" +
                                                if (isNow) stringResource(R.string.guide_on_air_suffix) else "",
                                            style = TextStyle(fontSize = 10.sp, color = if (isNow) Accent else TextMuted),
                                            maxLines = 1,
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
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = programme?.title ?: channel.groupTitle,
                style = TextStyle(fontSize = 10.sp, color = TextMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val favoriteDescription = stringResource(
            if (favorite) R.string.guide_favorite_remove_channel else R.string.guide_favorite_add_channel,
        )
        Box(
            modifier = Modifier
                .testTag("guide_fav_${channel.id}")
                .clickable(onClick = onToggleFavorite)
                .semantics {
                    contentDescription = favoriteDescription
                }
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Text(
                text = if (favorite) "★" else "☆",
                style = TextStyle(fontSize = 14.sp, color = if (favorite) Accent else TextMuted),
            )
        }
        Box(
            modifier = Modifier
                .testTag("guide_play_${channel.id}")
                .clickable(onClick = onPlay)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Text(text = "▶", style = TextStyle(fontSize = 12.sp, color = Accent))
        }
    }
}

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
        Surface(
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(containerColor = SurfaceDark, contentColor = TextPrimary),
        ) {
            Column(
                modifier = Modifier
                    .width(620.dp)
                    .padding(26.dp)
                    .testTag("guide_details"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = programme.title,
                    style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
                )
                Text(
                    text = "${selection.channel.name} · ${formatTime(programme.startMillis)}–" +
                        "${formatTime(programme.endMillis)}" +
                        if (programme.isLiveAt(nowMillis)) {
                            stringResource(R.string.guide_now_playing_suffix)
                        } else {
                            ""
                        },
                    style = TextStyle(fontSize = 13.sp, color = Accent),
                )
                Text(
                    text = programme.description.ifBlank {
                        stringResource(R.string.guide_no_description)
                    },
                    style = TextStyle(fontSize = 14.sp, color = TextMuted),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton(
                        label = stringResource(R.string.guide_play_channel),
                        onClick = onPlayChannel,
                        modifier = Modifier.testTag("guide_details_play"),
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
                        modifier = Modifier.testTag("guide_details_close"),
                    )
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
    favorites: Set<String>,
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
                style = TextStyle(fontSize = 12.sp, color = TextMuted),
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Text(
            text = stringResource(R.string.guide_choose_channel),
            style = TextStyle(fontSize = 13.sp, color = TextMuted),
        )
        Spacer(modifier = Modifier.height(10.dp))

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
                                        style = TextStyle(fontSize = 14.sp, color = TextPrimary),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = channel.groupTitle,
                                        style = TextStyle(fontSize = 11.sp, color = TextMuted),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .testTag("guide_channel_fav_${channel.id}")
                                        .clickable { onToggleFavorite("live:${channel.id}") }
                                        .padding(horizontal = 4.dp),
                                ) {
                                    Text(
                                        text = if (favorites.contains("live:${channel.id}")) "★" else "☆",
                                        style = TextStyle(
                                            fontSize = 14.sp,
                                            color = if (favorites.contains("live:${channel.id}")) {
                                                Accent
                                            } else {
                                                TextMuted
                                            },
                                        ),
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
        Text(
            text = channel.name,
            style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
        )
        Text(
            text = pluralStringResource(R.plurals.guide_program_count, entries.size, entries.size),
            style = TextStyle(fontSize = 12.sp, color = TextMuted),
        )
        Spacer(modifier = Modifier.height(8.dp))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 20.dp),
        ) {
            items(entries, key = { it.id }) { entry ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("epg_${entry.id}"),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "${formatTime(entry.startMillis)}–${formatTime(entry.endMillis)}",
                            style = TextStyle(fontSize = 12.sp, color = Accent),
                        )
                        Text(
                            text = entry.title,
                            style = TextStyle(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextPrimary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (entry.nowPlaying) {
                            Text(
                                text = stringResource(R.string.guide_now_badge),
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Accent,
                                ),
                            )
                        }
                    }
                    if (entry.description.isNotBlank()) {
                        Text(
                            text = entry.description,
                            style = TextStyle(fontSize = 12.sp, color = TextMuted),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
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
private val ROW_HEIGHT = 62.dp
private const val RULER_STEP_MILLIS = 30L * 60L * 1000L

/** How much of the day is on screen at once; also the step clamp for panning. */
private const val VISIBLE_SPAN_MINUTES = 6L * 60L
private const val PAN_STEP_MINUTES = 3L * 60L
