package com.northstream.tv.ui.components

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.Motion
import com.northstream.tv.ui.theme.PanelEdge
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceRaised
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type

/**
 * A focus target to re-select when the user comes back from the player or a detail pane.
 *
 * [key] identifies the item (`live:<id>`, `vod:<id>`, an episode id …) and [token] changes on every
 * return so a pane can re-request focus even when the same item was focused twice.
 */
data class FocusRestoreRequest(
    val key: String? = null,
    val token: Int = 0,
)

/** Small rounded label used for year, genre, rating and runtime. */
@Composable
fun MetaChip(
    text: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val shape = RoundedCornerShape(Radius.xs)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (highlighted) Accent.copy(alpha = 0.14f) else Color(0x14FFFFFF))
            .border(1.dp, if (highlighted) Accent.copy(alpha = 0.5f) else PanelEdge, shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = Type.caption.copy(
                fontSize = 11.sp,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (highlighted) Accent else TextPrimary,
            // A second line only once the text is enlarged: at 1x the chip is single-line by design.
            maxLines = if (isLargeText()) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** A row of metadata chips; chips with no data are skipped, so nothing is invented. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetaChipRow(
    values: List<String?>,
    modifier: Modifier = Modifier,
    highlightFirst: Boolean = false,
) {
    val items = values.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
    if (items.isEmpty()) return
    // FlowRow: at 1,5x/2x the chips are wider than the line, and a Row cut the last one to
    // "0 se…" instead of moving it to the next line.
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        items.forEachIndexed { index, value ->
            MetaChip(text = value, highlighted = highlightFirst && index == 0)
        }
    }
}

/** Block heading with an optional right-aligned counter. */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = Type.section,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        detail?.let { Text(text = it, style = Type.numeric) }
    }
}

/** Caption/value line for detail panes (label on the left, value on the right). */
@Composable
fun InfoLine(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        // Not upper-cased: detail panes and tests use the provider-facing label exactly as written.
        Text(
            text = label,
            style = Type.caption.copy(color = TextMuted),
            modifier = Modifier.width(118.dp),
        )
        Text(
            text = value,
            style = Type.body.copy(color = TextPrimary),
            modifier = Modifier.weight(1f),
        )
    }
}

/** Thin progress bar; also used for "how far into the programme/film are we". */
@Composable
fun ProgressTrack(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Int = 4,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height.dp)
            .clip(RoundedCornerShape(height.dp))
            .background(Color(0x33FFFFFF)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(height.dp)
                .background(Brush.horizontalGradient(listOf(Accent, Accent.copy(alpha = 0.65f)))),
        )
    }
}

/**
 * Rounded panel used for the Live-TV info column and detail sidebars.
 *
 * The content column fills the panel, so a caller can give its scrolling text block a weight and
 * keep the action buttons pinned inside the visible area.
 */
@Composable
fun InfoPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(Radius.md)
    Box(
        modifier = modifier
            .clip(shape)
            .background(SurfaceDark)
            .background(Brush.verticalGradient(listOf(Color(0x0FFFFFFF), Color.Transparent)))
            .border(1.dp, PanelEdge, shape)
            .padding(Space.lg),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(Space.sm),
            content = content,
        )
    }
}

/** Small "PÅGÅR"/"SEDD"/"NY" badge. */
@Composable
fun StatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Accent,
) {
    val shape = RoundedCornerShape(Radius.xs)
    Box(
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.35f), shape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = Type.eyebrow.copy(fontSize = 9.sp, letterSpacing = 1.2.sp, color = color),
            maxLines = 1,
        )
    }
}

/** Vertical spacer that reads better than repeated `Spacer(height)` calls in detail panes. */
@Composable
fun Gap(height: Int) {
    Spacer(modifier = Modifier.height(height.dp))
}

/**
 * Square star toggle that is its own D-pad focus target, so favourites can be changed with the
 * remote without opening a detail pane.
 */
@Composable
fun StarButton(
    favorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val scale = focusScale(focused, Motion.BUTTON_FOCUS_SCALE)
    val favoriteDescription = stringResource(
        if (favorite) R.string.favorite_remove else R.string.favorite_add,
    )
    val background by animateColorAsState(
        targetValue = when {
            focused -> SurfaceRaised
            favorite -> Accent.copy(alpha = 0.14f)
            else -> Glass
        },
        animationSpec = tween(Motion.QUICK_MS),
        label = "starBackground",
    )
    Box(
        modifier = modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(background)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Pill else if (favorite) Accent.copy(alpha = 0.6f) else GlassEdge,
                shape = CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .semantics { contentDescription = favoriteDescription },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (favorite) "★" else "☆",
            style = Type.section.copy(fontSize = 18.sp),
            color = if (favorite) Accent else TextMuted,
        )
    }
}
