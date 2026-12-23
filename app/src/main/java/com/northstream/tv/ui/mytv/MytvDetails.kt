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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.Season
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.SeriesDetailViewModel
import com.northstream.tv.ui.library.SeriesDetailViewModelFactory
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.ratingValue
import kotlin.math.roundToInt

// --- Shared detail pieces ----------------------------------------------------------------------

private val DETAIL_TABS_MOVIE = listOf(
    R.string.mytv_tab_trailer,
    R.string.mytv_tab_cast,
    R.string.mytv_tab_media,
    R.string.mytv_tab_detail,
)

private val DETAIL_TABS_SERIES = listOf(
    R.string.mytv_tab_episodes,
    R.string.mytv_tab_trailer,
    R.string.mytv_tab_cast,
    R.string.mytv_tab_media,
    R.string.mytv_tab_detail,
)

@Composable
internal fun MytvDetailTabs(
    tabs: List<Int>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        tabs.forEachIndexed { index, label ->
            MytvTextTab(
                label = stringResource(label),
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
                modifier = Modifier.testTag("mytv_detail_tab_$index"),
            )
        }
    }
}

@Composable
internal fun MytvBackdropHeader(
    imageUrl: String?,
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    height: Int = 250,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height.dp)
            .background(Color(0xFF0E0E10)),
    ) {
        if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Fades the artwork into the pure black page, like the original.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0x22000000),
                        0.45f to Color(0x66000000),
                        0.82f to Color(0xE6000000),
                        1.0f to MytvColors.Black,
                    ),
                ),
        )
        MytvIconButton(
            icon = MytvIcons.Back,
            description = stringResource(R.string.back),
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 6.dp, top = 6.dp)
                .testTag("mytv_detail_back"),
        )
        Text(
            text = title,
            style = MytvType.detailTitle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        )
    }
}

/** "2026 • Äventyr / Skräck / Thriller" in light text. */
@Composable
private fun MetaLine(year: String?, genre: String?) {
    val parts = listOfNotNull(
        year?.takeIf { it.isNotBlank() },
        genre?.takeIf { it.isNotBlank() },
    )
    if (parts.isEmpty()) return
    Text(
        text = parts.joinToString(" • "),
        style = MytvType.body.copy(color = MytvColors.TextSecondary, fontSize = 14.sp),
    )
}

/** Green TMDB rectangle, rating percentage and runtime ("60% • 1t 44m"). */
@Composable
private fun TmdbLine(rating: String?, runtime: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(3.dp))
                .background(MytvColors.Green)
                .padding(horizontal = 5.dp, vertical = 2.dp),
        ) {
            Text(
                text = "TMDB",
                style = MytvType.caption.copy(
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 0.4.sp,
                ),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        val percent = ratingValue(rating)?.let { (it * 10f).roundToInt() }
        val parts = listOfNotNull(
            percent?.let { "$it%" },
            runtime?.takeIf { it.isNotBlank() },
        )
        if (parts.isNotEmpty()) {
            Text(
                text = parts.joinToString(" • "),
                style = MytvType.body.copy(
                    color = MytvColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
    }
}

/** Big white "Titta på" pill and the round dark favourite star beside it. */
@Composable
private fun DetailActions(
    favorite: Boolean,
    enabled: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MytvPillButton(
            label = stringResource(R.string.mytv_watch),
            onClick = onPlay,
            leadingIcon = MytvIcons.Play,
            enabled = enabled,
            style = MytvPillStyle.WHITE,
            modifier = Modifier
                .weight(1f)
                .testTag("mytv_detail_play"),
        )
        MytvRoundButton(
            icon = if (favorite) MytvIcons.StarFilled else MytvIcons.StarOutline,
            description = stringResource(
                if (favorite) R.string.favorite_remove else R.string.favorite_add,
            ),
            onClick = onToggleFavorite,
            background = MytvColors.CardRaised,
            tint = if (favorite) MytvColors.Accent else MytvColors.TextPrimary,
            modifier = Modifier.testTag("mytv_detail_favorite"),
        )
    }
}

/** Grey plot cut short with a white "… Mer" that opens the whole text. */
@Composable
private fun ExpandablePlot(text: String?, modifier: Modifier = Modifier) {
    val plot = text?.trim().orEmpty()
    if (plot.isEmpty()) return
    var expanded by remember(plot) { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = plot,
            style = MytvType.body.copy(color = MytvColors.TextSecondary, lineHeight = 21.sp),
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (plot.length > 90 || plot.count { it == '\n' } >= 2) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(if (expanded) R.string.mytv_show_less else R.string.mytv_more),
                style = MytvType.body.copy(
                    color = MytvColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .mytvFocus(RoundedCornerShape(4.dp))
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(vertical = 12.dp)
                    .testTag("mytv_plot_more"),
            )
        }
    }
}

@Composable
private fun DetailTabMessage(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 34.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = MytvType.body, color = MytvColors.TextMuted)
    }
}

