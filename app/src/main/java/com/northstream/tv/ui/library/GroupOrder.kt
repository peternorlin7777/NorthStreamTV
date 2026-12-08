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
 * The group that takes over the focus after [justStarred] was saved: the next group in the
 * provider's own (already filtered) order that has no star yet.
 *
 * The name is the identity, never a list position: the rail is reordered between the press and the
 * focus, so the group that follows has to be looked up in the order the viewer learned, not in the
 * order currently on screen. A group without a key cannot be starred and is therefore no target.
 * Returns null when nothing after [justStarred] is left to save, which is the caller's cue to keep
 * the focus where it is.
 */
internal fun nextGroupToStar(
    providerOrder: List<String>,
    scope: GroupScope,
    justStarred: String,
    favorites: Set<String>,
): String? {
    val start = providerOrder.indexOf(justStarred)
    if (start < 0) return null
    for (index in start + 1 until providerOrder.size) {
        val name = providerOrder[index]
        val key = groupFavoriteKey(scope, name) ?: continue
        if (!favorites.contains(key)) return name
    }
    return null
}

/**
 * The D-pad stop that should own the focus after one group's star was pressed.
 *
 * Saving a group moves it to the top of the rail, so the focus goes on to the next group that still
 * has no star: a viewer can then save a run of groups with OK alone instead of walking back down
 * the list after every press. Taking a star back is an undo and keeps the focus on the same group,
 * and so does the last card of the list, where nothing is left to save.
 */
internal fun focusAfterGroupStar(
    providerOrder: List<String>,
    scope: GroupScope,
    name: String,
    starred: Boolean,
    favorites: Set<String>,
): String = if (starred) {
    name
} else {
    nextGroupToStar(providerOrder, scope, name, favorites) ?: name
}

/**
 * The stored favourite key of one group in one section, or null when the name cannot be a group.
 *
 * One place builds the key so the rails, the chips and the save pill can never disagree about which
 * string a star belongs to.
 */
internal fun groupFavoriteKey(scope: GroupScope, name: String): String? =
    GroupKey.of(scope, name)?.key
