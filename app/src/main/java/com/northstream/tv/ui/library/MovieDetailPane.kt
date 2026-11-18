package com.northstream.tv.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.data.model.Movie
import com.northstream.tv.ui.components.ChannelLogo
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.components.InfoLine
import com.northstream.tv.ui.components.MetaChipRow
import com.northstream.tv.ui.components.ProgressTrack
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.player.formatClock
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

/**
 * Movie information view: poster, title, metadata, description and playback.
 *
 * Playback starts here rather than from the grid, so the viewer can read the plot, see the saved
 * position and decide to continue before anything is streamed. Only metadata the provider sent is
 * shown — a missing year or genre leaves the row out instead of guessing.
 */
@Composable
fun MovieDetailPane(
    movie: Movie,
    resumePositionMs: Long,
    resumeDurationMs: Long,
    favorite: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    focusRestore: FocusRestoreRequest = FocusRestoreRequest(),
    modifier: Modifier = Modifier,
) {
    val playFocus = remember { FocusRequester() }
    var focusGranted by remember { mutableStateOf(false) }

    LaunchedEffect(focusRestore.token, movie.id) {
        if (!focusGranted) focusGranted = playFocus.requestFocusWhenReady()
    }

    BackHandler(onBack = onBack)

    val year = movie.year?.takeIf { it.isNotBlank() }
    val genre = movie.genre?.takeIf { it.isNotBlank() }
    val runtime = formatRuntimeLabel(movie.duration)
    val rating = formatRating(movie.rating)
    val resumable = resumePositionMs > 0 &&
        (resumeDurationMs <= 0 || resumePositionMs < resumeDurationMs - 60_000)

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(SurfaceDark.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(24.dp)
            .testTag("movie_detail"),
        horizontalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        Box(
            modifier = Modifier
                .width(210.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(10.dp))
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
                ChannelLogo(
                    logoUrl = null,
                    name = movie.name,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                )
            }
        }

        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            Text(
                text = movie.name,
                style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("movie_detail_title"),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = movie.groupTitle,
                style = TextStyle(fontSize = 13.sp, color = Accent),
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(10.dp))
            MetaChipRow(
                values = listOf(year, genre, runtime, rating?.let { "★ $it" }),
                highlightFirst = true,
            )

            Spacer(modifier = Modifier.height(16.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                year?.let { InfoLine(label = stringResource(R.string.info_year), value = it) }
                genre?.let { InfoLine(label = stringResource(R.string.info_genre), value = it) }
                runtime?.let { InfoLine(label = stringResource(R.string.info_runtime), value = it) }
                rating?.let {
                    InfoLine(label = stringResource(R.string.info_rating), value = "★ $it")
                }
                InfoLine(
                    label = stringResource(R.string.info_category),
                    value = movie.groupTitle,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = movie.plot?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.movie_no_plot),
                style = TextStyle(fontSize = 14.sp, color = TextMuted),
                maxLines = 7,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("movie_detail_plot"),
            )

            if (resumable) {
                Spacer(modifier = Modifier.height(14.dp))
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
                    style = TextStyle(fontSize = 12.sp, color = Accent),
                    modifier = Modifier.testTag("movie_detail_resume"),
                )
                if (resumeDurationMs > 0) {
                    ProgressTrack(
                        progress = (resumePositionMs.toFloat() / resumeDurationMs).coerceIn(0f, 1f),
                        height = 3,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(
                    label = if (resumable) {
                        stringResource(R.string.movie_resume_from, formatClock(resumePositionMs))
                    } else {
                        stringResource(R.string.movie_play)
                    },
                    onClick = onPlay,
                    modifier = Modifier
                        .focusRequester(playFocus)
                        .testTag("movie_detail_play"),
                )
                TvButton(
                    label = stringResource(
                        if (favorite) R.string.guide_favorite_on else R.string.guide_favorite_off,
                    ),
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("movie_detail_favorite"),
                )
                TvButton(
                    label = stringResource(R.string.action_back),
                    onClick = onBack,
                    modifier = Modifier.testTag("movie_detail_back"),
                )
            }
        }
    }
}
