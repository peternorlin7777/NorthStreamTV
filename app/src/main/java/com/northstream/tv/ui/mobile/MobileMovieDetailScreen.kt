package com.northstream.tv.ui.mobile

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.data.model.Movie
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.MetaChipRow
import com.northstream.tv.ui.components.ProgressTrack
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.formatRuntimeLabel
import com.northstream.tv.ui.player.formatClock
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextSecondary
import com.northstream.tv.ui.theme.Type

/**
 * Movie view: poster and title, the metadata as chips, the plot and the saved position — and one
 * clear primary action.
 *
 * On a phone this is one scrolling column. On a tablet ([wide], from [mobileLayoutFor]) the same
 * content splits in two: the cover and the facts on the left, the description and the actions on
 * the right, so a landscape screen is not a phone column with empty space either side. Both
 * layouts read the same data and start playback through the same
 * [com.northstream.tv.data.playback.PlaybackRequests] call the TV detail pane uses.
 */
@Composable
fun MobileMovieDetailScreen(
    movie: Movie,
    resumePositionMs: Long,
    resumeDurationMs: Long,
    favorite: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
) {
    BackHandler(onBack = onBack)

    val year = movie.year?.takeIf { it.isNotBlank() }
    val genre = movie.genre?.takeIf { it.isNotBlank() }
    val runtime = formatRuntimeLabel(movie.duration)
    val rating = formatRating(movie.rating)
    val resumable = resumePositionMs > 0 &&
        (resumeDurationMs <= 0 || resumePositionMs < resumeDurationMs - 60_000)
    val chips = listOf(
        year,
        genre,
        runtime,
        rating?.let { "★ $it" },
    )

    val playLabel = if (resumable) {
        stringResource(R.string.movie_resume_from, formatClock(resumePositionMs))
    } else {
        stringResource(R.string.movie_play)
    }

    if (wide) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .testTag("mobile_movie_detail"),
            horizontalArrangement = Arrangement.spacedBy(Space.xl),
        ) {
            Column(
                modifier = Modifier
                    .width(300.dp)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(start = Space.lg, top = Space.sm, bottom = Space.xxl),
                verticalArrangement = Arrangement.spacedBy(Space.md),
            ) {
                MovieCover(movie = movie, width = 220.dp, height = 330.dp)
                Text(
                    text = movie.groupTitle.uppercase(),
                    style = Type.eyebrow,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = movie.name,
                    style = Type.headline,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                MetaChipRow(values = chips, highlightFirst = true)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(end = Space.lg, top = Space.sm, bottom = Space.xxl),
                verticalArrangement = Arrangement.spacedBy(Space.lg),
            ) {
                MobilePrimaryAction(
                    label = playLabel,
                    onClick = onPlay,
                    modifier = Modifier.testTag("mobile_movie_play"),
                )
                MovieFavoriteAction(favorite = favorite, onToggleFavorite = onToggleFavorite)
                if (resumable) {
                    MovieResumeCard(
                        resumePositionMs = resumePositionMs,
                        resumeDurationMs = resumeDurationMs,
                    )
                }
                MoviePlotCard(movie = movie)
            }
        }
    } else {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .testTag("mobile_movie_detail"),
            contentPadding = PaddingValues(
                start = Space.lg,
                end = Space.lg,
                top = Space.sm,
                bottom = Space.xxl,
            ),
            verticalArrangement = Arrangement.spacedBy(Space.lg),
        ) {
            item(key = "header") {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
                    MovieCover(movie = movie, width = 124.dp, height = 186.dp)

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = movie.groupTitle.uppercase(),
                            style = Type.eyebrow,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(Space.xs))
                        Text(
                            text = movie.name,
                            style = Type.headline,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(Space.md))
                        MetaChipRow(values = chips, highlightFirst = true)
                    }
                }
            }

            item(key = "play") {
                MobilePrimaryAction(
                    label = playLabel,
                    onClick = onPlay,
                    modifier = Modifier.testTag("mobile_movie_play"),
                )
            }

            item(key = "favourite") {
                MovieFavoriteAction(favorite = favorite, onToggleFavorite = onToggleFavorite)
            }

            if (resumable) {
                item(key = "resume") {
                    MovieResumeCard(
                        resumePositionMs = resumePositionMs,
                        resumeDurationMs = resumeDurationMs,
                    )
                }
            }

            item(key = "plot") {
                MoviePlotCard(movie = movie)
            }
        }
    }
}

@Composable
private fun MovieCover(
    movie: Movie,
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
        if (!movie.logoUrl.isNullOrBlank()) {
            AsyncImage(
                model = movie.logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = movie.name.trim().take(1).uppercase().ifEmpty { "?" },
                style = Type.title,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun MovieFavoriteAction(
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
) {
    TvButton(
        label = stringResource(
            if (favorite) R.string.guide_favorite_on else R.string.guide_favorite_off,
        ),
        onClick = onToggleFavorite,
        variant = ButtonVariant.GHOST,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MovieResumeCard(
    resumePositionMs: Long,
    resumeDurationMs: Long,
) {
    MobileCard {
        Text(
            text = buildString {
                append(
                    stringResource(
                        R.string.movie_resume_progress,
                        formatClock(resumePositionMs),
                    ),
                )
                if (resumeDurationMs > 0) {
                    append(
                        stringResource(
                            R.string.movie_resume_of,
                            formatClock(resumeDurationMs),
                        ),
                    )
                }
            },
            style = Type.caption.copy(color = Accent),
        )
        if (resumeDurationMs > 0) {
            ProgressTrack(
                progress = (resumePositionMs.toFloat() / resumeDurationMs).coerceIn(0f, 1f),
            )
        }
    }
}

@Composable
private fun MoviePlotCard(movie: Movie) {
    MobileCard {
        Text(
            text = movie.plot?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.movie_no_plot),
            style = Type.body.copy(color = TextSecondary),
        )
    }
}
