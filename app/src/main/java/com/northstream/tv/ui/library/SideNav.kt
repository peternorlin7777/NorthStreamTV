package com.northstream.tv.ui.library

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.ui.components.NavIcon
import com.northstream.tv.ui.components.NavIconKind
import com.northstream.tv.ui.components.focusScale
import com.northstream.tv.ui.components.isLargeText
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.AccentDeep
import com.northstream.tv.ui.theme.AccentSoft
import com.northstream.tv.ui.theme.Divider
import com.northstream.tv.ui.theme.Motion
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type

/**
 * Receiver section rail: a wordmark, thin line icons and a white pill on the focused entry.
 *
 * Like the reference receiver UI the rail only shows the section labels while it holds the focus;
 * as soon as the D-pad moves into a catalog the rail collapses to its icons and the content gets
 * the width back. The active section keeps its accent icon and a slim accent bar either way, so the
 * viewer never loses track of which library is open.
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
    /**
     * Whether entering this rail instance should take the focus.
     *
     * The workspace removes the rail while a detail pane is open, so the rail is composed again
     * when that pane closes. That recomposition is not "entering the workspace": the pane already
     * knows which poster to return to, and an unconditional request here raced it and could leave
     * the viewer on a rail row instead of the card they came from. The workspace therefore asks
     * for the focus only when there is no card to return to.
     */
    requestFocusOnEnter: Boolean = true,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(requestFocusOnEnter) {
        if (requestFocusOnEnter) firstFocus.requestFocusWhenReady()
    }

    // The rail is expanded while one of its rows has focus. Tracking every focused row instead
    // of one marker keeps it correct with D-pad, touch and accessibility focus, and when focus
    // moves between two rows in the same frame.
    var focusedRows by remember { mutableStateOf(emptySet<String>()) }
    fun reportFocus(row: String, focused: Boolean) {
        focusedRows = if (focused) focusedRows + row else focusedRows - row
    }
    val expanded = focusedRows.isNotEmpty()
    val railWidth by animateDpAsState(
        targetValue = if (expanded) 226.dp else 88.dp,
        animationSpec = tween(Motion.STANDARD_MS),
        label = "sectionRailWidth",
    )

    Column(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .testTag("section_rail"),
    ) {
        Wordmark(expanded = expanded, profile = source.name)

        // The rail has to fit seven sections plus settings and profile switching on a 540 dp tall
        // 1080p TV without the last row running off the screen, so the gaps stay tight.
        Spacer(modifier = Modifier.height(Space.md))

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

        // The rows grow with the text scale, so at 2x nine of them no longer fit a 540 dp TV.
        // The primary block scrolls instead of pushing settings and profile switching off-screen.
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Space.xxs),
        ) {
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

        Spacer(modifier = Modifier.height(Space.md))

        // A hairline separates "where I go" from "what I configure", the way a receiver does it.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (expanded) Space.lg else Space.md)
                .height(1.dp)
                .background(Divider),
        )
        Spacer(modifier = Modifier.height(Space.sm))

        Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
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
        Spacer(modifier = Modifier.height(Space.xs))
    }
}

/**
 * Row height of one rail entry. 46 dp keeps a comfortable touch/target while letting the whole
 * rail — wordmark, seven libraries, settings and profile switching — fit a 540 dp tall screen.
 */
private val RAIL_ROW_HEIGHT = 46.dp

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
    val shape = RoundedCornerShape(Radius.sm)
    val scale = focusScale(focused, Motion.BUTTON_FOCUS_SCALE)
    val background by animateColorAsState(
        targetValue = if (focused) Pill else Color.Transparent,
        animationSpec = tween(Motion.QUICK_MS),
        label = "railRowBackground",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .padding(horizontal = Space.sm)
            .clip(shape)
            .background(background)
            .onFocusChanged {
                focused = it.isFocused
                onFocusChange(it.isFocused)
            }
            .clickable(onClick = onClick)
            .heightIn(min = RAIL_ROW_HEIGHT)
            .padding(horizontal = if (expanded) Space.lg else Space.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        // The active section keeps a slim accent bar, which is the one cue that survives the rail
        // collapsing to icons.
        Box(
            modifier = Modifier
                .size(width = 3.dp, height = 20.dp)
                .clip(RoundedCornerShape(Radius.pill))
                .background(
                    when {
                        focused -> Color.Transparent
                        selected -> Accent
                        else -> Color.Transparent
                    },
                ),
        )
        NavIcon(
            kind = icon,
            tint = when {
                focused -> OnPill
                selected -> Accent
                else -> TextPrimary
            },
            modifier = Modifier.size(21.dp),
        )
        // The label keeps its semantics while the rail is collapsed, so screen readers and the
        // UI tests still know what the glyph means; only its pixels are hidden.
        Text(
            text = label,
            style = Type.button.copy(
                fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (focused) OnPill else TextPrimary,
            // The rail is the only place a library name is shown, so at large text "Favoriter" must
            // not degrade to "Favor…" only because the row was pinned to 46 dp. At 1x the label
            // stays on one line, which is the shape the rail has always had.
            maxLines = if (isLargeText()) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .alpha(if (expanded) 1f else 0f),
        )
        badge?.let { count ->
            Text(
                text = count,
                style = Type.numeric.copy(color = if (focused) OnPill else TextMuted),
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
            .padding(start = if (expanded) Space.lg else Space.xl),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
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
                    // The wordmark is the one place with a gradient: it reads as a logo rather than
                    // as another heading.
                    style = Type.headline.copy(
                        brush = Brush.linearGradient(listOf(AccentSoft, Accent, AccentDeep)),
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }
        if (expanded) {
            Spacer(modifier = Modifier.height(Space.xs))
            Text(
                text = profile,
                style = Type.caption,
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