@Composable
private fun MediaTab(imageUrl: String?, title: String) {
    val url = imageUrl?.takeIf { it.isNotBlank() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(170.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF141416)),
            )
        } else {
            Text(text = stringResource(R.string.mytv_no_media), style = MytvType.caption)
        }
    }
}

// --- Movie detail ------------------------------------------------------------------------------

@Composable
fun MytvMovieDetailScreen(
    movie: Movie,
    plot: String?,
    resumePositionMs: Long,
    resumeDurationMs: Long,
    favorite: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by remember(movie.id) { mutableStateOf(0) }
    val runtime = mytvDurationText(movie.duration)
    val rating = formatRating(movie.rating)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_movie_detail"),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "header") {
            MytvBackdropHeader(
                imageUrl = movie.logoUrl,
                title = movie.name,
                onBack = onBack,
            )
        }
        item(key = "meta") {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetaLine(year = movie.year, genre = movie.genre ?: movie.groupTitle.takeIf { it != "—" })
                TmdbLine(rating = rating, runtime = runtime)
                Spacer(modifier = Modifier.height(2.dp))
                DetailActions(
                    favorite = favorite,
                    enabled = true,
                    onPlay = onPlay,
                    onToggleFavorite = onToggleFavorite,
                )
                if (resumePositionMs > 0) {
                    Text(
                        text = stringResource(
                            R.string.mytv_resume_info,
                            formatMytvClock(resumePositionMs, alwaysHours = false),
                        ),
                        style = MytvType.caption.copy(color = MytvColors.Accent),
                    )
                }
                ExpandablePlot(text = plot, modifier = Modifier.padding(top = 2.dp))
                MytvDetailTabs(
                    tabs = DETAIL_TABS_MOVIE,
                    selectedIndex = tab,
                    onSelect = { tab = it },
                )
            }
        }
        item(key = "tab") {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                when (tab) {
                    0 -> DetailTabMessage(stringResource(R.string.mytv_no_trailer))
                    1 -> DetailTabMessage(stringResource(R.string.mytv_no_cast))
                    2 -> MediaTab(imageUrl = movie.logoUrl, title = movie.name)
                    else -> Column(modifier = Modifier.padding(top = 8.dp)) {
                        MytvInfoRow(stringResource(R.string.mytv_info_title), movie.name)
                        movie.year?.takeIf { it.isNotBlank() }?.let {
                            MytvInfoRow(stringResource(R.string.info_year), it)
                        }
                        movie.genre?.takeIf { it.isNotBlank() }?.let {
                            MytvInfoRow(stringResource(R.string.info_genre), it)
                        }
                        rating?.let {
                            MytvInfoRow(stringResource(R.string.info_rating), it)
                        }
                        runtime?.let {
                            MytvInfoRow(stringResource(R.string.info_runtime), it)
                        }
                        movie.groupTitle.takeIf { it.isNotBlank() }?.let {
                            MytvInfoRow(stringResource(R.string.info_category), it)
                        }
                    }
                }
            }
        }
    }
}

// --- Series detail -----------------------------------------------------------------------------

