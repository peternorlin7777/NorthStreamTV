package com.northstream.tv.ui.library

import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry

/** Loading / failed / ready wrapper used by every library section. */
sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Failed(val message: String) : Loadable<Nothing>
    data class Ready<T>(val value: T) : Loadable<T>
}

fun <T> Loadable<T>.valueOrNull(): T? = (this as? Loadable.Ready)?.value

data class CatalogData<T>(
    val categories: List<Category>,
    val items: List<T>,
)

data class EpgData(
    val channel: Channel,
    val entries: List<EpgEntry>,
)

/**
 * Filter state of one catalog, owned by [LibraryScreen] so it survives a detail pane or the
 * player and the user lands back on the same category and search with focus intact.
 */
data class CatalogUiState(
    val query: String = "",
    val category: String? = null,
    val onlyFavorites: Boolean = false,
)

/** Top-level destinations in the profile workspace, in rail order. */
enum class LibrarySection(val label: String) {
    HOME("Hem"),
    LIVE("Live-TV"),
    MOVIES("Filmer"),
    SERIES("Serier"),
    FAVORITES("Favoriter"),
    GUIDE("TV-guide"),
    SEARCH("Sök"),
    SETTINGS("Inställningar"),
}
