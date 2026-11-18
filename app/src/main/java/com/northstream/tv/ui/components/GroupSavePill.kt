package com.northstream.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.northstream.tv.R

/**
 * Saves or removes the selected group as a favourite.
 *
 * It is rendered directly under the selected row instead of putting a star on every row: a provider
 * can publish hundreds of categories, and a second focus target per row would double the D-pad
 * presses needed to reach any group. This way the action is one press below whatever group the
 * viewer picked, it works with a plain OK press, and saved groups are still marked with a star.
 */
@Composable
fun GroupSavePill(
    saved: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    NavPill(
        label = stringResource(if (saved) R.string.group_remove else R.string.group_save),
        selected = false,
        onClick = onClick,
        icon = NavIconKind.FAVORITES,
        starred = saved,
        labelSize = 13,
        contentPaddingVertical = 9,
        modifier = modifier.testTag(testTag),
    )
}
