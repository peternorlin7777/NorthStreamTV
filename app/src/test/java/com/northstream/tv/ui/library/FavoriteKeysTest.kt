package com.northstream.tv.ui.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The favourite snapshot is what makes the panes skippable: it has to compare by content and it
 * has to be genuinely immutable, otherwise the `@Immutable` promise would be a lie and Compose
 * would skip a pane that really changed.
 */
class FavoriteKeysTest {

    @Test
    fun `two snapshots with the same keys are equal`() {
        val first = FavoriteKeys(setOf("live:xt_1", "vod:vod_2"))
        val second = FavoriteKeys(setOf("vod:vod_2", "live:xt_1"))

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }

    @Test
    fun `a different key makes a different snapshot`() {
        assertNotEquals(FavoriteKeys(setOf("live:xt_1")), FavoriteKeys(setOf("live:xt_2")))
    }

    @Test
    fun `the snapshot keeps its own copy of the keys`() {
        val source = mutableSetOf("live:xt_1")
        val snapshot = FavoriteKeys(source)

        source.add("vod:vod_2")

        assertEquals(1, snapshot.size)
        assertFalse(snapshot.contains("vod:vod_2"))
    }

    @Test
    fun `an empty profile shares one snapshot`() {
        assertSame(FavoriteKeys.Empty, FavoriteKeys(emptySet()))
        assertTrue(FavoriteKeys.Empty.isEmpty)
        assertEquals(0, FavoriteKeys.Empty.size)
    }

    @Test
    fun `the snapshot answers the lookups the panes use`() {
        val snapshot = FavoriteKeys(setOf("live:xt_1", "series:series_9"))

        assertTrue(snapshot.contains("series:series_9"))
        assertFalse(snapshot.contains("vod:vod_2"))
        assertTrue(snapshot.any { it.startsWith("live:") })
        assertEquals(setOf("live:xt_1", "series:series_9"), snapshot.asSet())
    }
}
