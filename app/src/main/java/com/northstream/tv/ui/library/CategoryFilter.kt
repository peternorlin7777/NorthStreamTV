package com.northstream.tv.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** The category rail's own little search: the typed text plus the groups that match it. */
class CategoryFilterState(
    val query: String,
    val onQueryChange: (String) -> Unit,
    val matches: List<String>,
)

/**
 * Local filter over one section's category names.
 *
 * A provider can publish hundreds of groups, and pressing the D-pad down such a list is slow even
 * with the saved groups on top. A few letters narrow the rail instead; a blank filter hands back
 * the provider's own list untouched, so the default look and order never change.
 */
@Composable
fun rememberCategoryFilter(categories: List<String>): CategoryFilterState {
    var query by remember { mutableStateOf("") }
    val matches = remember(categories, query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            categories
        } else {
            categories.filter { it.contains(trimmed, ignoreCase = true) }
        }
    }
    return CategoryFilterState(
        query = query,
        onQueryChange = { query = it },
        matches = matches,
    )
}
