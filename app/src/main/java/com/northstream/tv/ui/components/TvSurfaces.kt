package com.northstream.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceRaised
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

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
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (highlighted) Accent.copy(alpha = 0.16f) else SurfaceRaised)
            .border(1.dp, if (highlighted) Accent.copy(alpha = 0.55f) else Color(0x22FFFFFF), shape)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
                color = if (highlighted) Accent else TextPrimary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A row of metadata chips; chips with no data are skipped, so nothing is invented. */
@Composable
fun MetaChipRow(
    values: List<String?>,
    modifier: Modifier = Modifier,
    highlightFirst: Boolean = false,
) {
    val items = values.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
    if (items.isEmpty()) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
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
            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        detail?.let {
            Text(
                text = it,
                style = TextStyle(fontSize = 12.sp, color = TextMuted),
            )
        }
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
        Text(
            text = label,
            style = TextStyle(fontSize = 12.sp, color = TextMuted),
            modifier = Modifier.width(112.dp),
        )
        Text(
            text = value,
            style = TextStyle(fontSize = 13.sp, color = TextPrimary),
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
            .clip(RoundedCornerShape(height.dp / 2))
            .background(Color(0x55FFFFFF)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(height.dp)
                .background(Accent),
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
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceDark)
            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(12.dp))
            .padding(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = 0.18f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = color),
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
    val shape = RoundedCornerShape(10.dp)
    val favoriteDescription = stringResource(
        if (favorite) R.string.favorite_remove else R.string.favorite_add,
    )
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(shape)
            .background(if (focused) SurfaceRaised else SurfaceDark)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Accent else Color(0x33FFFFFF),
                shape = shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .semantics {
                contentDescription = favoriteDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (favorite) "★" else "☆",
            style = TextStyle(
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = if (favorite) Accent else TextMuted,
            ),
        )
    }
}
