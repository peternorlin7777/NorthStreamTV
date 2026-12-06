package com.northstream.tv.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type

/**
 * The star of one group row, as its own D-pad stop next to the row.
 *
 * It is a sibling of [CategoryRow] rather than a child, so the remote's left/right moves between
 * the group and its star geometrically, without any custom key handling: OK on the row selects the
 * group, OK on the star only toggles the favourite. 44 dp gives it the same comfortable target a
 * receiver row has, and the focus ring makes the two stops tell apart from the sofa.
 *
 * [focusRequester] is only passed for the row that was just toggled, so the caller can put the
 * focus back on the same star after the favourite-first ordering moved the row.
 */
@Composable
internal fun GroupFavoriteStar(
    starred: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Radius.sm)
    val description = stringResource(
        if (starred) R.string.group_favorite_remove else R.string.group_favorite_add,
    )

    Box(
        modifier = modifier
            .size(44.dp)
            .clip(shape)
            .background(if (focused) Pill.copy(alpha = 0.16f) else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) TextPrimary else Color.Transparent,
                shape = shape,
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (starred) "★" else "☆",
            style = Type.button.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            color = if (starred) Accent else TextMuted,
            maxLines = 1,
        )
    }
}
