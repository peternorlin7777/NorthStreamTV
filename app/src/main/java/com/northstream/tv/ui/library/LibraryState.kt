package com.northstream.tv.ui.library

import androidx.annotation.StringRes
import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.data.model.EpgEntry

/** Loading / failed / ready wrapper used by every library section. */
sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Failed(val message: UserMessage) : Loadable<Nothing>
    data class Ready<T>(val value: T) : Loadable<T>
}

fun <T> Loadable<T>.valueOrNull(): T? = (this as? Loadable.Ready)?.value

data class CatalogData<T>(
    val categories: List<Category>,
    val items: List<T>,
    /**
     * True when the provider published more titles than the app keeps. One quiet line says so:
     * the list is usable, it is just not complete.
     */
    val truncated: Boolean = false,
    /**
     * True when the read ran out of memory. The list is usable but was cut short for another
     * reason than [truncated], so the note on screen names the right cause.
     */
    val outOfMemory: Boolean = false,
    /** True when a failed download left the stored copy on screen; it is not a fresh result. */
    val servedFromCache: Boolean = false,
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
)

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
enum class LibrarySection(@StringRes val labelRes: Int) {
    HOME(R.string.nav_home),
    LIVE(R.string.nav_live),
    MOVIES(R.string.nav_movies),
    SERIES(R.string.nav_series),
    FAVORITES(R.string.nav_favorites),
    GUIDE(R.string.nav_guide),
    SEARCH(R.string.nav_search),
    SETTINGS(R.string.nav_settings),
}
