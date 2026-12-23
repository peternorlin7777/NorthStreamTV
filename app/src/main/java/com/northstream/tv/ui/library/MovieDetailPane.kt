package com.northstream.tv.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.data.model.Movie
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.ChannelLogo
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.components.ProgressTrack
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.player.formatClock
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.PanelEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Rating
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type

/**
 * Movie information view: poster, title, metadata, description and playback.
 *
 * Playback starts here rather than from the grid, so the viewer can read the plot, see the saved
 * position and decide to continue before anything is streamed. Only metadata the provider sent is
 * shown — a missing year or genre leaves the row out instead of guessing.
 *
 * The layout is a two-column hero: artwork stays the anchor on the left while the right column runs
 * from a small category kicker, through one metadata table, down to the actions, so the eye has one
 * path through the pane. The primary action is the only filled accent button on the screen, which is
 * what makes "play" the obvious press from the sofa.
 */
@Composable
fun MovieDetailPane(
    movie: Movie,
    /**
     * The plot, once the film's own `get_vod_info` has answered. Null means "no description":
     * the block is left out completely rather than showing an empty box or a message.
     */
    plot: String? = null,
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
    val surface = RoundedCornerShape(Radius.lg)

    Row(
        modifier = modifier
            .fillMaxSize()
            .clip(surface)
            .background(Glass)
            .background(Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color.Transparent)))
            .border(1.dp, GlassEdge, surface)
            .padding(Space.xl)
            .testTag("movie_detail"),
        horizontalArrangement = Arrangement.spacedBy(Space.xl),
    ) {
        MoviePoster(movie = movie)

        Column(modifier = Modifier.weight(1f).fillMaxSize()) {
            Text(
                text = movie.groupTitle,
                style = Type.eyebrow,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(Space.sm))
            Text(
                text = movie.name,
                style = Type.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("movie_detail_title"),
            )

            // The metadata lives in the label rows below and nowhere else: chips above them showed
            // the same year, genre, runtime and rating a second time, two lines apart.
            //
            // The description is not part of the catalog, so it arrives after the pane is up.
            // While it is on its way, and when the panel has none, the block is simply absent: no
            // placeholder, no empty frame, no error.
            plot?.takeIf { it.isNotBlank() }?.let { description ->
                Spacer(modifier = Modifier.height(Space.lg))
                Text(
                    text = description,
                    style = Type.body.copy(color = TextPrimary),
                    maxLines = 7,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("movie_detail_plot"),
                )
            }

            Spacer(modifier = Modifier.height(Space.lg))

            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                year?.let { DetailRow(label = stringResource(R.string.info_year), value = it) }
                genre?.let { DetailRow(label = stringResource(R.string.info_genre), value = it) }
                runtime?.let { DetailRow(label = stringResource(R.string.info_runtime), value = it) }
                rating?.let {
                    DetailRow(label = stringResource(R.string.info_rating), value = "★ $it", gold = true)
                }
                // No "Kategori" row: the group is already the kicker above the title.
            }

            if (resumable) {
                Spacer(modifier = Modifier.height(Space.lg))
                ResumeStrip(
                    positionMs = resumePositionMs,
                    durationMs = resumeDurationMs,
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                TvButton(
                    label = if (resumable) {
                        stringResource(R.string.movie_resume_from, formatClock(resumePositionMs))
                    } else {
                        stringResource(R.string.movie_play)
                    },
                    onClick = onPlay,
                    variant = ButtonVariant.PRIMARY,
                    modifier = Modifier
                        .focusRequester(playFocus)
                        .testTag("movie_detail_play"),
                )
                TvButton(
                    label = stringResource(
                        if (favorite) R.string.guide_favorite_on else R.string.guide_favorite_off,
                    ),
                    onClick = onToggleFavorite,
                    variant = if (favorite) ButtonVariant.SECONDARY else ButtonVariant.GHOST,
                    modifier = Modifier.testTag("movie_detail_favorite"),
                )
                TvButton(
                    label = stringResource(R.string.action_back),
                    onClick = onBack,
                    variant = ButtonVariant.GHOST,
                    modifier = Modifier.testTag("movie_detail_back"),
                )
            }
        }
    }
}

/** The poster is the pane's anchor: fixed 2:3 area, rounded, with a hairline so it never floats. */
@Composable
private fun MoviePoster(movie: Movie) {
    val shape = RoundedCornerShape(Radius.md)
    Box(
        modifier = Modifier
            .width(232.dp)
            .aspectRatio(2f / 3f)
            .clip(shape)
            .background(SurfaceDark)
            .border(1.dp, PanelEdge, shape),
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
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * One metadata row. The label keeps its normal casing (it is a word, not a kicker) and sits in a
 * fixed gutter so every value starts on the same vertical line.
 */
@Composable
private fun DetailRow(label: String, value: String, gold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            style = Type.caption,
            modifier = Modifier.width(112.dp),
        )
        Text(
            text = value,
            style = Type.body.copy(color = if (gold) Rating else TextPrimary),
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Saved position, presented as one compact strip instead of three loose lines: the copy, the bar and
 * the numbers belong together.
 */
@Composable
private fun ResumeStrip(positionMs: Long, durationMs: Long) {
    val shape = RoundedCornerShape(Radius.sm)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Accent.copy(alpha = 0.10f))
            .border(1.dp, Accent.copy(alpha = 0.32f), shape)
            .padding(horizontal = Space.md, vertical = Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Text(
            text = buildString {
                append(
                    stringResource(
                        R.string.movie_resume_progress,
                        formatClock(positionMs),
                    ),
                )
                if (durationMs > 0) {
                    append(stringResource(R.string.movie_resume_of, formatClock(durationMs)))
                }
            },
            style = Type.caption.copy(color = Accent),
            modifier = Modifier.testTag("movie_detail_resume"),
        )
        if (durationMs > 0) {
            ProgressTrack(
                progress = (positionMs.toFloat() / durationMs).coerceIn(0f, 1f),
                height = 3,
            )
        }
    }
}
