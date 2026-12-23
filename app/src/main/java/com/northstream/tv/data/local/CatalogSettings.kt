package com.northstream.tv.data.local

import android.content.Context
import com.northstream.tv.data.model.ContentSort

/**
 * How long a stored catalog may be used before it is downloaded again.
 *
 * The choice is a single app setting (not per profile): it says how patient the app should be
 * with the provider, not anything about one account. Only [OPTIONS] are accepted, so a missing or
 * corrupted value falls back to the 72 hour default instead of a random interval.
 */
class CatalogSettings(context: Context) {

    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    /** Hours between automatic downloads: 24, 72 or 168 (one week). */
    var refreshIntervalHours: Int
        get() = preferences.getInt(KEY_REFRESH_INTERVAL, DEFAULT_HOURS).takeIf { it in OPTIONS }
            ?: DEFAULT_HOURS
        set(value) {
            if (value !in OPTIONS) return
            preferences.edit().putInt(KEY_REFRESH_INTERVAL, value).apply()
        }

    val refreshIntervalMillis: Long get() = refreshIntervalHours * 60L * 60L * 1000L

    /** Order of the live channel list; [ContentSort.DEFAULT] is the provider's own order. */
    var liveSort: ContentSort
        get() = sort(KEY_LIVE_SORT)
        set(value) = putSort(KEY_LIVE_SORT, value)

    var movieSort: ContentSort
        get() = sort(KEY_MOVIE_SORT)
        set(value) = putSort(KEY_MOVIE_SORT, value)

    var seriesSort: ContentSort
        get() = sort(KEY_SERIES_SORT)
        set(value) = putSort(KEY_SERIES_SORT, value)

    /**
     * Whether the home screen shows the "Fortsätt titta" row for one profile.
     *
     * Stored per `source.id`, not per workspace: editing the server address keeps the choice.
     * Only the visibility is stored here. The playback positions stay in
     * [ContinueWatchingStore] and are never touched by this setting. A profile without a stored
     * value shows the row.
     */
    fun showContinueWatching(sourceId: String): Boolean =
        preferences.getBoolean(continueWatchingKey(sourceId), true)

    /** Stores the home row choice for one profile. Positions are not touched. */
    fun setShowContinueWatching(sourceId: String, visible: Boolean) {
        preferences.edit().putBoolean(continueWatchingKey(sourceId), visible).apply()
    }

    private fun continueWatchingKey(sourceId: String): String =
        "$KEY_SHOW_CONTINUE$sourceId"

    private fun sort(key: String): ContentSort =
        ContentSort.fromName(preferences.getString(key, null))

    private fun putSort(key: String, value: ContentSort) {
        preferences.edit().putString(key, value.name).apply()
    }

    companion object {
        const val DEFAULT_HOURS = 72

        val OPTIONS: List<Int> = listOf(24, 72, 168)

        private const val PREFERENCES_NAME = "northstream_catalogs"
        private const val KEY_REFRESH_INTERVAL = "refresh_interval_hours"
        private const val KEY_LIVE_SORT = "live_sort"
        private const val KEY_MOVIE_SORT = "movie_sort"
        private const val KEY_SERIES_SORT = "series_sort"
        private const val KEY_SHOW_CONTINUE = "show_continue_"
    }
}
