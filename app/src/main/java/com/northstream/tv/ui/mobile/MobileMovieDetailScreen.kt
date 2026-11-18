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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.data.model.Movie
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.formatRuntimeLabel
import com.northstream.tv.ui.player.formatClock
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.TextSecondary

/**
 * Phone movie view: poster and metadata side by side, then the plot, the saved position and the
 * two actions. Playback starts from the same [com.northstream.tv.data.playback.PlaybackRequests]
 * call the TV detail pane uses, so both layouts resume identically.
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
) {
    BackHandler(onBack = onBack)

    val year = movie.year?.takeIf { it.isNotBlank() }
    val genre = movie.genre?.takeIf { it.isNotBlank() }
    val runtime = formatRuntimeLabel(movie.duration)
    val rating = formatRating(movie.rating)
    val resumable = resumePositionMs > 0 &&
        (resumeDurationMs <= 0 || resumePositionMs < resumeDurationMs - 60_000)
    val meta = listOfNotNull(year, genre, runtime, rating?.let { "★ $it" })
        .joinToString(" · ")

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("mobile_movie_detail"),
        contentPadding = PaddingValues(16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .width(116.dp)
                        .height(174.dp)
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
                        Text(
                            text = movie.name.trim().take(1).uppercase().ifEmpty { "?" },
                            style = MaterialTheme.typography.headlineLarge,
                            color = TextMuted,
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = movie.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = movie.groupTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Accent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (meta.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }

        item(key = "plot") {
            Text(
                text = movie.plot?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.movie_no_plot),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }

        if (resumable) {
            item(key = "resume") {
                Column {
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
                        style = MaterialTheme.typography.bodySmall,
                        color = Accent,
                    )
                    if (resumeDurationMs > 0) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(SurfaceDark),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(
                                        (resumePositionMs.toFloat() / resumeDurationMs)
                                            .coerceIn(0f, 1f),
                                    )
                                    .background(Accent),
                            )
                        }
                    }
                }
            }
        }

        item(key = "actions") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onPlay,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mobile_movie_play"),
                ) {
                    Text(
                        if (resumable) {
                            stringResource(R.string.movie_resume_from, formatClock(resumePositionMs))
                        } else {
                            stringResource(R.string.movie_play)
                        },
                    )
                }
                OutlinedButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            if (favorite) R.string.guide_favorite_on else R.string.guide_favorite_off,
                        ),
                    )
                }
            }
        }
    }
}
