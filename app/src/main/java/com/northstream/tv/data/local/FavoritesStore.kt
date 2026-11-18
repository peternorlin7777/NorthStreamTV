package com.northstream.tv.data.local

import android.content.Context
import androidx.annotation.StringRes
import com.northstream.tv.R

/**
 * What a favourite points at. The persisted key keeps the historical
 * `live:` / `vod:` / `series:` prefixes, so favourites saved by earlier versions (which used
 * exactly those strings) keep working without a migration step.
 */
enum class FavoriteKind(val prefix: String, @StringRes val labelRes: Int) {
    CHANNEL("live", R.string.kind_channels),
    MOVIE("vod", R.string.kind_movies),
    SERIES("series", R.string.kind_series),
    GROUP("group", R.string.kind_groups),
    ;

    /** Stable key for one item: the provider id, never a list position. */
    fun key(itemId: String): String = "$prefix:$itemId"

    companion object {
        fun fromKey(key: String): FavoriteKind? =
            entries.firstOrNull { key.startsWith("${it.prefix}:") }

        fun itemIdOf(key: String): String = key.substringAfter(':', key)
    }
}

/**
 * Which catalog a saved group belongs to. Group names are only unique inside one section:
 * a provider can have "Sport" among both channels and movies, and those are two different groups.
 */
enum class GroupScope(val id: String, @StringRes val labelRes: Int) {
    LIVE("live", R.string.group_scope_live),
    MOVIES("vod", R.string.group_scope_movies),
    SERIES("series", R.string.group_scope_series),
    ;

    companion object {
        fun fromId(id: String): GroupScope? = entries.firstOrNull { it.id == id }
    }
}

/**
 * A whole category saved as a favourite, stored as `group:<scope>|<name>`.
 *
 * The provider's group *name* is the identity, because that is what every item in the catalog
 * carries (`groupTitle`); a category id would stop matching as soon as the section is filtered.
 */
data class GroupKey(val scope: GroupScope, val name: String) {

    val key: String get() = FavoriteKind.GROUP.key("${scope.id}|$name")

    companion object {
        fun of(scope: GroupScope, name: String): GroupKey? =
            name.trim().takeIf { it.isNotEmpty() }?.let { GroupKey(scope, it) }

        /** Returns null for keys that are not saved groups, so callers can filter mixed sets. */
        fun parse(key: String): GroupKey? {
            if (FavoriteKind.fromKey(key) != FavoriteKind.GROUP) return null
            val body = FavoriteKind.itemIdOf(key)
            val scope = GroupScope.fromId(body.substringBefore('|', "")) ?: return null
            val name = body.substringAfter('|', "")
            return name.takeIf { it.isNotBlank() }?.let { GroupKey(scope, it) }
        }
    }
}

/**
 * Favourites per profile, stored as item keys (`live:<id>`, `vod:<id>`, `series:<id>`) and
 * group keys (`group:live|<name>`, `group:vod|<name>`, `group:series|<name>`).
 *
 * Keys only reference provider ids, so nothing about the account leaves the device. A missing
 * item (provider removed it, or the catalog failed to load) never removes its key: the favourite
 * simply is not rendered until the item is available again.
 */
class FavoritesStore(context: Context) {

    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(sourceId: String): Set<String> =
        preferences.getStringSet(key(sourceId), emptySet())?.toSet().orEmpty()

    /** Toggles [itemKey] (already prefixed, e.g. `live:xt_101`). */
    fun toggle(sourceId: String, itemKey: String): Set<String> {
        if (itemKey.isBlank()) return load(sourceId)
        val updated = load(sourceId).toMutableSet()
        if (!updated.add(itemKey)) updated.remove(itemKey)
        persist(sourceId, updated)
        return updated
    }

    fun toggle(sourceId: String, kind: FavoriteKind, itemId: String): Set<String> =
        if (itemId.isBlank()) load(sourceId) else toggle(sourceId, kind.key(itemId))

    fun isFavorite(sourceId: String, key: String): Boolean = load(sourceId).contains(key)

    fun ofKind(sourceId: String, kind: FavoriteKind): Set<String> =
        load(sourceId).filterTo(linkedSetOf()) { FavoriteKind.fromKey(it) == kind }

    fun count(sourceId: String): Int = load(sourceId).size

    fun clear(sourceId: String): Set<String> {
        preferences.edit().remove(key(sourceId)).apply()
        return emptySet()
    }

    private fun persist(sourceId: String, keys: Set<String>) {
        // StringSet has no order and no duplicates, so toggling cannot create duplicates even
        // if two cards show the same provider id.
        preferences.edit().putStringSet(key(sourceId), keys).apply()
    }

    private fun key(sourceId: String): String = "favorites_$sourceId"

    private companion object {
        const val PREFERENCES_NAME = "northstream_favorites"
    }
}
