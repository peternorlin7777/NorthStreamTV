package com.northstream.tv.ui.library

import com.northstream.tv.data.model.ContentSort
import java.text.Collator
import java.util.Locale

/**
 * What one catalog is ordered by: the chosen order plus the fields it needs from every item.
 *
 * Items that lack the field an order needs (no rating, no added date) are placed last instead of
 * counting as zero, so "highest rating" never opens with a row of unrated titles. Sorting is
 * stable, so items the provider orders the same way keep that order inside a tie.
 */
class CatalogSort<T>(
    val selected: ContentSort = ContentSort.DEFAULT,
    val options: List<ContentSort> = ContentSort.contentOptions,
    val title: (T) -> String,
    val addedAt: (T) -> Long? = { null },
    val rating: (T) -> Double? = { null },
    val year: (T) -> Int? = { null },
) {

    /** The list in the chosen order; [ContentSort.DEFAULT] returns the same instance untouched. */
    fun apply(items: List<T>): List<T> = when (selected) {
        ContentSort.DEFAULT -> items
        ContentSort.TITLE_ASC -> items.sortedWith(titleOrder(reversed = false))
        ContentSort.TITLE_DESC -> items.sortedWith(titleOrder(reversed = true))
        ContentSort.NEWEST -> items.sortedWith(byAdded)
        ContentSort.RATING -> items.sortedWith(byRating)
        ContentSort.YEAR -> items.sortedWith(byYear)
    }

    private fun titleOrder(reversed: Boolean): Comparator<T> {
        // Swedish collation, so Å, Ä and Ö land after Z instead of between A and B, and upper
        // and lower case keep the same order.
        val collator = Collator.getInstance(Locale("sv", "SE")).apply { strength = Collator.SECONDARY }
        val ascending = Comparator<T> { a, b -> collator.compare(title(a), title(b)) }
        return if (reversed) ascending.reversed() else ascending
    }

    private val byAdded = Comparator<T> { a, b ->
        compareDescending(addedAt(a), addedAt(b))
    }

    private val byRating = Comparator<T> { a, b ->
        compareDescending(rating(a), rating(b))
    }

    private val byYear = Comparator<T> { a, b ->
        compareDescending(year(a), year(b))
    }

    /** Biggest value first, with missing values at the end in both directions. */
    private fun <V : Comparable<V>> compareDescending(a: V?, b: V?): Int = when {
        a == null && b == null -> 0
        a == null -> 1
        b == null -> -1
        else -> b.compareTo(a)
    }
}
