package com.northstream.tv.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

/**
 * Header control for a catalog's order: a button showing the current order that opens the list of
 * choices in a dialog.
 *
 * A dialog instead of a row of chips keeps the header readable next to the search field and gives
 * the remote one focus stop per choice, which is what a short list of two to six orders needs.
 */
@Composable
fun SortButton(
    sort: CatalogSort<*>,
    onSortChange: (ContentSort) -> Unit,
    title: String,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }

    TvButton(
        label = stringResource(R.string.sort_button, stringResource(sort.selected.shortLabelRes)),
        onClick = { open = true },
        selected = sort.selected != ContentSort.DEFAULT,
        compact = compact,
        modifier = modifier.testTag("${testTagPrefix}_sort"),
    )

    if (open) {
        Dialog(onDismissRequest = { open = false }) {
            val selectedFocus = remember { FocusRequester() }
            Surface(
                shape = RoundedCornerShape(16.dp),
                colors = SurfaceDefaults.colors(
                    containerColor = SurfaceDark,
                    contentColor = TextPrimary,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.sort_dialog_title, title),
                        style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
                    )
                    Text(
                        text = stringResource(R.string.sort_saved_hint),
                        style = TextStyle(fontSize = 12.sp, color = TextMuted),
                    )
                    sort.options.forEach { option ->
                        val isSelected = option == sort.selected
                        TvButton(
                            label = stringResource(option.labelRes),
                            onClick = {
                                onSortChange(option)
                                open = false
                            },
                            selected = isSelected,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (isSelected) Modifier.focusRequester(selectedFocus) else Modifier)
                                .testTag("${testTagPrefix}_sort_${option.name}"),
                        )
                    }
                    TvButton(
                        label = stringResource(R.string.close),
                        onClick = { open = false },
                        modifier = Modifier.testTag("${testTagPrefix}_sort_close"),
                    )
                    // Focus starts on the active order, so the dialog opens where the viewer is.
                    LaunchedEffect(Unit) { selectedFocus.requestFocusWhenReady() }
                }
            }
        }
    }
}
