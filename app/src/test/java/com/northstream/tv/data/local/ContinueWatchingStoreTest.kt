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
class ContinueWatchingStoreTest {

    private lateinit var context: Context
    private var now = 1_000_000L
    private lateinit var store: ContinueWatchingStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        now = 1_000_000L
        store = ContinueWatchingStore(context) { now }
    }

    private fun entry(
        key: String = "vod:vod_501",
        positionMs: Long = 60_000,
        durationMs: Long = 3_600_000,
    ) = ContinueWatchingEntry(
        key = key,
        title = "Testfilm",
        subtitle = "Action",
        imageUrl = "https://example.com/poster.jpg",
        positionMs = positionMs,
        durationMs = durationMs,
    )

    @Test
    fun `recorded position is returned for the same key`() {
        store.record("xt", entry())

        assertEquals(60_000, store.positionFor("xt", "vod:vod_501"))
        assertEquals(0, store.positionFor("xt", "vod_999"))
        assertEquals(0, store.positionFor("xt", null))
    }

    @Test
    fun `resumable entries exclude finished items`() {
        store.record("xt", entry(key = "vod:vod_1", positionMs = 60_000))
        store.record("xt", entry(key = "vod:vod_2", positionMs = 3_590_000))

        val resumable = store.resumable("xt")
        assertEquals(listOf("vod:vod_1"), resumable.map { it.key })
        // A finished item is forgotten so it is not offered again.
        assertEquals(0, store.positionFor("xt", "vod:vod_2"))
    }

    @Test
    fun `recording the same item replaces the previous position`() {
        store.record("xt", entry(positionMs = 60_000))
        now += 5_000
        store.record("xt", entry(positionMs = 120_000))

        assertEquals(1, store.load("xt").size)
        assertEquals(120_000, store.positionFor("xt", "vod:vod_501"))
        assertEquals(now, store.load("xt").first().updatedAtMillis)
    }

    @Test
    fun `list is bounded and keeps the newest items`() {
        repeat(25) { index ->
            now += 1_000
            store.record("xt", entry(key = "vod:vod_$index", positionMs = 10_000))
        }

        val entries = store.load("xt")
        assertEquals(20, entries.size)
        assertEquals("vod:vod_24", entries.first().key)
        assertEquals(0, store.positionFor("xt", "vod:vod_0"))
    }

    @Test
    fun `profiles are isolated and can be cleared separately`() {
        store.record("xt", entry())
        store.record("other", entry(key = "vod:vod_777"))

        assertEquals(1, store.load("xt").size)
        assertEquals(1, store.load("other").size)

        store.clear("xt")
        assertTrue(store.load("xt").isEmpty())
        assertEquals(1, store.load("other").size)
    }

    @Test
    fun `stored payload contains no stream url or credentials`() {
        store.record("xt", entry())

        val raw = context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .getString("continue_xt", null)
            .orEmpty()

        // Poster/logo URLs are metadata; stream URLs with credentials are never stored.
        assertFalse(raw.contains("/movie/"))
        assertFalse(raw.contains("/live/"))
        assertFalse(raw.contains("synthetic-pass"))
        assertTrue(raw.contains("vod_501"))
    }

    @Test
    fun `corrupt payload reads as empty instead of crashing`() {
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().putString("continue_xt", "{not json").commit()

        assertTrue(store.load("xt").isEmpty())
        assertEquals(0, store.positionFor("xt", "vod:vod_501"))
    }

    @Test
    fun `episode metadata survives a restart so the right episode can be reopened`() {
        store.record(
            "xt",
            ContinueWatchingEntry(
                key = "series_ep:ep_7",
                title = "Testserie",
                positionMs = 120_000,
                durationMs = 2_400_000,
                seriesProviderId = "900",
                seriesName = "Testserie",
                seasonNumber = 2,
                episodeNumber = 3,
                episodeTitle = "Tredje avsnittet",
            ),
        )

        // A new store instance reads the same preferences, as after an app restart.
        val reopened = ContinueWatchingStore(context) { now }
        val entry = reopened.resumable("xt").single()

        assertTrue(entry.isEpisode)
        assertEquals("900", entry.seriesProviderId)
        assertEquals("Testserie", entry.seriesName)
        assertEquals(2, entry.seasonNumber)
        assertEquals(3, entry.episodeNumber)
        assertEquals("Tredje avsnittet", entry.episodeTitle)
    }

    @Test
    fun `entries saved before episode metadata existed still load`() {
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit()
            .putString(
                "continue_xt",
                """[{"key":"series_ep:old","title":"Gammal serie","positionMs":60000,"durationMs":3600000,"updatedAtMillis":1000000}]""",
            )
            .commit()

        val entry = store.resumable("xt").single()

        assertEquals("series_ep:old", entry.key)
        // Without the series id the episode cannot be reopened, but the position is kept.
        assertFalse(entry.isEpisode)
    }

    @Test
    fun `zero position removes the entry`() {
        store.record("xt", entry())
        store.record("xt", entry(positionMs = 0))

        assertTrue(store.load("xt").isEmpty())
    }
}
