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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.MetaChipRow
import com.northstream.tv.ui.components.ProgressTrack
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.SeriesDetailViewModel
import com.northstream.tv.ui.library.SeriesDetailViewModelFactory
import com.northstream.tv.ui.library.episodeLabel
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.formatRuntimeLabel
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.TextSecondary
import com.northstream.tv.ui.theme.Type

/**
 * Phone series view: cover and metadata at the top, a primary resume action, the season as a chip
 * row, and the episodes as touch cards.
 *
 * It keeps the TV flow's behaviour — resume the last watched episode, mark it, start a requested
 * episode once, and play through the same [SeriesDetailViewModel] — without the receiver's
 * focus-driven header.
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
    /** Poster and facts beside the plot and the actions; see [mobileLayoutFor]. */
    wide: Boolean = false,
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
    val metaChips = listOfNotNull(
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
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("mobile_series_detail"),
        contentPadding = PaddingValues(bottom = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        item(key = "header") {
            if (wide) {
                // Two panes: the cover and the facts on the left, the plot and the actions where a
                // reader's eye lands next. The episode list below uses the full width.
                Row(
                    modifier = Modifier.padding(start = Space.lg, end = Space.lg, top = Space.sm),
                    horizontalArrangement = Arrangement.spacedBy(Space.xl),
                ) {
                    SeriesIdentity(
                        name = series.name,
                        groupTitle = series.groupTitle,
                        cover = cover,
                        chips = metaChips,
                        stacked = true,
                        modifier = Modifier.width(240.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(Space.md),
                    ) {
                        SeriesActions(
                            resumeLabel = resumeLabel,
                            enabled = detail != null && resumeEpisode != null,
                            favorite = favorite,
                            favoriteDescription = favoriteDescription,
                            onResume = {
                                if (detail != null && resumeEpisode != null) {
                                    onPlay(PlaybackRequests.episode(detail, resumeEpisode))
                                }
                            },
                            onToggleFavorite = onToggleFavorite,
                        )
                        SeriesPlot(plot = plot, maxLines = 10)
                    }
                }
            } else Column(modifier = Modifier.padding(start = Space.lg, end = Space.lg, top = Space.sm)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
                    Box(
                        modifier = Modifier
                            .width(118.dp)
                            .height(177.dp)
                            .clip(RoundedCornerShape(Radius.lg))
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
                                style = Type.title,
                                color = TextMuted,
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = series.groupTitle.uppercase(),
                            style = Type.eyebrow,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(Space.xs))
                        Text(
                            text = series.name,
                            style = Type.headline,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(Space.sm))
                        MetaChipRow(
                            values = listOf(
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
                            ),
                            highlightFirst = true,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(Space.lg))

                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    TvButton(
                        label = resumeLabel,
                        onClick = {
                            if (detail != null && resumeEpisode != null) {
                                onPlay(PlaybackRequests.episode(detail, resumeEpisode))
                            }
                        },
                        enabled = detail != null && resumeEpisode != null,
                        variant = ButtonVariant.PRIMARY,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mobile_series_resume"),
                    )
                    TvButton(
                        label = if (favorite) "★" else "☆",
                        onClick = onToggleFavorite,
                        variant = ButtonVariant.GHOST,
                        modifier = Modifier.semantics {
                            contentDescription = favoriteDescription
                        },
                    )
                }

                Spacer(modifier = Modifier.height(Space.md))

                Text(
                    text = plot ?: stringResource(R.string.series_no_plot),
                    style = Type.body.copy(color = TextSecondary),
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
                                contentPadding = PaddingValues(horizontal = Space.lg),
                                horizontalArrangement = Arrangement.spacedBy(Space.sm),
                            ) {
                                items(loaded.seasons, key = { it.number }) { season ->
                                    MobileFilterChip(
                                        selected = (selectedSeason ?: loaded.seasons.first().number) ==
                                            season.number,
                                        label = season.name,
                                        onClick = { selectedSeason = season.number },
                                    )
                                }
                            }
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
            .padding(horizontal = Space.md)
            .clip(RoundedCornerShape(Radius.md))
            .background(SurfaceDark.copy(alpha = 0.55f))
            .mobileFocusRing(RoundedCornerShape(Radius.md))
            .clickable(onClick = onClick)
            .padding(horizontal = Space.md, vertical = Space.md)
            .testTag("mobile_episode_${episode.id}"),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = episodeLabel(episode.season, episode.number),
            style = Type.numeric.copy(color = Accent),
            modifier = Modifier.width(52.dp),
        )

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = episode.title,
                    style = Type.cardTitle,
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
                style = Type.caption,
                color = TextMuted,
                maxLines = 1,
            )

            entry?.let { watched ->
                Spacer(modifier = Modifier.height(Space.xs))
                ProgressTrack(progress = watched.progress, height = 3)
            }

            episode.plot?.takeIf { it.isNotBlank() }?.let { plot ->
                Text(
                    text = plot,
                    style = Type.caption,
                    color = TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = Space.xs),
                )
            }
        }

        Box(
            modifier = Modifier
                .padding(start = Space.sm)
                .size(32.dp)
                .clip(RoundedCornerShape(Radius.pill))
                .background(Accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "▶", style = Type.caption.copy(color = Accent))
        }
    }
}

