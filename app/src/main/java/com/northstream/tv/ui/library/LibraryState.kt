package com.northstream.tv.ui.library

import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.ContentSort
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
 * Catalog download state shared by Live-TV, Filmer and Serier: when the stored copy was
 * downloaded and how the viewer can ask for a new one.
 */
data class CatalogRefresh(
    val lastFetchedAtMillis: Long? = null,
    val busy: Boolean = false,
    val available: Boolean = false,
    val onRefresh: () -> Unit = {},
) {
    /** `hämtad 12 nov 09:14`, or null when the moment is unknown. */
    val statusLabel: String?
        get() = lastFetchedAtMillis?.let { "hämtad ${formatFetchedAt(it)}" }
}

/** Short local label for the moment a catalog was downloaded. */
internal fun formatFetchedAt(millis: Long): String =
    java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault())
        .format(java.util.Date(millis))

/**
 * Filter state of one catalog, owned by [LibraryScreen] so it survives a detail pane or the
 * player and the user lands back on the same category and search with focus intact.
 */
data class CatalogUiState(
    val query: String = "",
    val category: String? = null,
    val onlyFavorites: Boolean = false,
    /** Chosen order of the list; [ContentSort.DEFAULT] is the provider's own order. */
    val sort: ContentSort = ContentSort.DEFAULT,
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
