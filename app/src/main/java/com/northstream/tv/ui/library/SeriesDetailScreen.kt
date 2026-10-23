package com.northstream.tv.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.Episode
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.Season
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.components.ChannelLogo
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.MetaChipRow
import com.northstream.tv.ui.components.ProgressTrack
import com.northstream.tv.ui.components.StatusBadge
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The series flow: info view → season selector → episodes → playback.
 *
 * The catalog stays mounted behind this pane and [LibraryScreen] keeps its filter state, so Back
 * walks back one step at a time (player → episode list → series catalog). Episodes carry their own
 * saved position, so the last watched episode is marked and can be continued directly, and the
 * complete series detail is fetched once per series (never the whole catalog again).
 */
@Composable
fun SeriesDetailPane(
    source: PlaylistSource,
    series: SeriesSummary,
    repository: ContentRepository,
    continueWatching: List<ContinueWatchingEntry>,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    autoplayEpisodeId: String? = null,
    onAutoplayConsumed: () -> Unit = {},
    focusRestore: FocusRestoreRequest = FocusRestoreRequest(),
    modifier: Modifier = Modifier,
) {
    val viewModel: SeriesDetailViewModel = viewModel(
        key = "series_detail_${series.id}",
        factory = remember(series.id, repository) {
            SeriesDetailViewModelFactory(source, series, repository)
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()

    var selectedSeason by remember(series.id) { mutableStateOf<Int?>(null) }
    var autoplayRequested by remember(series.id) { mutableStateOf(false) }
    var focusGranted by remember(series.id) { mutableStateOf(false) }

    val detail = (state as? Loadable.Ready)?.value
    val episodesByKey = remember(continueWatching) {
        continueWatching.filter { it.isEpisode }.associateBy { it.key }
    }
    val seriesEntries = remember(continueWatching, series.providerId) {
        continueWatching.filter { entry ->
            entry.isEpisode && entry.seriesProviderId == series.providerId
        }
    }
    val lastWatched = seriesEntries.maxByOrNull { it.updatedAtMillis }
    val lastWatchedEpisodeId = lastWatched?.key?.substringAfter(':')
    val resumable = lastWatched?.takeIf { it.positionMs > 0 && !it.isFinished }

    val episodeListState = rememberLazyListState()
    val firstEpisodeFocus = remember { FocusRequester() }
    val restoreFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }

    // Open the season the viewer is currently in (or the first one).
    LaunchedEffect(detail?.id) {
        val seasons = detail?.seasons.orEmpty()
        if (selectedSeason == null) {
            selectedSeason = lastWatched?.seasonNumber ?: seasons.firstOrNull()?.number
        }
    }

    LaunchedEffect(focusRestore.token, detail) {
        val key = focusRestore.key
        if (key != null && detail != null) {
            val index = detail.seasons
                .firstOrNull { season -> season.episodes.any { it.id == key } }
                ?.let { season ->
                    if (selectedSeason != season.number) selectedSeason = season.number
                    season.episodes.indexOfFirst { it.id == key }
                } ?: -1
            if (index >= 0) {
                episodeListState.scrollToItem(index)
                restoreFocus.requestFocusWhenReady()
            } else if (!focusGranted) {
                focusGranted = playFocus.requestFocusWhenReady()
            }
        } else if (detail != null && !focusGranted) {
            focusGranted = playFocus.requestFocusWhenReady()
        }
    }

    // "Fortsätt titta" from Home opens the series and starts the saved episode once.
    LaunchedEffect(detail, autoplayEpisodeId) {
        if (autoplayEpisodeId != null && detail != null && !autoplayRequested) {
            val episode = detail.seasons
                .asSequence()
                .flatMap { it.episodes.asSequence() }
                .firstOrNull { it.id == autoplayEpisodeId }
            if (episode != null) {
                autoplayRequested = true
                selectedSeason = episode.season
                onPlay(PlaybackRequests.episode(detail, episode))
                onAutoplayConsumed()
            }
        }
    }

    BackHandler(onBack = onBack)

    Column(modifier = modifier.fillMaxSize().testTag("series_detail")) {
        SeriesHeader(
            series = series,
            detail = detail,
            favorite = favorite,
            resumable = resumable,
            onToggleFavorite = onToggleFavorite,
            onBack = onBack,
            onResume = {
                val target = detail?.seasons
                    ?.asSequence()
                    ?.flatMap { it.episodes.asSequence() }
                    ?.firstOrNull { it.id == lastWatchedEpisodeId }
                    ?: detail?.seasons?.firstOrNull()?.episodes?.firstOrNull()
                if (target != null && detail != null) {
                    onPlay(PlaybackRequests.episode(detail, target))
                }
            },
            playFocus = playFocus,
        )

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

            is Loadable.Ready -> {
                val seasons = current.value.seasons
                if (seasons.isEmpty()) {
                    EmptyPane(
                        message = "Serien har inga avsnitt tillgängliga",
                        hint = "Leverantören returnerade ingen avsnittsinformation.",
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    SeasonSelector(
                        seasons = seasons,
                        selected = selectedSeason ?: seasons.first().number,
                        onSelect = { selectedSeason = it },
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val season = seasons.firstOrNull { it.number == selectedSeason } ?: seasons.first()
                    EpisodeList(
                        season = season,
                        episodeProgress = episodesByKey,
                        lastWatchedEpisodeId = lastWatchedEpisodeId,
                        onPlay = { episode -> onPlay(PlaybackRequests.episode(current.value, episode)) },
                        listState = episodeListState,
                        firstEpisodeFocus = firstEpisodeFocus,
                        restoreFocus = restoreFocus,
                        focusRestore = focusRestore,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesHeader(
    series: SeriesSummary,
    detail: SeriesDetail?,
    favorite: Boolean,
    resumable: ContinueWatchingEntry?,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    onResume: () -> Unit,
    playFocus: FocusRequester,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Box(
            modifier = Modifier
                .width(96.dp)
                .height(144.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceDark),
            contentAlignment = Alignment.Center,
        ) {
            val cover = detail?.coverUrl ?: series.coverUrl
            if (!cover.isNullOrBlank()) {
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                ChannelLogo(
                    logoUrl = null,
                    name = series.name,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(),
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = series.name,
                style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("series_title"),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = series.groupTitle,
                style = TextStyle(fontSize = 12.sp, color = Accent),
            )
            Spacer(modifier = Modifier.height(8.dp))
            MetaChipRow(
                values = listOf(
                    series.year?.takeIf { it.isNotBlank() },
                    formatRating(series.rating)?.let { "★ $it" },
                    detail?.let { "${it.seasons.size} säsonger" },
                    detail?.let { "${it.episodeCount} avsnitt" },
                ),
                highlightFirst = true,
            )
            val plot = series.plot?.takeIf { it.isNotBlank() }
                ?: detail?.plot?.takeIf { it.isNotBlank() }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = plot ?: "Leverantören skickade ingen beskrivning för den här serien.",
                style = TextStyle(fontSize = 13.sp, color = TextMuted),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    label = if (resumable != null) {
                        "▶  Fortsätt ${resumable.episodeLabel()}"
                    } else {
                        "▶  Spela första avsnittet"
                    },
                    onClick = onResume,
                    modifier = Modifier
                        .focusRequester(playFocus)
                        .testTag("series_resume"),
                )
                TvButton(
                    label = if (favorite) "★ Favorit" else "☆ Favorit",
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("series_favorite"),
                )
                TvButton(
                    label = "‹ Tillbaka",
                    onClick = onBack,
                    modifier = Modifier.testTag("btn_back"),
                )
            }
        }
    }
}

@Composable
private fun SeasonSelector(
    seasons: List<Season>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 8.dp),
        modifier = Modifier.testTag("season_selector"),
    ) {
        items(seasons, key = { it.number }) { season ->
            FocusableTile(
                onClick = { onSelect(season.number) },
                selected = season.number == selected,
                contentPadding = 10,
                modifier = Modifier
                    .width(168.dp)
                    .testTag("season_${season.number}"),
            ) {
                Text(
                    text = season.name,
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = if (season.number == selected) FontWeight.Bold else FontWeight.Normal,
                        color = TextPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${season.episodes.size} avsnitt",
                    style = TextStyle(fontSize = 11.sp, color = TextMuted),
                )
            }
        }
    }
}

@Composable
private fun EpisodeList(
    season: Season,
    episodeProgress: Map<String, ContinueWatchingEntry>,
    lastWatchedEpisodeId: String?,
    onPlay: (Episode) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    firstEpisodeFocus: FocusRequester,
    restoreFocus: FocusRequester,
    focusRestore: FocusRestoreRequest,
    modifier: Modifier = Modifier,
) {
    if (season.episodes.isEmpty()) {
        EmptyPane(
            message = "Säsongen har inga avsnitt",
            hint = "Välj en annan säsong.",
            modifier = modifier,
        )
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 20.dp),
    ) {
        itemsIndexed(season.episodes, key = { _, episode -> episode.id }) { index, episode ->
            val entry = episodeProgress["series_ep:${episode.id}"]
            val minutesLeft = entry
                ?.takeIf { it.durationMs > entry.positionMs }
                ?.let { ((it.durationMs - it.positionMs) / 60_000).coerceAtLeast(1) }

            FocusableTile(
                onClick = { onPlay(episode) },
                selected = episode.id == lastWatchedEpisodeId,
                contentPadding = 12,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (focusRestore.key == episode.id) {
                            Modifier.focusRequester(restoreFocus)
                        } else if (index == 0 && focusRestore.key == null) {
                            Modifier.focusRequester(firstEpisodeFocus)
                        } else {
                            Modifier
                        },
                    )
                    .testTag("episode_${episode.id}"),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = episodeLabel(episode.season, episode.number),
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Accent),
                        modifier = Modifier.width(58.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = episode.title,
                                style = TextStyle(fontSize = 14.sp, color = TextPrimary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            when {
                                episode.id == lastWatchedEpisodeId && entry != null ->
                                    StatusBadge(text = "SENAST SEDD")

                                entry != null -> StatusBadge(text = "PÅBÖRJAD")
                            }
                        }
                        Text(
                            text = buildList {
                                add(episode.duration?.takeIf { it.isNotBlank() }?.let { d ->
                                    formatRuntimeLabel(d) ?: d
                                } ?: "Speltid okänd")
                                minutesLeft?.let { add("$it min kvar") }
                            }.joinToString(" · "),
                            style = TextStyle(fontSize = 11.sp, color = TextMuted),
                            maxLines = 1,
                        )
                        entry?.let {
                            ProgressTrack(
                                progress = it.progress,
                                height = 2,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        episode.plot?.takeIf { it.isNotBlank() }?.let { plot ->
                            Text(
                                text = plot,
                                style = TextStyle(fontSize = 11.sp, color = TextMuted),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                    }
                    Text(
                        text = "▶",
                        style = TextStyle(fontSize = 13.sp, color = Accent),
                    )
                }
            }
        }
    }
}

private fun ContinueWatchingEntry.episodeLabel(): String {
    val season = seasonNumber
    val number = episodeNumber
    return if (season != null && number != null) {
        "${season}x$number"
    } else {
        episodeTitle.orEmpty().ifBlank { "avsnittet" }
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
