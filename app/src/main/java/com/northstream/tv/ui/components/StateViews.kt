package com.northstream.tv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
    StateCard(modifier = modifier) {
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

@OptIn(ExperimentalLayoutApi::class)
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
    val hasActions = onRetry != null || (onSecondary != null && secondaryLabel != null)
    StateCard(
        modifier = modifier,
        accent = ErrorColor,
        footer = if (hasActions) {
            {
                // FlowRow, not Row: with two actions at 2x text the pair is wider than the card,
                // and a Row would clip the second button instead of moving it to its own line.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Space.md),
                    verticalArrangement = Arrangement.spacedBy(Space.sm),
                ) {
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
        } else {
            null
        },
    ) {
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

/** Test tags for the shared card: the card itself, the scrolling viewport and the action row. */
internal const val StateCardTestTag = "state_card"
internal const val StateCardBodyTestTag = "state_card_body"
internal const val StateCardFooterTestTag = "state_card_footer"

/**
 * Centred card with a lit edge: the surface every state pane sits on.
 *
 * Two height situations have to work:
 *
 * 1. The parent has a height (a pane using `weight`, `fillMaxSize` or a sized item). The card fills
 *    that space, is centred and capped at the parent's height; only the explanation scrolls, and the
 *    action row sits outside the scrolling part because it is a sibling measured first by the
 *    Column (a weighted child only receives what the fixed children left behind).
 * 2. The parent has no height at all, which is what a `LazyColumn` item gives. Filling that would
 *    measure the card as 0 dp, so no `fillMaxSize`/`heightIn` is applied there: the card wraps its
 *    content, the body is not scrollable (there is nothing to scroll against) and the list itself
 *    scrolls. This used to be reachable only as a collapsed pane.
 *
 * The action row additionally gets its own cap and scroll when the parent is bounded: a footer that
 * wraps to several rows at 2x text can then never grow past the card's height cap.
 */
@Composable
private fun StateCard(
    modifier: Modifier = Modifier,
    accent: Color = Accent,
    footer: (@Composable () -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(Radius.lg)
    val bodyScroll = rememberScrollState()
    val footerScroll = rememberScrollState()
    BoxWithConstraints(modifier = modifier) {
        val bounded = constraints.hasBoundedHeight
        // Captured here: `maxHeight` is a member of the BoxWithConstraints scope and cannot be
        // read from inside the nested Column content.
        val cap = maxHeight
        Box(
            modifier = if (bounded) Modifier.fillMaxSize() else Modifier,
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .then(if (bounded) Modifier.heightIn(max = cap) else Modifier)
                    .testTag(StateCardTestTag)
                    .clip(shape)
                    .background(Glass)
                    .background(
                        Brush.verticalGradient(listOf(accent.copy(alpha = 0.06f), Color.Transparent)),
                    )
                    .border(1.dp, GlassEdge, shape),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val bodyModifier = Modifier
                    .testTag(StateCardBodyTestTag)
                    .padding(horizontal = Space.xl, vertical = Space.xl)
                if (bounded) {
                    Column(
                        modifier = bodyModifier.weight(1f, fill = false).verticalScroll(bodyScroll),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Space.md),
                        content = body,
                    )
                } else {
                    Column(
                        modifier = bodyModifier,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Space.md),
                        content = body,
                    )
                }
                footer?.let {
                    Box(
                        modifier = Modifier
                            .testTag(StateCardFooterTestTag)
                            .then(
                                if (bounded) Modifier.heightIn(max = cap * 0.6f) else Modifier,
                            )
                            .verticalScroll(footerScroll)
                            .padding(
                                start = Space.xl,
                                end = Space.xl,
                                top = Space.sm,
                                bottom = Space.xl,
                            ),
                    ) {
                        it()
                    }
                }
            }
        }
    }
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