/**
 * Cover and facts as one block: stacked under each other in the wide detail pane, side by side on
 * a phone. Same artwork, same chip row, only the arrangement changes with the window.
 */
@Composable
private fun SeriesIdentity(
    name: String,
    groupTitle: String,
    cover: String?,
    chips: List<String>,
    stacked: Boolean,
    modifier: Modifier = Modifier,
) {
    if (stacked) {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Space.md)) {
            SeriesCover(cover = cover, name = name, width = 200.dp, height = 300.dp)
            SeriesTitle(name = name, groupTitle = groupTitle, chips = chips)
        }
    } else {
        Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
            SeriesCover(cover = cover, name = name, width = 118.dp, height = 177.dp)
            SeriesTitle(
                name = name,
                groupTitle = groupTitle,
                chips = chips,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SeriesCover(
    cover: String?,
    name: String,
    width: Dp,
    height: Dp,
) {
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(Radius.lg))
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
                text = name.trim().take(1).uppercase().ifEmpty { "?" },
                style = Type.title,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun SeriesTitle(
    name: String,
    groupTitle: String,
    chips: List<String>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = groupTitle.uppercase(),
            style = Type.eyebrow,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(Space.xs))
        Text(
            text = name,
            style = Type.headline,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(Space.sm))
        MetaChipRow(values = chips, highlightFirst = true)
    }
}

@Composable
private fun SeriesActions(
    resumeLabel: String,
    enabled: Boolean,
    favorite: Boolean,
    favoriteDescription: String,
    onResume: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        TvButton(
            label = resumeLabel,
            onClick = onResume,
            enabled = enabled,
            variant = ButtonVariant.PRIMARY,
            modifier = Modifier
                .weight(1f)
                .testTag("mobile_series_resume"),
        )
        TvButton(
            label = if (favorite) "★" else "☆",
            onClick = onToggleFavorite,
            variant = ButtonVariant.GHOST,
            modifier = Modifier.semantics {
                contentDescription = favoriteDescription
            },
        )
    }
}

@Composable
private fun SeriesPlot(plot: String?, maxLines: Int) {
    Text(
        text = plot ?: stringResource(R.string.series_no_plot),
        style = Type.body.copy(color = TextSecondary),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun EpisodeBadge(text: String) {
    val shape = RoundedCornerShape(Radius.xs)
    Text(
        text = text,
        style = Type.eyebrow.copy(fontSize = 9.sp, letterSpacing = 1.sp),
        color = Accent,
        maxLines = 1,
        modifier = Modifier
            .padding(start = Space.sm)
            .clip(shape)
            .background(Accent.copy(alpha = 0.14f))
            .padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

