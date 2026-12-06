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

/**
 * Group favourites of the three sections, read back from a new store instance.
 *
 * The keys only ever reference a section and a provider group name, so nothing about the account
 * leaves the device and a restarted app finds exactly the groups it saved — for its own profile
 * only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GroupFavoriteStorageTest {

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
    fun `all three sections survive a restart and stay apart`() {
        store.toggle("xt", FavoriteKind.GROUP, "live|Sport")
        store.toggle("xt", FavoriteKind.GROUP, "vod|Sport")
        store.toggle("xt", FavoriteKind.GROUP, "series|Sport")

        val reopened = FavoritesStore(context)

        assertEquals(3, reopened.count("xt"))
        assertTrue(reopened.isFavorite("xt", "group:live|Sport"))
        assertTrue(reopened.isFavorite("xt", "group:vod|Sport"))
        assertTrue(reopened.isFavorite("xt", "group:series|Sport"))
        assertEquals(
            setOf("group:live|Sport", "group:vod|Sport", "group:series|Sport"),
            reopened.ofKind("xt", FavoriteKind.GROUP),
        )
    }

    @Test
    fun `another profile sees none of them`() {
        store.toggle("xt", FavoriteKind.GROUP, "live|Sport")

        val reopened = FavoritesStore(context)

        assertTrue(reopened.isFavorite("xt", "group:live|Sport"))
        assertFalse(reopened.isFavorite("other", "group:live|Sport"))
        assertEquals(0, reopened.ofKind("other", FavoriteKind.GROUP).size)
    }

    @Test
    fun `a group that disappears keeps its key and a returning name is still starred`() {
        store.toggle("xt", FavoriteKind.GROUP, "vod|Drama")

        // The catalog no longer lists "Drama": the store is untouched and answers for the key.
        assertEquals(setOf("group:vod|Drama"), store.ofKind("xt", FavoriteKind.GROUP))
        assertTrue(store.isFavorite("xt", "group:vod|Drama"))

        // A new store after a restart, with the group back in the catalog, still answers yes.
        val reopened = FavoritesStore(context)
        assertTrue(reopened.isFavorite("xt", "group:vod|Drama"))
    }

    @Test
    fun `a group star never touches the individual favourites`() {
        store.toggle("xt", FavoriteKind.CHANNEL, "xt_101")
        store.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        store.toggle("xt", FavoriteKind.SERIES, "series_900")

        store.toggle("xt", FavoriteKind.GROUP, "live|Sport")
        store.toggle("xt", FavoriteKind.GROUP, "vod|Drama")
        store.toggle("xt", FavoriteKind.GROUP, "series|Komedi")

        assertEquals(setOf("live:xt_101"), store.ofKind("xt", FavoriteKind.CHANNEL))
        assertEquals(setOf("vod:vod_501"), store.ofKind("xt", FavoriteKind.MOVIE))
        assertEquals(setOf("series:series_900"), store.ofKind("xt", FavoriteKind.SERIES))
    }
}
