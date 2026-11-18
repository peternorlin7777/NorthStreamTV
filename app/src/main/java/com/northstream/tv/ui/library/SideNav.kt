package com.northstream.tv.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.northstream.tv.ui.components.NavIconKind
import com.northstream.tv.ui.components.NavPill
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

/**
 * Receiver-style section rail: wordmark, thin line icons and a solid white pill on the active or
 * focused entry. Rendered on top of the artwork on the home screen and on the plain dark
 * background everywhere else.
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

    Column(
        modifier = modifier
            .width(236.dp)
            .fillMaxHeight()
            .testTag("section_rail"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Wordmark(profile = source.name)
        Spacer(modifier = Modifier.height(22.dp))

        LibrarySection.entries.forEachIndexed { index, entry ->
            NavPill(
                label = stringResource(entry.labelRes),
                selected = section == entry,
                onClick = { onSelect(entry) },
                icon = entry.icon,
                badge = if (entry == LibrarySection.FAVORITES && favoritesCount > 0) {
                    favoritesCount.toString()
                } else {
                    null
                },
                modifier = Modifier
                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                    .testTag("rail_${entry.name.lowercase()}"),
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        NavPill(
            label = stringResource(R.string.nav_switch_profile),
            selected = false,
            onClick = onBack,
            icon = NavIconKind.PROFILE,
            labelSize = 13,
            modifier = Modifier.testTag("btn_back"),
        )
        Text(
            text = stringResource(R.string.nav_footer),
            style = TextStyle(fontSize = 10.sp, color = TextMuted),
            maxLines = 1,
            modifier = Modifier.padding(start = 14.dp, top = 4.dp, bottom = 6.dp),
        )
    }
}

/** "NorthStream" in a bordered box plus a small TV badge, echoing the receiver logo block. */
@Composable
private fun Wordmark(profile: String) {
    Column(modifier = Modifier.padding(start = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, TextPrimary.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "NorthStream",
                    style = TextStyle(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    ),
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(Accent)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "TV",
                    style = TextStyle(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = OnPill,
                    ),
                )
            }
        }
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

