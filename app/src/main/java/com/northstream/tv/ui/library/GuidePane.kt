package com.northstream.tv.ui.library

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * TV guide: pick a channel on the left, read its programme listings on the right.
 *
 * Listings come from the provider's own EPG endpoint. A provider without EPG shows a clear
 * empty state instead of an error.
 */
@Composable
fun GuidePane(
    live: Loadable<CatalogData<Channel>>,
    epg: Loadable<EpgData>?,
    selectedChannel: Channel?,
    onSelectChannel: (Channel) -> Unit,
    onRetryLive: () -> Unit,
    onRetryEpg: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    val firstChannelFocus = remember { FocusRequester() }

    LaunchedEffect(live) {
        if (live is Loadable.Ready) firstChannelFocus.requestFocusWhenReady()
    }

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = "TV-guide",
            style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
        )
        Text(
            text = "Välj en kanal för att se programtablån från leverantören.",
            style = TextStyle(fontSize = 13.sp, color = TextMuted),
        )

        Spacer(modifier = Modifier.height(12.dp))

        when (live) {
            Loadable.Loading -> LoadingPane(
                message = "Hämtar kanaler för TV-guiden…",
                modifier = Modifier.weight(1f),
            )

            is Loadable.Failed -> ErrorPane(
                title = "Kunde inte hämta kanalerna",
                message = live.message,
                onRetry = onRetryLive,
                modifier = Modifier.weight(1f),
            )

            is Loadable.Ready -> {
                val channels = live.value.items
                if (channels.isEmpty()) {
                    EmptyPane(
                        message = "Profilen har inga livekanaler",
                        hint = "TV-guiden behöver livekanaler för att visa program.",
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    val filtered = channels.filter {
                        query.isBlank() || it.name.contains(query.trim(), ignoreCase = true)
                    }
                    Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        Column(modifier = Modifier.width(300.dp).fillMaxHeight()) {
                            TvTextField(
                                value = query,
                                onValueChange = { query = it },
                                label = "Sök kanal…",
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
                                                if (selectedChannel == null && channel == filtered.first()) {
                                                    Modifier.focusRequester(firstChannelFocus)
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .testTag("guide_channel_${channel.id}"),
                                    ) {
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
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(20.dp))

                        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            when {
                                selectedChannel == null -> EmptyPane(
                                    message = "Ingen kanal vald",
                                    hint = "Välj en kanal till vänster. Programtablån visas här.",
                                )

                                epg == null -> EmptyPane(
                                    message = "Ingen programinformation hämtad",
                                    hint = "Programtablån laddas när du väljer en kanal.",
                                )

                                epg is Loadable.Loading -> LoadingPane(
                                    message = "Hämtar program för ${selectedChannel.name}…",
                                )

                                epg is Loadable.Failed -> ErrorPane(
                                    title = "Kunde inte hämta programtablån",
                                    message = epg.message,
                                    onRetry = onRetryEpg,
                                )

                                epg is Loadable.Ready -> EpgList(
                                    channel = selectedChannel,
                                    entries = epg.value.entries,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpgList(channel: Channel, entries: List<EpgEntry>) {
    if (entries.isEmpty()) {
        EmptyPane(
            message = "Ingen programinformation för ${channel.name}",
            hint = "Leverantören skickar ingen EPG för den här kanalen.",
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = channel.name,
            style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
        )
        Text(
            text = "${entries.size} program",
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
                                text = "NU",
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
