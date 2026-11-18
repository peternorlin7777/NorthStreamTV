package com.northstream.tv.ui.library

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.ui.components.NavIcon
import com.northstream.tv.ui.components.NavIconKind
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

/**
 * Receiver section rail: a wordmark, thin line icons and a white pill on the focused entry.
 *
 * Like the reference receiver UI the rail only shows the section labels while it holds the focus;
 * as soon as the D-pad moves into a catalog the rail collapses to its icons and the content gets
 * the width back. The active section keeps its accent icon either way, so the viewer never loses
 * track of which library is open.
 *
 * Settings and profile switching are pinned to the bottom, away from the libraries, exactly as a
 * set-top box does it.
 */
@Composable
fun SideNav(
    source: PlaylistSource,
    section: LibrarySection,
    favoritesCount: Int,
    onSelect: (LibrarySection) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.requestFocusWhenReady() }

    // The rail is expanded while one of its rows has focus. Tracking every focused row instead
    // of one marker keeps it correct with D-pad, touch and accessibility focus, and when focus
    // moves between two rows in the same frame.
    var focusedRows by remember { mutableStateOf(emptySet<String>()) }
    fun reportFocus(row: String, focused: Boolean) {
        focusedRows = if (focused) focusedRows + row else focusedRows - row
    }
    val expanded = focusedRows.isNotEmpty()
    val railWidth by animateDpAsState(
        targetValue = if (expanded) 214.dp else 84.dp,
        label = "sectionRailWidth",
    )

    Column(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .testTag("section_rail"),
    ) {
        Wordmark(expanded = expanded, profile = source.name)

        Spacer(modifier = Modifier.height(24.dp))

        // Libraries first, with search last: the order the D-pad has always used.
        val primary = listOf(
            LibrarySection.HOME,
            LibrarySection.LIVE,
            LibrarySection.MOVIES,
            LibrarySection.SERIES,
            LibrarySection.FAVORITES,
            LibrarySection.GUIDE,
            LibrarySection.SEARCH,
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            primary.forEachIndexed { index, entry ->
                RailRow(
                    label = stringResource(entry.labelRes),
                    icon = entry.icon,
                    selected = section == entry,
                    expanded = expanded,
                    onClick = { onSelect(entry) },
                    onFocusChange = { focused -> reportFocus(entry.name, focused) },
                    badge = if (entry == LibrarySection.FAVORITES && favoritesCount > 0) {
                        favoritesCount.toString()
                    } else {
                        null
                    },
                    modifier = Modifier
                        // The workspace starts focused on the section it is showing (Favoriter),
                        // not on the top row, so OK does not jump somewhere else on the first
                        // press.
                        .then(
                            if (entry == section || (section !in primary && index == 0)) {
                                Modifier.focusRequester(firstFocus)
                            } else {
                                Modifier
                            },
                        )
                        .testTag("rail_${entry.name.lowercase()}"),
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            RailRow(
                label = stringResource(R.string.nav_settings),
                icon = NavIconKind.SETTINGS,
                selected = section == LibrarySection.SETTINGS,
                expanded = expanded,
                onClick = { onSelect(LibrarySection.SETTINGS) },
                onFocusChange = { focused -> reportFocus("settings", focused) },
                modifier = Modifier.testTag("rail_settings"),
            )
            RailRow(
                label = stringResource(R.string.nav_switch_profile),
                icon = NavIconKind.PROFILE,
                selected = false,
                expanded = expanded,
                onClick = onBack,
                onFocusChange = { focused -> reportFocus("profile", focused) },
                modifier = Modifier.testTag("btn_back"),
            )
        }
    }
}

/**
 * One rail entry. Icons are always visible; the label is only composed while the rail is open, so
 * a collapsed rail is just a strip of glyphs and costs no text layout.
 */
@Composable
private fun RailRow(
    label: String,
    icon: NavIconKind,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(9.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 6.dp)
            .clip(shape)
            .background(if (focused) Pill else Color.Transparent)
            .onFocusChanged {
                focused = it.isFocused
                onFocusChange(it.isFocused)
            }
            .clickable(onClick = onClick)
            .padding(horizontal = if (expanded) 14.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        NavIcon(
            kind = icon,
            tint = when {
                focused -> OnPill
                selected -> Accent
                else -> TextPrimary
            },
            modifier = Modifier.size(22.dp),
        )
        // The label keeps its semantics while the rail is collapsed, so screen readers and the
        // UI tests still know what the glyph means; only its pixels are hidden.
        Text(
            text = label,
            style = TextStyle(
                fontSize = 16.sp,
                fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (focused) OnPill else TextPrimary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .alpha(if (expanded) 1f else 0f),
        )
        badge?.let { count ->
            Text(
                text = count,
                style = TextStyle(fontSize = 12.sp, color = if (focused) OnPill else TextMuted),
                maxLines = 1,
                modifier = Modifier.alpha(if (expanded) 1f else 0f),
            )
        }
    }
}

/**
 * "northstream" in the accent colour with a play mark, the receiver's logo block. Collapsed, only
 * the mark remains so the strip still carries the brand.
 */
@Composable
private fun Wordmark(expanded: Boolean, profile: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (expanded) 14.dp else 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = if (expanded) {
                Modifier
            } else {
                Modifier.fillMaxWidth()
            },
        ) {
            Canvas(modifier = Modifier.size(22.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.28f, size.height * 0.16f)
                    lineTo(size.width * 0.86f, size.height * 0.5f)
                    lineTo(size.width * 0.28f, size.height * 0.84f)
                    close()
                }
                drawPath(path, Accent)
            }
            if (expanded) {
                Text(
                    text = "northstream",
                    style = TextStyle(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Accent,
                    ),
                    maxLines = 1,
                )
            }
        }
        if (expanded) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = profile,
                style = TextStyle(fontSize = 11.sp, color = TextMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
    }
}

/** Icon shown next to each section label. */
private val LibrarySection.icon: NavIconKind
    get() = when (this) {
        LibrarySection.HOME -> NavIconKind.HOME
        LibrarySection.LIVE -> NavIconKind.LIVE
        LibrarySection.MOVIES -> NavIconKind.MOVIES
        LibrarySection.SERIES -> NavIconKind.SERIES
        LibrarySection.FAVORITES -> NavIconKind.FAVORITES
        LibrarySection.GUIDE -> NavIconKind.GUIDE
        LibrarySection.SEARCH -> NavIconKind.SEARCH
        LibrarySection.SETTINGS -> NavIconKind.SETTINGS
    }
