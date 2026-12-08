package com.northstream.tv.ui.library

import com.northstream.tv.data.local.GroupScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    // ---- focus after a star (12.8.1) -------------------------------------------------------

    @Test
    fun `a run of stars walks the provider order without going back`() {
        val provider = listOf("Svensk TV 1", "Svensk TV 2", "Svensk TV 3", "Svensk TV 4")
        var favorites = emptySet<String>()

        // First press: Svensk TV 2 takes the focus, and the saved group leads the rail.
        assertEquals(
            "Svensk TV 2",
            focusAfterGroupStar(provider, GroupScope.LIVE, "Svensk TV 1", false, favorites),
        )
        favorites = favorites + "group:live|Svensk TV 1"
        assertEquals(
            listOf("Svensk TV 1", "Svensk TV 2", "Svensk TV 3", "Svensk TV 4"),
            orderGroups(provider, GroupScope.LIVE, favorites),
        )

        // Second press, on the star the focus now owns.
        assertEquals(
            "Svensk TV 3",
            focusAfterGroupStar(provider, GroupScope.LIVE, "Svensk TV 2", false, favorites),
        )
        favorites = favorites + "group:live|Svensk TV 2"
        assertEquals(
            listOf("Svensk TV 1", "Svensk TV 2", "Svensk TV 3", "Svensk TV 4"),
            orderGroups(provider, GroupScope.LIVE, favorites),
        )

        assertEquals(
            "Svensk TV 4",
            focusAfterGroupStar(provider, GroupScope.LIVE, "Svensk TV 3", false, favorites),
        )
    }

    @Test
    fun `a group that is already saved is skipped`() {
        val favorites = setOf("group:live|SWEDEN SPORT")

        assertEquals(
            "UK",
            nextGroupToStar(groups, GroupScope.LIVE, "MTI MALTA", favorites),
        )
    }

    @Test
    fun `the last group leaves the focus where it is`() {
        // Nothing follows the last group of the rail, so the star that was pressed keeps it.
        assertNull(nextGroupToStar(groups, GroupScope.LIVE, "SWEDEN HD & HEVC", emptySet()))
        assertEquals(
            "SWEDEN HD & HEVC",
            focusAfterGroupStar(groups, GroupScope.LIVE, "SWEDEN HD & HEVC", false, emptySet()),
        )

        // Every other group already has a star: nothing is left to save, same answer.
        val allButLast = setOf(
            "group:live|MTI MALTA",
            "group:live|SWEDEN SPORT",
            "group:live|UK",
        )
        assertNull(nextGroupToStar(groups, GroupScope.LIVE, "SWEDEN HD & HEVC", allButLast))
    }

    @Test
    fun `taking a star back keeps the focus on that group`() {
        // The undo path never looks at the next group, even when there is one.
        assertEquals(
            "MTI MALTA",
            focusAfterGroupStar(groups, GroupScope.LIVE, "MTI MALTA", true, emptySet()),
        )
    }

    @Test
    fun `a name outside the rail has no successor`() {
        assertNull(nextGroupToStar(groups, GroupScope.LIVE, "Borttagen", emptySet()))
        assertEquals(
            "Borttagen",
            focusAfterGroupStar(groups, GroupScope.LIVE, "Borttagen", false, emptySet()),
        )
    }

    @Test
    fun `a group without a key is never a focus target`() {
        val withBlanks = listOf("Sport", "", "   ", "Nyheter")

        assertEquals("Nyheter", nextGroupToStar(withBlanks, GroupScope.LIVE, "Sport", emptySet()))
    }

    @Test
    fun `another section's star does not hide a group`() {
        val favorites = setOf("group:vod|SWEDEN SPORT")

        assertEquals(
            "SWEDEN SPORT",
            nextGroupToStar(groups, GroupScope.LIVE, "MTI MALTA", favorites),
        )
        assertEquals(
            "UK",
            nextGroupToStar(groups, GroupScope.MOVIES, "SWEDEN SPORT", favorites),
        )
    }

    @Test
    fun `the successor comes from the filtered rail only`() {
        // The group filter hid UK; a hidden group can never take the focus.
        val filtered = listOf("MTI MALTA", "SWEDEN SPORT")

        assertEquals("SWEDEN SPORT", nextGroupToStar(filtered, GroupScope.LIVE, "MTI MALTA", emptySet()))
        assertNull(nextGroupToStar(filtered, GroupScope.LIVE, "SWEDEN SPORT", emptySet()))
        assertEquals(
            "SWEDEN SPORT",
            focusAfterGroupStar(filtered, GroupScope.LIVE, "SWEDEN SPORT", false, emptySet()),
        )
    }

    @Test
    fun `the successor walks past a run of saved groups`() {
        val favorites = setOf("group:live|SWEDEN SPORT", "group:live|UK")

        assertEquals(
            "SWEDEN HD & HEVC",
            nextGroupToStar(groups, GroupScope.LIVE, "MTI MALTA", favorites),
        )
    }
}
