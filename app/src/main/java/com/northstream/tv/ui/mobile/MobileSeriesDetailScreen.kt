package com.northstream.tv.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.Episode
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.SeriesDetailViewModel
import com.northstream.tv.ui.library.SeriesDetailViewModelFactory
import com.northstream.tv.ui.library.episodeLabel
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.formatRuntimeLabel
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.TextSecondary

/**
 * Phone series view: cover and metadata at the top, the season as a chip row, and the episodes as
 * a touch list. It keeps the TV flow's behaviour — resume the last watched episode, mark it, start
 * a requested episode once, and play through the same [SeriesDetailViewModel] — without the
 * receiver's focus-driven header.
 */
@Composable
fun MobileSeriesDetailScreen(
    source: PlaylistSource,
    series: SeriesSummary,
    repository: ContentRepository,
    continueWatching: List<ContinueWatchingEntry>,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onBack: () -> Unit,
    autoplayEpisodeId: String? = null,
    onAutoplayConsumed: () -> Unit = {},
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

    val detail = (state as? Loadable.Ready)?.value
    val seasons = detail?.seasons.orEmpty()
    val episodesByKey = remember(continueWatching) {
        continueWatching.filter { it.isEpisode }.associateBy { it.key }
    }
    val lastWatched = remember(continueWatching, series.providerId) {
        continueWatching
            .filter { it.isEpisode && it.seriesProviderId == series.providerId }
            .maxByOrNull { it.updatedAtMillis }
    }
    val lastWatchedId = lastWatched?.key?.substringAfter(':')

    LaunchedEffect(detail?.id) {
        if (selectedSeason == null) {
            selectedSeason = lastWatched?.seasonNumber ?: seasons.firstOrNull()?.number
        }
    }

    // "Continue watching" opens the series and starts the saved episode once.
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

    val lastWatchedEpisode = detail?.seasons
        ?.asSequence()
        ?.flatMap { it.episodes.asSequence() }
        ?.firstOrNull { it.id == lastWatchedId }
    val firstEpisode = detail?.seasons?.firstOrNull()?.episodes?.firstOrNull()
    val resumeEpisode = lastWatchedEpisode ?: firstEpisode

    val context = LocalContext.current
    val resumeLabel = if (lastWatched != null && lastWatchedEpisode != null) {
        val season = lastWatched.seasonNumber
        val number = lastWatched.episodeNumber
        val label = if (season != null && number != null) {
            context.getString(R.string.episode_short_label, season, number)
        } else {
            lastWatched.episodeTitle.orEmpty().ifBlank {
                context.getString(R.string.episode_fallback)
            }
        }
        stringResource(R.string.series_resume, label)
    } else {
        stringResource(R.string.series_play_first)
    }
    val favoriteDescription = stringResource(
        if (favorite) R.string.favorite_remove else R.string.favorite_add,
    )
    val plot = series.plot?.takeIf { it.isNotBlank() }
        ?: detail?.plot?.takeIf { it.isNotBlank() }
    val cover = detail?.coverUrl ?: series.coverUrl

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("mobile_series_detail"),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "header") {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        modifier = Modifier
                            .width(104.dp)
                            .height(156.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceDark),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!cover.isNullOrBlank()) {
                            AsyncImage(
                                model = cover,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(
                                text = series.name.trim().take(1).uppercase().ifEmpty { "?" },
                                style = MaterialTheme.typography.headlineLarge,
                                color = TextMuted,
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = series.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = series.groupTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        val meta = listOfNotNull(
                            series.year?.takeIf { it.isNotBlank() },
                            formatRating(series.rating)?.let { "★ $it" },
                            detail?.let {
                                pluralStringResource(
                                    R.plurals.series_season_count,
                                    it.seasons.size,
                                    it.seasons.size,
                                )
                            },
                            detail?.let {
                                pluralStringResource(
                                    R.plurals.series_episode_count,
                                    it.episodeCount,
                                    it.episodeCount,
                                )
                            },
                        ).joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (detail != null && resumeEpisode != null) {
                                        onPlay(PlaybackRequests.episode(detail, resumeEpisode))
                                    }
                                },
                                enabled = detail != null && resumeEpisode != null,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mobile_series_resume"),
                            ) {
                                Text(
                                    text = resumeLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = onToggleFavorite,
                                modifier = Modifier.semantics {
                                    contentDescription = favoriteDescription
                                },
                            ) {
                                Text(if (favorite) "★" else "☆")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = plot ?: stringResource(R.string.series_no_plot),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        when (val current = state) {
            Loadable.Loading -> item(key = "loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                ) {
                    LoadingPane(
                        message = stringResource(R.string.series_loading),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            is Loadable.Failed -> item(key = "error") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                ) {
                    ErrorPane(
                        title = stringResource(R.string.series_error),
                        message = current.message.text(),
                        hint = stringResource(R.string.series_error_hint),
                        onRetry = viewModel::retry,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            is Loadable.Ready -> {
                val loaded = current.value
                if (loaded.seasons.isEmpty()) {
                    item(key = "empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                        ) {
                            EmptyPane(
                                message = stringResource(R.string.series_no_episodes),
                                hint = stringResource(R.string.series_no_episodes_hint),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                } else {
                    item(key = "seasons") {
                        Column {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(loaded.seasons, key = { it.number }) { season ->
                                    FilterChip(
                                        selected = (selectedSeason ?: loaded.seasons.first().number) ==
                                            season.number,
                                        onClick = { selectedSeason = season.number },
                                        label = { Text(season.name) },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }

                    val season = loaded.seasons
                        .firstOrNull { it.number == selectedSeason }
                        ?: loaded.seasons.first()

                    if (season.episodes.isEmpty()) {
                        item(key = "season_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                            ) {
                                EmptyPane(
                                    message = stringResource(R.string.season_empty),
                                    hint = stringResource(R.string.season_empty_hint),
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    } else {
                        items(season.episodes, key = { it.id }) { episode ->
                            MobileEpisodeRow(
                                episode = episode,
                                entry = episodesByKey["series_ep:${episode.id}"],
                                lastWatched = episode.id == lastWatchedId,
                                onClick = {
                                    onPlay(PlaybackRequests.episode(loaded, episode))
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileEpisodeRow(
    episode: Episode,
    entry: ContinueWatchingEntry?,
    lastWatched: Boolean,
    onClick: () -> Unit,
) {
    val minutesLeft = entry
        ?.takeIf { it.durationMs > it.positionMs }
        ?.let { ((it.durationMs - it.positionMs) / 60_000).coerceAtLeast(1) }
    val runtime = episode.duration?.takeIf { it.isNotBlank() }
        ?.let { formatRuntimeLabel(it) ?: it }
        ?: stringResource(R.string.episode_duration_unknown)
    val meta = listOfNotNull(
        runtime,
        minutesLeft?.let { stringResource(R.string.home_minutes_left, it) },
    ).joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("mobile_episode_${episode.id}"),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = episodeLabel(episode.season, episode.number),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = Accent,
            modifier = Modifier.width(64.dp),
        )

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                when {
                    lastWatched && entry != null ->
                        EpisodeBadge(stringResource(R.string.episode_last_watched))

                    entry != null ->
                        EpisodeBadge(stringResource(R.string.episode_started))
                }
            }

            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
            )

            entry?.let { watched ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(SurfaceDark),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(watched.progress.coerceIn(0f, 1f))
                            .background(Accent),
                    )
                }
            }

            episode.plot?.takeIf { it.isNotBlank() }?.let { plot ->
                Text(
                    text = plot,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }

        Text(
            text = "▶",
            style = MaterialTheme.typography.bodyMedium,
            color = Accent,
            modifier = Modifier.padding(start = 10.dp, top = 2.dp),
        )
    }
}

@Composable
private fun EpisodeBadge(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = Accent,
        maxLines = 1,
        modifier = Modifier
            .padding(start = 8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Accent.copy(alpha = 0.16f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
