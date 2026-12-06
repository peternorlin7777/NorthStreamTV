package com.northstream.tv.ui.library

import com.northstream.tv.data.local.GroupScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The rail order is the provider's order plus one rule: saved groups first.
 *
 * These are the counter-proofs for that rule — a star must move its own group and nothing else, a
 * star from another section must move nothing at all, and a list with no stars must be handed back
 * exactly as it came (same instance), so the default look never changes.
 */
class GroupOrderTest {

    private val groups = listOf("MTI MALTA", "SWEDEN SPORT", "UK", "SWEDEN HD & HEVC")

    @Test
    fun `saved groups come first and both halves keep the provider order`() {
        val favorites = setOf("group:live|SWEDEN HD & HEVC", "group:live|UK")

        // Both saved groups keep their provider order (UK before SWEDEN HD & HEVC), and so do
        // the remaining ones (MTI MALTA before SWEDEN SPORT).
        assertEquals(
            listOf("UK", "SWEDEN HD & HEVC", "MTI MALTA", "SWEDEN SPORT"),
            orderGroups(groups, GroupScope.LIVE, favorites),
        )
    }

    @Test
    fun `without favourites the list is returned untouched`() {
        assertSame(groups, orderGroups(groups, GroupScope.LIVE, emptySet()))
        assertSame(groups, orderGroups(groups, GroupScope.LIVE, setOf("live:xt_1")))
    }

    @Test
    fun `another section's stars do not order this one`() {
        val favorites = setOf("group:vod|UK", "group:series|MTI MALTA")

        assertSame(groups, orderGroups(groups, GroupScope.LIVE, favorites))
        assertEquals(
            listOf("UK", "MTI MALTA", "SWEDEN SPORT", "SWEDEN HD & HEVC"),
            orderGroups(groups, GroupScope.MOVIES, favorites),
        )
        assertEquals(
            listOf("MTI MALTA", "SWEDEN SPORT", "UK", "SWEDEN HD & HEVC"),
            orderGroups(groups, GroupScope.SERIES, favorites),
        )
    }

    @Test
    fun `blank names have no key and never count as starred`() {
        val withBlanks = listOf("", "Sport", "   ", "Nyheter")

        assertEquals(
            listOf("Sport", "", "   ", "Nyheter"),
            orderGroups(withBlanks, GroupScope.LIVE, setOf("group:live|Sport")),
        )
    }

    @Test
    fun `a duplicated group name is ordered as one group`() {
        val duplicates = listOf("Sport", "Film", "Sport")

        assertEquals(
            listOf("Sport", "Sport", "Film"),
            orderGroups(duplicates, GroupScope.LIVE, setOf("group:live|Sport")),
        )
    }

    @Test
    fun `a removed group leaves an inert key and a returning name gets its star back`() {
        val favorites = setOf("group:series|Borttagen")
        assertSame(groups, orderGroups(groups, GroupScope.SERIES, favorites))

        val returned = groups + "Borttagen"
        assertEquals(
            listOf("Borttagen", "MTI MALTA", "SWEDEN SPORT", "UK", "SWEDEN HD & HEVC"),
            orderGroups(returned, GroupScope.SERIES, favorites),
        )
    }

    @Test
    fun `the key is built once for the rail the chips and the save pill`() {
        assertEquals("group:live|Sport", groupFavoriteKey(GroupScope.LIVE, " Sport "))
        assertEquals("group:vod|Sport", groupFavoriteKey(GroupScope.MOVIES, "Sport"))
        assertEquals("group:series|Sport", groupFavoriteKey(GroupScope.SERIES, "Sport"))
        assertEquals(null, groupFavoriteKey(GroupScope.LIVE, "   "))
    }
}
