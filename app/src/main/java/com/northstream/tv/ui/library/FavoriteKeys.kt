package com.northstream.tv.ui.library

import androidx.compose.runtime.Immutable

/**
 * Read-only snapshot of a profile's favourite keys, handed to the panes instead of the raw set.
 *
 * The panes used to take `Set<String>`. A set is an interface, so the Compose compiler reports it
 * as unstable and compares it by instance: starring anything anywhere in the workspace produced a
 * new set and re-ran every pane that had it as a parameter, even where the pane's own rows were
 * untouched. This wrapper is a value — built once per change with `remember(favorites)` and
 * compared by content — so a pane is only recomposed when the favourites it actually shows changed.
 *
 * The incoming set is copied on construction and never handed out as a mutable collection, which is
 * what makes the [Immutable] promise true rather than hopeful: nothing can change this snapshot
 * after it was created.
 */
@Immutable
class FavoriteKeys private constructor(private val keys: Set<String>) {

    val size: Int get() = keys.size

    val isEmpty: Boolean get() = keys.isEmpty()

    fun contains(key: String): Boolean = keys.contains(key)

    fun any(predicate: (String) -> Boolean): Boolean = keys.any(predicate)

    /** The keys as a read-only set, for the helpers that group or count them. */
    fun asSet(): Set<String> = keys

    override fun equals(other: Any?): Boolean =
        this === other || (other is FavoriteKeys && keys == other.keys)

    override fun hashCode(): Int = keys.hashCode()

    companion object {
        /** Shared empty snapshot, so a profile without favourites does not allocate one. */
        val Empty = FavoriteKeys(emptySet())

        operator fun invoke(keys: Set<String>): FavoriteKeys =
            if (keys.isEmpty()) Empty else FavoriteKeys(keys.toSet())
    }
}
