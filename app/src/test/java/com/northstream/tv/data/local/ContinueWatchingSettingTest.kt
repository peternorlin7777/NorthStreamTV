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
 * The per-profile choice "Show Continue watching on the home screen".
 *
 * The default is ON, the value is stored by `source.id` and survives a new store instance. Turning
 * the row off or on never touches the saved playback positions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ContinueWatchingSettingTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("northstream_catalogs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun `a new profile shows the continue watching row`() {
        assertTrue(CatalogSettings(context).showContinueWatching("profil-a"))
    }

    @Test
    fun `the choice is stored per profile and survives a new instance`() {
        CatalogSettings(context).setShowContinueWatching("profil-a", false)

        assertFalse(
            "a new instance must read the stored choice",
            CatalogSettings(context).showContinueWatching("profil-a"),
        )
        assertTrue(
            "another profile keeps its own default",
            CatalogSettings(context).showContinueWatching("profil-b"),
        )
    }

    @Test
    fun `turning the row off and on never touches the saved positions`() {
        val store = ContinueWatchingStore(context)
        store.record(
            "profil-a",
            ContinueWatchingEntry(
                key = "vod:vod_501",
                title = "Testfilm",
                positionMs = 60_000,
                durationMs = 3_600_000,
            ),
        )
        val settings = CatalogSettings(context)

        settings.setShowContinueWatching("profil-a", false)
        assertEquals(
            "the position must still be there when the row is hidden",
            listOf("vod:vod_501"),
            store.resumable("profil-a").map { it.key },
        )

        settings.setShowContinueWatching("profil-a", true)
        assertEquals(
            "the same position is shown again",
            listOf("vod:vod_501"),
            store.resumable("profil-a").map { it.key },
        )
    }

    @Test
    fun `the clear action still works while the row is hidden`() {
        val store = ContinueWatchingStore(context)
        store.record(
            "profil-a",
            ContinueWatchingEntry(
                key = "vod:1",
                title = "Film",
                positionMs = 1_000,
                durationMs = 10_000,
            ),
        )
        CatalogSettings(context).setShowContinueWatching("profil-a", false)

        store.clear("profil-a")

        assertTrue(store.resumable("profil-a").isEmpty())
    }
}