@Composable
fun MytvSeriesDetailScreen(
    source: PlaylistSource,
    series: SeriesSummary,
    repository: ContentRepository,
    continueWatching: List<ContinueWatchingEntry>,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    autoplayEpisodeId: String? = null,
    onAutoplayConsumed: () -> Unit = {},
) {
    val viewModel: SeriesDetailViewModel = viewModel(
        key = "mytv_series_detail_${series.id}",
        factory = remember(series.id, repository) {
            SeriesDetailViewModelFactory(source, series, repository)
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()

    var selectedTab by remember(series.id) { mutableStateOf(0) }
    var selectedSeason by remember(series.id) { mutableStateOf<Int?>(null) }
    var seasonMenuOpen by remember(series.id) { mutableStateOf(false) }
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

    val lastWatchedEpisode = detail?.seasons
        ?.asSequence()
        ?.flatMap { it.episodes.asSequence() }
        ?.firstOrNull { it.id == lastWatchedId }
    val firstEpisode = detail?.seasons?.firstOrNull()?.episodes?.firstOrNull()
    val resumeEpisode = lastWatchedEpisode ?: firstEpisode
    val rating = formatRating(series.rating ?: detail?.rating)
    val genre = detail?.genre ?: series.groupTitle.takeIf { it.isNotBlank() && it != "—" }
    val totalRuntime = detail?.let { totalRuntimeText(it) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_series_detail"),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "header") {
            MytvBackdropHeader(
                imageUrl = detail?.coverUrl ?: series.coverUrl,
                title = series.name,
                onBack = onBack,
            )
        }
        item(key = "meta") {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetaLine(year = series.year, genre = genre)
                TmdbLine(rating = rating, runtime = totalRuntime)
                Spacer(modifier = Modifier.height(2.dp))
                DetailActions(
                    favorite = favorite,
                    enabled = detail != null && resumeEpisode != null,
                    onPlay = {
                        if (detail != null && resumeEpisode != null) {
                            onPlay(PlaybackRequests.episode(detail, resumeEpisode))
                        }
                    },
                    onToggleFavorite = onToggleFavorite,
                )
                ExpandablePlot(
                    text = series.plot?.takeIf { it.isNotBlank() } ?: detail?.plot,
                    modifier = Modifier.padding(top = 2.dp),
                )
                MytvDetailTabs(
                    tabs = DETAIL_TABS_SERIES,
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }
        }

        when (selectedTab) {
            0 -> {
                when (val current = state) {
                    Loadable.Loading -> item(key = "loading") {
                        Box(modifier = Modifier.fillMaxWidth().height(200.dp)) {
                            MytvLoading(message = stringResource(R.string.series_loading))
                        }
                    }

                    is Loadable.Failed -> item(key = "error") {
                        Box(modifier = Modifier.fillMaxWidth().height(220.dp)) {
                            MytvError(
                                title = stringResource(R.string.series_error),
                                message = current.message.text(),
                                onRetry = viewModel::retry,
                            )
                        }
                    }

                    is Loadable.Ready -> {
                        val loaded = current.value
                        if (loaded.seasons.isEmpty()) {
                            item(key = "no_episodes") {
                                DetailTabMessage(stringResource(R.string.series_no_episodes))
                            }
                        } else {
                            item(key = "season") {
                                SeasonSelector(
                                    season = loaded.seasons.firstOrNull { it.number == selectedSeason }
                                        ?: loaded.seasons.first(),
                                    seasons = loaded.seasons,
                                    open = seasonMenuOpen,
                                    onOpenChange = { seasonMenuOpen = it },
                                    onSelect = { number ->
                                        selectedSeason = number
                                        seasonMenuOpen = false
                                    },
                                )
                            }
                            val season = loaded.seasons
                                .firstOrNull { it.number == selectedSeason }
                                ?: loaded.seasons.first()
                            if (season.episodes.isEmpty()) {
                                item(key = "season_empty") {
                                    DetailTabMessage(stringResource(R.string.season_empty))
                                }
                            } else {
                                items(season.episodes, key = { it.id }) { episode ->
                                    EpisodeRow(
                                        series = loaded,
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

            1 -> item(key = "trailer") { DetailTabMessage(stringResource(R.string.mytv_no_trailer)) }
            2 -> item(key = "cast") { DetailTabMessage(stringResource(R.string.mytv_no_cast)) }
            3 -> item(key = "media") {
                MediaTab(imageUrl = detail?.coverUrl ?: series.coverUrl, title = series.name)
            }

            else -> item(key = "detail") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    MytvInfoRow(stringResource(R.string.mytv_info_title), series.name)
                    series.year?.takeIf { it.isNotBlank() }?.let {
                        MytvInfoRow(stringResource(R.string.info_year), it)
                    }
                    genre?.let { MytvInfoRow(stringResource(R.string.info_genre), it) }
                    rating?.let { MytvInfoRow(stringResource(R.string.info_rating), it) }
                    detail?.seasons?.size?.let {
                        MytvInfoRow(
                            stringResource(R.string.mytv_info_seasons),
                            it.toString(),
                        )
                    }
                    detail?.episodeCount?.let {
                        MytvInfoRow(
                            stringResource(R.string.mytv_info_episodes),
                            it.toString(),
                        )
                    }
                    totalRuntime?.let {
                        MytvInfoRow(stringResource(R.string.info_runtime), it)
                    }
                    series.groupTitle.takeIf { it.isNotBlank() }?.let {
                        MytvInfoRow(stringResource(R.string.info_category), it)
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonSelector(
    season: Season,
    seasons: List<Season>,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    onSelect: (Int) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .mytvFocus(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button) { onOpenChange(!open) }
                .padding(horizontal = 6.dp, vertical = 8.dp)
                .testTag("mytv_season_selector"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.mytv_season_number, season.number),
                style = MytvType.tab.copy(fontWeight = FontWeight.SemiBold),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = MytvIcons.ChevronDown,
                contentDescription = stringResource(R.string.mytv_choose_season),
                tint = MytvColors.TextPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { onOpenChange(false) }) {
            seasons.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.mytv_season_number, item.number),
                            style = MytvType.body.copy(
                                color = if (item.number == season.number) {
                                    MytvColors.Accent
                                } else {
                                    MytvColors.TextPrimary
                                },
                            ),
                        )
                    },
                    onClick = { onSelect(item.number) },
                )
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    series: SeriesDetail,
    episode: Episode,
    entry: ContinueWatchingEntry?,
    lastWatched: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .mytvFocus(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("mytv_episode_${episode.id}"),
        verticalAlignment = Alignment.Top,
    ) {
        // 16:9 thumbnail on the left. Provider episodes carry no still image, so the series cover
        // is the fallback artwork (not invented).
        Box(
            modifier = Modifier
                .width(124.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF18181A)),
            contentAlignment = Alignment.Center,
        ) {
            val thumb = series.coverUrl
            if (!thumb.isNullOrBlank()) {
                AsyncImage(
                    model = thumb,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x99000000)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MytvIcons.Play,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
            entry?.takeIf { it.progress > 0f }?.let { watched ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x66FFFFFF)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(watched.progress.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(MytvColors.Red),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "S${episode.season}A${episode.number} ${episode.title}",
                    style = MytvType.cardTitle.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (lastWatched) {
                    Text(
                        text = stringResource(R.string.episode_last_watched),
                        style = MytvType.caption.copy(
                            fontSize = 9.sp,
                            color = MytvColors.Accent,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                        ),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            episode.plot?.takeIf { it.isNotBlank() }?.let { plot ->
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = plot,
                    style = MytvType.caption,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// --- Formatting helpers ------------------------------------------------------------------------

internal fun runtimeMinutes(raw: String?): Int? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    if (value.contains(':')) {
        val parts = value.split(':').map { it.trim().toIntOrNull() }
        if (parts.any { it == null }) return null
        return when (parts.size) {
            3 -> parts[0]!! * 60 + parts[1]!!
            2 -> parts[0]!!
            else -> null
        }
    }
    if (value.all { it.isDigit() }) {
        return if (value.length >= 4) value.toInt() / 60 else value.toInt()
    }
    return null
}

/** "1t 44m" style runtime, matching the original's compact form. */
internal fun mytvDurationText(raw: String?): String? {
    val minutes = runtimeMinutes(raw) ?: return raw?.trim()?.takeIf { it.isNotEmpty() }
    if (minutes <= 0) return null
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours > 0 && rest > 0 -> "${hours}t ${rest}m"
        hours > 0 -> "${hours}t"
        else -> "${rest}m"
    }
}

private fun totalRuntimeText(detail: SeriesDetail): String? {
    val total = detail.seasons
        .asSequence()
        .flatMap { it.episodes.asSequence() }
        .mapNotNull { runtimeMinutes(it.duration) }
        .sum()
    if (total <= 0) return null
    val days = total / (24 * 60)
    val hours = (total % (24 * 60)) / 60
    val minutes = total % 60
    return when {
        days > 0 && hours > 0 -> "${days}d ${hours}t"
        days > 0 -> "${days}d"
        hours > 0 && minutes > 0 -> "${hours}t ${minutes}m"
        hours > 0 -> "${hours}t"
        else -> "${minutes}m"
    }
}

/** Player-style clock: "02:29:02" (always hours and two digits) or "29:02" when asked. */
internal fun formatMytvClock(millis: Long, alwaysHours: Boolean = true): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0 || alwaysHours) {
        "%02d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
