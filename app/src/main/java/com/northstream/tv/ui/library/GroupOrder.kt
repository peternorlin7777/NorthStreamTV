package com.northstream.tv.ui.library

import com.northstream.tv.data.local.GroupKey
import com.northstream.tv.data.local.GroupScope

/**
 * Saved groups first, the provider's own order inside both halves.
 *
 * The group rails deliberately do not sort alphabetically: a provider's category order is the only
 * order a viewer has learned (and the one the panel publishes), so starring a group must only move
 * that group up, never reshuffle the rest. [partition] is stable, which is what keeps the original
 * order inside the starred groups and inside the remaining ones.
 *
 * The scope is part of the key, so a Live-TV star can never order the movie or series rail.
 * A blank or unknown name has no key and therefore never counts as starred.
 */
internal fun orderGroups(
    groups: List<String>,
    scope: GroupScope,
    favorites: Set<String>,
): List<String> {
    if (groups.size < 2 || favorites.isEmpty()) return groups
    val (starred, rest) = groups.partition { name ->
        val key = groupFavoriteKey(scope, name)
        key != null && favorites.contains(key)
    }
    return if (starred.isEmpty()) groups else starred + rest
}

/**
 * The stored favourite key of one group in one section, or null when the name cannot be a group.
 *
 * One place builds the key so the rails, the chips and the save pill can never disagree about which
 * string a star belongs to.
 */
internal fun groupFavoriteKey(scope: GroupScope, name: String): String? =
    GroupKey.of(scope, name)?.key
