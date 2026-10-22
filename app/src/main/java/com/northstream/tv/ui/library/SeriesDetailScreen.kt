package com.northstream.tv.ui.library

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Text
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.model.Episode
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.Season
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Seasons and episodes for one series. */
@Composable
fun SeriesDetailScreen(
    source: PlaylistSource,
    series: SeriesSummary,
    repository: ContentRepository,
    onBack: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
) {
    val viewModel: SeriesDetailViewModel = viewModel(
        key = "series_detail_${series.id}",
        factory = remember(series.id, repository) {
            SeriesDetailViewModelFactory(source, series, repository)
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val firstEpisodeFocus = remember { FocusRequester() }
    var focusGranted by remember { mutableStateOf(false) }

    LaunchedEffect(state) {
        if (state is Loadable.Ready && !focusGranted) {
            focusGranted = firstEpisodeFocus.requestFocusWhenReady()
        }
    }

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TvButton(
                label = "‹ Tillbaka",
                onClick = onBack,
                modifier = Modifier.testTag("btn_back"),
            )
            Column {
                Text(
                    text = series.name,
                    style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when (val current = state) {
                        is Loadable.Ready ->
                            "${current.value.seasons.size} säsonger · ${current.value.episodeCount} avsnitt"
                        is Loadable.Failed -> "Fel"
                        Loadable.Loading -> "Laddar avsnitt…"
                    },
                    style = TextStyle(fontSize = 12.sp, color = TextMuted),
                )
            }
        }

        val plot = series.plot ?: (state as? Loadable.Ready)?.value?.plot
        if (!plot.isNullOrBlank()) {
            Text(
                text = plot,
                style = TextStyle(fontSize = 13.sp, color = TextMuted),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        when (val current = state) {
            Loadable.Loading -> LoadingPane(
                message = "Hämtar säsonger och avsnitt…",
                modifier = Modifier.weight(1f),
            )

            is Loadable.Failed -> ErrorPane(
                title = "Kunde inte hämta serien",
                message = current.message,
                hint = "Kontrollera nätverket och försök igen.",
                onRetry = viewModel::retry,
                modifier = Modifier.weight(1f),
            )

            is Loadable.Ready -> Episodes(
                detail = current.value,
                onPlay = { episode -> onPlay(PlaybackRequests.episode(current.value, episode)) },
                firstEpisodeFocus = firstEpisodeFocus,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private sealed interface EpisodeRow {
    data class Header(val season: Season) : EpisodeRow
    data class Item(val episode: Episode) : EpisodeRow
}

@Composable
private fun Episodes(
    detail: SeriesDetail,
    onPlay: (Episode) -> Unit,
    firstEpisodeFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    if (detail.seasons.isEmpty()) {
        EmptyPane(
            message = "Serien har inga avsnitt tillgängliga",
            hint = "Leverantören returnerade ingen avsnittsinformation.",
            modifier = modifier,
        )
        return
    }

    val rows = buildList {
        detail.seasons.forEach { season ->
            add(EpisodeRow.Header(season))
            season.episodes.forEach { add(EpisodeRow.Item(it)) }
        }
    }
    val firstEpisodeId = detail.seasons.firstOrNull()?.episodes?.firstOrNull()?.id

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 20.dp),
    ) {
        items(rows, key = { row ->
            when (row) {
                is EpisodeRow.Header -> "season_${row.season.number}"
                is EpisodeRow.Item -> row.episode.id
            }
        }) { row ->
            when (row) {
                is EpisodeRow.Header -> Text(
                    text = row.season.name,
                    style = TextStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Accent,
                    ),
                    modifier = Modifier.padding(top = 8.dp),
                )

                is EpisodeRow.Item -> FocusableTile(
                    onClick = { onPlay(row.episode) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (row.episode.id == firstEpisodeId) {
                                Modifier.focusRequester(firstEpisodeFocus)
                            } else {
                                Modifier
                            },
                        )
                        .testTag("episode_${row.episode.id}"),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "S${row.episode.season} A${row.episode.number}",
                            style = TextStyle(fontSize = 12.sp, color = Accent),
                        )
                        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                        Text(
                            text = row.episode.title,
                            style = TextStyle(fontSize = 14.sp, color = TextPrimary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        row.episode.duration?.let { duration ->
                            Text(
                                text = duration,
                                style = TextStyle(fontSize = 11.sp, color = TextMuted),
                            )
                        }
                        Text(
                            text = "▶",
                            style = TextStyle(fontSize = 12.sp, color = Accent),
                        )
                    }
                }
            }
        }
    }
}

class SeriesDetailViewModel(
    private val source: PlaylistSource,
    private val series: SeriesSummary,
    private val repository: ContentRepository,
) : ViewModel() {

    private val _state = MutableStateFlow<Loadable<SeriesDetail>>(Loadable.Loading)
    val state: StateFlow<Loadable<SeriesDetail>> = _state.asStateFlow()

    init {
        load()
    }

    fun retry() = load()

    private fun load() {
        _state.value = Loadable.Loading
        viewModelScope.launch {
            _state.value = try {
                Loadable.Ready(
                    repository.seriesDetail(
                        source = source,
                        seriesId = series.providerId,
                        fallbackName = series.name,
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Loadable.Failed(
                    error.message?.takeIf { it.isNotBlank() }
                        ?: "Ett oväntat fel inträffade. Försök igen.",
                )
            }
        }
    }
}

class SeriesDetailViewModelFactory(
    private val source: PlaylistSource,
    private val series: SeriesSummary,
    private val repository: ContentRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        SeriesDetailViewModel(source, series, repository) as T
}
