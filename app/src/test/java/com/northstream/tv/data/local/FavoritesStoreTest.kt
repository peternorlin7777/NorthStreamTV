package com.northstream.tv.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FavoritesStoreTest {

    private lateinit var context: Context
    private lateinit var store: FavoritesStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        store = FavoritesStore(context)
    }

    @Test
    fun `channels movies and series are toggled independently`() {
        store.toggle("xt", FavoriteKind.CHANNEL, "xt_101")
        store.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        store.toggle("xt", FavoriteKind.SERIES, "series_900")

        assertEquals(3, store.count("xt"))
        assertTrue(store.isFavorite("xt", "live:xt_101"))
        assertTrue(store.isFavorite("xt", "vod:vod_501"))
        assertTrue(store.isFavorite("xt", "series:series_900"))

        assertEquals(setOf("live:xt_101"), store.ofKind("xt", FavoriteKind.CHANNEL))
        assertEquals(setOf("vod:vod_501"), store.ofKind("xt", FavoriteKind.MOVIE))
        assertEquals(setOf("series:series_900"), store.ofKind("xt", FavoriteKind.SERIES))
    }

    @Test
    fun `toggling the same item twice removes it without duplicates`() {
        store.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        store.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        assertFalse(store.isFavorite("xt", "vod:vod_501"))
        assertTrue(store.load("xt").isEmpty())

        repeat(3) { store.toggle("xt", FavoriteKind.MOVIE, "vod_501") }
        assertEquals(1, store.load("xt").size)
    }

    @Test
    fun `favorites survive a new store instance`() {
        store.toggle("xt", FavoriteKind.CHANNEL, "xt_101")

        val reopened = FavoritesStore(context)
        assertEquals(setOf("live:xt_101"), reopened.load("xt"))
    }

    @Test
    fun `profiles keep their own favorites`() {
        store.toggle("xt", FavoriteKind.CHANNEL, "xt_101")
        store.toggle("other", FavoriteKind.CHANNEL, "other_1")

        assertEquals(setOf("live:xt_101"), store.load("xt"))
        assertEquals(setOf("live:other_1"), store.load("other"))

        store.clear("xt")
        assertTrue(store.load("xt").isEmpty())
        assertEquals(setOf("live:other_1"), store.load("other"))
    }

    @Test
    fun `favorites written by older versions are still readable and toggleable`() {
        // Previous releases stored exactly these keys as a plain string set.
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("favorites_xt", linkedSetOf("live:xt_101", "vod:vod_501"))
            .commit()

        val migrated = FavoritesStore(context)
        assertTrue(migrated.isFavorite("xt", "live:xt_101"))
        assertEquals(2, migrated.count("xt"))

        migrated.toggle("xt", FavoriteKind.CHANNEL, "xt_101")
        assertFalse(migrated.isFavorite("xt", "live:xt_101"))
        assertTrue(migrated.isFavorite("xt", "vod:vod_501"))
    }

    @Test
    fun `blank ids are ignored instead of creating empty keys`() {
        store.toggle("xt", FavoriteKind.MOVIE, "")
        store.toggle("xt", "")
        assertTrue(store.load("xt").isEmpty())
    }

    @Test
    fun `groups are saved per section so identical names stay separate`() {
        store.toggle("xt", FavoriteKind.GROUP, "${GroupScope.LIVE.id}|Sport")
        store.toggle("xt", FavoriteKind.GROUP, "${GroupScope.MOVIES.id}|Sport")

        assertEquals(2, store.count("xt"))
        assertTrue(store.isFavorite("xt", "group:live|Sport"))
        assertTrue(store.isFavorite("xt", "group:vod|Sport"))
        val parsed = store.load("xt").mapNotNull(GroupKey::parse)
        assertEquals(setOf(GroupScope.LIVE, GroupScope.MOVIES), parsed.map { it.scope }.toSet())
        assertEquals(2, parsed.size)
        assertTrue("both sections keep the same name", parsed.all { it.name == "Sport" })

        // Removing one section's group leaves the other one alone.
        store.toggle("xt", FavoriteKind.GROUP, "live|Sport")
        assertEquals(setOf("group:vod|Sport"), store.load("xt"))
    }

    @Test
    fun `group keys round trip and reject malformed values`() {
        val key = checkNotNull(GroupKey.of(GroupScope.SERIES, " Drama & Kriminal "))
        assertEquals("group:series|Drama & Kriminal", key.key)
        assertEquals(GroupKey(GroupScope.SERIES, "Drama & Kriminal"), GroupKey.parse(key.key))

        // An item key is never mistaken for a group.
        assertEquals(null, GroupKey.parse("live:xt_1"))
        assertEquals(null, GroupKey.parse("group:live|"))
        assertEquals(null, GroupKey.parse("group:unknown|Sport"))
        assertEquals(null, GroupKey.parse("group:"))
        assertEquals(null, GroupKey.of(GroupScope.LIVE, "   "))
    }

    @Test
    fun `group favourites persist after reopening the store and remain profile scoped`() {
        store.toggle("xt", FavoriteKind.GROUP, "series|Drama & Action")
        val reopened = FavoritesStore(context)
        val key = "group:series|Drama & Action"

        assertTrue(reopened.isFavorite("xt", key))
        assertFalse(reopened.isFavorite("other", key))

        reopened.toggle("other", FavoriteKind.GROUP, "series|Drama & Action")
        assertEquals(setOf(key), reopened.load("xt"))
        assertEquals(setOf(key), reopened.load("other"))
    }

    @Test
    fun `groups and items of one section are counted independently`() {
        store.toggle("xt", FavoriteKind.CHANNEL, "xt_101")
        store.toggle("xt", FavoriteKind.GROUP, "live|Sport")

        assertEquals(setOf("live:xt_101"), store.ofKind("xt", FavoriteKind.CHANNEL))
        assertEquals(setOf("group:live|Sport"), store.ofKind("xt", FavoriteKind.GROUP))
    }

    @Test
    fun `kind is derived from the stored key prefix`() {
        assertEquals(FavoriteKind.CHANNEL, FavoriteKind.fromKey("live:xt_1"))
        assertEquals(FavoriteKind.MOVIE, FavoriteKind.fromKey("vod:vod_1"))
        assertEquals(FavoriteKind.SERIES, FavoriteKind.fromKey("series:9"))
        assertEquals(FavoriteKind.GROUP, FavoriteKind.fromKey("group:live|Sport"))
        assertEquals(null, FavoriteKind.fromKey("unknown:1"))
        assertEquals("xt_1", FavoriteKind.itemIdOf("live:xt_1"))
    }
}
