package com.northstream.tv.ui.mytv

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text as TvText
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.epg.GuideProgramme
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.EpgData
import com.northstream.tv.ui.library.GuideSection
import com.northstream.tv.ui.library.LibraryViewModel
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.valueOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private enum class LiveTab { CHANNELS, GUIDE }

/**
 * Live-TV in the MYTVOnline+ layout: heading "Live-TV", a search icon, and the two tabs
 * "Kanaler" and "TV-guide". The group row (chips) is deliberately gone. The channel list is the
 * plain uppercase light-grey list without logos; the guide is completely free - no crown, no
 * premium lock.
 */
@Composable
fun MytvLiveScreen(
    viewModel: LibraryViewModel,
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onPlay: (Channel, List<Channel>) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by remember { mutableStateOf(LiveTab.CHANNELS) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_live"),
    ) {
        MytvTopBar(
            title = stringResource(R.string.mytv_live),
            actions = {
                MytvIconButton(
                    icon = MytvIcons.Search,
                    description = stringResource(R.string.search),
                    onClick = onOpenSearch,
                )
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            MytvTextTab(
                label = stringResource(R.string.mytv_channels),
                selected = tab == LiveTab.CHANNELS,
                onClick = { tab = LiveTab.CHANNELS },
                modifier = Modifier.testTag("mytv_live_tab_channels"),
            )
            MytvTextTab(
                label = stringResource(R.string.mytv_tv_guide),
                selected = tab == LiveTab.GUIDE,
                onClick = { tab = LiveTab.GUIDE },
                modifier = Modifier.testTag("mytv_live_tab_guide"),
            )
        }
        MytvHairline()

        GuideSection(viewModel) { live, guide, guideChannel, epg ->
            val channels = live.valueOrNull()?.items.orEmpty()
            LaunchedEffect(tab, live is Loadable.Ready) {
                if (tab == LiveTab.GUIDE && live is Loadable.Ready && channels.isNotEmpty()) {
                    viewModel.loadGuide()
                }
            }
            when (tab) {
                LiveTab.CHANNELS -> LiveChannelList(
                    state = live,
                    favorites = favorites,
                    onToggleFavorite = onToggleFavorite,
                    onPlay = onPlay,
                    onRetry = viewModel::retryLive,
                    modifier = Modifier.weight(1f),
                )

                LiveTab.GUIDE -> LiveGuide(
                    channels = channels,
                    state = live,
                    guide = guide,
                    epg = epg,
                    guideChannel = guideChannel,
                    onPlay = onPlay,
                    onRetry = viewModel::retryLive,
                    onRefreshGuide = viewModel::refreshGuide,
                    onSelectGuideChannel = viewModel::selectGuideChannel,
                    onRetryEpg = viewModel::retryEpg,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun LiveChannelList(
    state: Loadable<CatalogData<Channel>>,
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onPlay: (Channel, List<Channel>) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val channels = state.valueOrNull()?.items.orEmpty()
    when (state) {
        Loadable.Loading -> MytvLoading(
            message = stringResource(R.string.live_loading),
            modifier = modifier,
        )

        is Loadable.Failed -> MytvError(
            title = stringResource(R.string.live_error),
            message = state.message.text(),
            onRetry = onRetry,
            modifier = modifier,
        )

        is Loadable.Ready -> if (channels.isEmpty()) {
            MytvEmpty(
                message = stringResource(R.string.live_empty),
                hint = stringResource(R.string.live_empty_hint),
                modifier = modifier,
            )
        } else {
            LazyColumn(
                modifier = modifier.fillMaxWidth(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
            ) {
                items(channels, key = { it.id }) { channel ->
                    LiveChannelRow(
                        channel = channel,
                        favorite = favorites.contains("live:${channel.id}"),
                        onToggleFavorite = { onToggleFavorite("live:${channel.id}") },
                        onClick = { onPlay(channel, channels) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveChannelRow(
    channel: Channel,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .mytvFocus(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 20.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Uppercase, light grey, plenty of air - no logos in the list, like the original.
        Text(
            text = channel.name.uppercase(),
            style = MytvType.category.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.7.sp,
                color = MytvColors.TextSecondary,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        MytvIconButton(
            icon = if (favorite) MytvIcons.StarFilled else MytvIcons.StarOutline,
            description = stringResource(
                if (favorite) R.string.favorite_remove_channel else R.string.favorite_add_channel,
            ),
            onClick = onToggleFavorite,
            tint = if (favorite) MytvColors.Accent else MytvColors.TextMuted,
            iconSize = 18.dp,
            modifier = Modifier.testTag("mytv_live_star_${channel.id}"),
        )
    }
}

@Composable
private fun LiveGuide(
    channels: List<Channel>,
    state: Loadable<CatalogData<Channel>>,
    guide: Loadable<GuideResult>?,
    epg: Loadable<EpgData>?,
    guideChannel: Channel?,
    onPlay: (Channel, List<Channel>) -> Unit,
    onRetry: () -> Unit,
    onRefreshGuide: () -> Unit,
    onSelectGuideChannel: (Channel) -> Unit,
    onRetryEpg: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state is Loadable.Loading) {
        MytvLoading(message = stringResource(R.string.guide_loading_channels), modifier = modifier)
        return
    }
    if (state is Loadable.Failed) {
        MytvError(
            title = stringResource(R.string.guide_error_channels),
            message = state.message.text(),
            onRetry = onRetry,
            modifier = modifier,
        )
        return
    }
    if (channels.isEmpty()) {
        MytvEmpty(
            message = stringResource(R.string.guide_empty_channels),
            hint = stringResource(R.string.guide_empty_channels_hint),
            modifier = modifier,
        )
        return
    }

    val result = (guide as? Loadable.Ready)?.value
    when {
        (guide == null || guide is Loadable.Loading) &&
            result !is GuideResult.Ready -> MytvLoading(
            message = stringResource(R.string.guide_loading_schedule),
            modifier = modifier,
        )

        result is GuideResult.Ready && result.channels.isNotEmpty() -> GuideGrid(
            result = result,
            channels = channels,
            onPlay = onPlay,
            onRefresh = onRefreshGuide,
            modifier = modifier,
        )

        result is GuideResult.Failed -> GuideUnavailable(
            message = result.message.text(),
            channels = channels,
            epg = epg,
            guideChannel = guideChannel,
            onSelectGuideChannel = onSelectGuideChannel,
            onRetryEpg = onRetryEpg,
            onRefresh = onRefreshGuide,
            onPlay = onPlay,
            modifier = modifier,
        )

        guide is Loadable.Failed -> GuideUnavailable(
            message = guide.message.text(),
            channels = channels,
            epg = epg,
            guideChannel = guideChannel,
            onSelectGuideChannel = onSelectGuideChannel,
            onRetryEpg = onRetryEpg,
            onRefresh = onRefreshGuide,
            onPlay = onPlay,
            modifier = modifier,
        )

        else -> {
            val message = (result as? GuideResult.Empty)?.message?.text()
                ?: stringResource(R.string.guide_status_unavailable)
            GuideUnavailable(
                message = message,
                channels = channels,
                epg = epg,
                guideChannel = guideChannel,
                onSelectGuideChannel = onSelectGuideChannel,
                onRetryEpg = onRetryEpg,
                onRefresh = onRefreshGuide,
                onPlay = onPlay,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun GuideGrid(
    result: GuideResult.Ready,
    channels: List<Channel>,
    onPlay: (Channel, List<Channel>) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }
    val rows = remember(result, channels) {
        val byId = channels.associateBy { it.id }
        result.channels.mapNotNull { row ->
            val channel = byId[row.channel.id] ?: row.channel
            row to channel
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(
                    R.string.mytv_guide_span,
                    formatGuideDate(result.windowStartMillis),
                    formatGuideTime(result.windowStartMillis),
                    // The 24-hour window ends on the next day: keep its date in the label.
                    if (formatGuideDate(result.windowEndMillis) == formatGuideDate(result.windowStartMillis)) {
                        formatGuideTime(result.windowEndMillis)
                    } else {
                        "${formatGuideDate(result.windowEndMillis)} ${formatGuideTime(result.windowEndMillis)}"
                    },
                ),
                style = MytvType.caption,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MytvIconButton(
                icon = MytvIcons.Refresh,
                description = stringResource(R.string.refresh),
                onClick = onRefresh,
                iconSize = 20.dp,
                modifier = Modifier.testTag("mytv_guide_refresh"),
            )
        }
        if (rows.isEmpty()) {
            MytvEmpty(message = stringResource(R.string.guide_no_favorites), modifier = Modifier.weight(1f))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(rows, key = { it.first.channel.id }) { (row, channel) ->
                    Column(modifier = Modifier.padding(bottom = 8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Button) { onPlay(channel, channels) }
                                .mytvFocus(RoundedCornerShape(6.dp))
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 46.dp, height = 28.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MytvColors.CardRaised),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (!channel.logoUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = channel.logoUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(2.dp),
                                    )
                                } else {
                                    Text(
                                        text = channel.name.take(1).uppercase(),
                                        style = MytvType.caption.copy(
                                            color = MytvColors.TextMuted,
                                        ),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = channel.name.uppercase(),
                                style = MytvType.cardTitle.copy(
                                    letterSpacing = 0.5.sp,
                                    color = MytvColors.TextSecondary,
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.programmes.isEmpty()) {
                            Text(
                                text = stringResource(R.string.live_no_epg),
                                style = MytvType.caption,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(row.programmes, key = { "${row.channel.id}_${it.id}" }) { prog ->
                                    GuideProgrammeBlock(
                                        programme = prog,
                                        live = prog.isLiveAt(now),
                                        onClick = { onPlay(channel, channels) },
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
private fun GuideProgrammeBlock(
    programme: GuideProgramme,
    live: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .widthIn(min = 150.dp)
            .heightIn(min = 62.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (live) MytvColors.CardRaised else MytvColors.Card)
            .mytvFocus(RoundedCornerShape(6.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(
            text = programme.title,
            style = MytvType.caption.copy(
                color = if (live) MytvColors.TextPrimary else MytvColors.TextSecondary,
                fontWeight = if (live) FontWeight.SemiBold else FontWeight.Normal,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = "${formatGuideTime(programme.startMillis)} – ${formatGuideTime(programme.endMillis)}",
            style = MytvType.caption.copy(fontSize = 10.sp),
            maxLines = 1,
        )
    }
}

/** Provider has no XMLTV guide: fall back to the per-channel programme list. */
@Composable
private fun GuideUnavailable(
    message: String,
    channels: List<Channel>,
    epg: Loadable<EpgData>?,
    guideChannel: Channel?,
    onSelectGuideChannel: (Channel) -> Unit,
    onRetryEpg: () -> Unit,
    onRefresh: () -> Unit,
    onPlay: (Channel, List<Channel>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = guideChannel
    LaunchedEffect(channels) {
        if (selected == null && channels.isNotEmpty()) onSelectGuideChannel(channels.first())
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MytvType.caption,
                modifier = Modifier.weight(1f),
            )
            MytvIconButton(
                icon = MytvIcons.Refresh,
                description = stringResource(R.string.refresh),
                onClick = onRefresh,
                iconSize = 20.dp,
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(channels, key = { it.id }) { channel ->
                val isSelected = guideChannel?.id == channel.id
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .mytvFocus(RoundedCornerShape(6.dp))
                            .clickable(role = Role.Button) { onSelectGuideChannel(channel) }
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = channel.name.uppercase(),
                            style = MytvType.category.copy(
                                color = if (isSelected) MytvColors.TextPrimary else MytvColors.TextSecondary,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        MytvIconButton(
                            icon = MytvIcons.Play,
                            description = stringResource(R.string.live_play_channel),
                            onClick = { onPlay(channel, channels) },
                            iconSize = 16.dp,
                            tint = MytvColors.TextMuted,
                        )
                    }
                    if (isSelected) {
                        when (epg) {
                            null, Loadable.Loading -> Text(
                                text = stringResource(R.string.guide_loading_programs, channel.name),
                                style = MytvType.caption,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )

                            is Loadable.Failed -> Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = epg.message.text(),
                                    style = MytvType.caption,
                                    modifier = Modifier.weight(1f),
                                )
                                MytvPillButton(
                                    label = stringResource(R.string.retry),
                                    onClick = onRetryEpg,
                                    style = MytvPillStyle.DARK,
                                )
                            }

                            is Loadable.Ready -> {
                                val entries = epg.value.entries
                                if (entries.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.live_no_epg),
                                        style = MytvType.caption,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                } else {
                                    entries.forEach { entry ->
                                        EpgRow(entry = entry)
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
private fun EpgRow(entry: EpgEntry) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 32.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        TvText(
            text = "${formatGuideTime(entry.startMillis)} – ${formatGuideTime(entry.endMillis)}",
            style = MytvType.numeric.copy(fontSize = 11.sp),
            modifier = Modifier.width(96.dp),
        )
        Text(
            text = entry.title,
            style = MytvType.cardTitle.copy(
                color = if (entry.nowPlaying) MytvColors.TextPrimary else MytvColors.TextSecondary,
                fontWeight = if (entry.nowPlaying) FontWeight.SemiBold else FontWeight.Normal,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

private val guideTimeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
private val guideDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

private fun formatGuideTime(millis: Long): String = guideTimeFormat.format(Date(millis))
private fun formatGuideDate(millis: Long): String = guideDateFormat.format(Date(millis))
