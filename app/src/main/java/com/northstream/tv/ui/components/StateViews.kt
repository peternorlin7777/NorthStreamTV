package com.northstream.tv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Danger
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.Success
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.Type
import com.northstream.tv.ui.theme.Warning

enum class BannerTone { INFO, SUCCESS, WARNING, ERROR }

private val ErrorColor = Danger
private val SuccessColor = Success
private val WarningColor = Warning

/**
 * Loading, empty and error are the three moments where a streaming app either feels considered or
 * feels broken. All three now share one shape: a softly lit card, a calm accent mark, a headline in
 * the title scale, one line of explanation and (for errors) the actions.
 *
 * Nothing here runs an infinite animation: a test clock must never be what a test is waiting on, and
 * a pulsing placeholder on a TV box draws attention the viewer does not need.
 */
@Composable
fun LoadingPane(
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            AccentMark()
            Text(
                text = stringResource(R.string.loading).uppercase(),
                style = Type.eyebrow,
            )
            Text(
                text = message,
                style = Type.body.copy(color = TextMuted),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun EmptyPane(
    message: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        StateCard {
            AccentMark(muted = true)
            Text(
                text = message,
                style = Type.headline,
                textAlign = TextAlign.Center,
            )
            hint?.let {
                Text(
                    text = it,
                    style = Type.body.copy(color = TextMuted),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun ErrorPane(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    retryFocus: FocusRequester? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    testTag: String? = null,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        StateCard(accent = ErrorColor) {
            AccentMark(color = ErrorColor)
            Text(
                text = title,
                style = Type.headline,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = Type.body.copy(color = ErrorColor),
                textAlign = TextAlign.Center,
            )
            hint?.let {
                Text(
                    text = it,
                    style = Type.caption,
                    textAlign = TextAlign.Center,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                if (onRetry != null) {
                    TvButton(
                        label = retryLabel ?: stringResource(R.string.retry),
                        onClick = onRetry,
                        variant = ButtonVariant.PRIMARY,
                        modifier = (retryFocus?.let { Modifier.focusRequester(it) } ?: Modifier)
                            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
                    )
                }
                if (onSecondary != null && secondaryLabel != null) {
                    TvButton(
                        label = secondaryLabel,
                        onClick = onSecondary,
                        variant = ButtonVariant.GHOST,
                    )
                }
            }
        }
    }
}

@Composable
fun StatusBanner(
    message: String,
    tone: BannerTone = BannerTone.INFO,
    modifier: Modifier = Modifier,
) {
    val color = when (tone) {
        BannerTone.INFO -> Accent
        BannerTone.SUCCESS -> SuccessColor
        BannerTone.WARNING -> WarningColor
        BannerTone.ERROR -> ErrorColor
    }
    val shape = RoundedCornerShape(Radius.sm)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(SurfaceDark.copy(alpha = 0.92f))
            .border(1.dp, color.copy(alpha = 0.4f), shape)
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(Radius.pill))
                .background(color),
        )
        Text(text = message, style = Type.caption.copy(color = color))
    }
}

/** Centred card with a lit edge: the surface every state pane sits on. */
@Composable
private fun StateCard(
    accent: Color = Accent,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        modifier = Modifier
            .widthIn(max = 460.dp)
            .clip(shape)
            .background(Glass)
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.06f), Color.Transparent)))
            .border(1.dp, GlassEdge, shape)
            .padding(horizontal = Space.xl, vertical = Space.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.md),
        content = { content() },
    )
}

/**
 * A small drawn mark instead of an icon font: a ring with an accent arc, so a state pane still
 * looks designed without adding an icon dependency.
 */
@Composable
private fun AccentMark(
    color: Color = Accent,
    muted: Boolean = false,
) {
    Canvas(modifier = Modifier.size(34.dp)) {
        val radius = size.minDimension / 2.4f
        val stroke = Stroke(width = size.minDimension * 0.08f, cap = StrokeCap.Round)
        drawCircle(
            color = color.copy(alpha = if (muted) 0.22f else 0.32f),
            radius = radius,
            style = stroke,
        )
        // A single accent dot on the ring: enough to read as "here is something", never a spinner
        // that keeps the test clock busy.
        drawCircle(
            color = color.copy(alpha = if (muted) 0.55f else 1f),
            radius = size.minDimension * 0.09f,
            center = Offset(size.width / 2f, size.height / 2f - radius),
        )
    }
}
