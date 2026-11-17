package com.northstream.tv.data.local

import android.content.Context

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

    companion object {
        const val DEFAULT_HOURS = 72

        val OPTIONS: List<Int> = listOf(24, 72, 168)

        fun label(hours: Int): String = when (hours) {
            24 -> "24 timmar"
            72 -> "72 timmar"
            168 -> "1 vecka"
            else -> "$hours timmar"
        }

        private const val PREFERENCES_NAME = "northstream_catalogs"
        private const val KEY_REFRESH_INTERVAL = "refresh_interval_hours"
    }
}
