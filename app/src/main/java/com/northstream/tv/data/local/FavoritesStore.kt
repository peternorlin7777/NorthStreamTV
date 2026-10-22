package com.northstream.tv.data.local

import android.content.Context

/**
 * Favorites per profile, stored as item keys (`live:<id>`, `vod:<id>`, `series:<id>`).
 *
 * Keys only reference provider ids, so nothing about the account leaves the device.
 */
class FavoritesStore(context: Context) {

    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(sourceId: String): Set<String> =
        preferences.getStringSet(key(sourceId), emptySet())?.toSet().orEmpty()

    fun toggle(sourceId: String, itemKey: String): Set<String> {
        val updated = load(sourceId).toMutableSet()
        if (!updated.add(itemKey)) updated.remove(itemKey)
        preferences.edit().putStringSet(key(sourceId), updated).apply()
        return updated
    }

    fun clear(sourceId: String): Set<String> {
        preferences.edit().remove(key(sourceId)).apply()
        return emptySet()
    }

    private fun key(sourceId: String): String = "favorites_$sourceId"

    private companion object {
        const val PREFERENCES_NAME = "northstream_favorites"
    }
}
