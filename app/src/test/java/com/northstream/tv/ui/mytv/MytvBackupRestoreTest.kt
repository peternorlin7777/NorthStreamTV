package com.northstream.tv.ui.mytv

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.local.MytvBackupManager
import com.northstream.tv.data.local.MytvRestoreResult
import com.northstream.tv.data.local.SourceStore
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Backup and restore after the review fixes: restore returns the disabled ids with its result (so
 * the screen applies them on the main thread), a failed source save is not counted, and the
 * stored password is kept while the backup file itself never contains it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class MytvBackupRestoreTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private val first = PlaylistSource(
        id = "b_one",
        name = "Vardagsrummet",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-secret",
    )

    private val second = PlaylistSource(
        id = "b_two",
        name = "Sovrummet",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "otheruser",
        password = "other-secret",
    )

    private lateinit var sourceStore: SourceStore
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var continueWatchingStore: ContinueWatchingStore
    private lateinit var catalogSettings: CatalogSettings
    private lateinit var manager: MytvBackupManager

    @Before
    fun setUp() {
        listOf(
            "northstream_sources",
            "northstream_favorites",
            "northstream_playback",
            "northstream_catalogs",
        ).forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        manager = MytvBackupManager(context)
        manager.backupFile().delete()
        sourceStore = SourceStore(context, cipher)
        favoritesStore = FavoritesStore(context)
        continueWatchingStore = ContinueWatchingStore(context)
        catalogSettings = CatalogSettings(context)
    }

    @Test
    fun `restore keeps the stored password and returns the disabled ids`() {
        sourceStore.save(first)
        sourceStore.save(second)
        favoritesStore.toggle(first.id, "vod:1")
        continueWatchingStore.record(
            first.id,
            ContinueWatchingEntry(
                key = "vod:1",
                title = "Film",
                positionMs = 600_000,
                durationMs = 3_600_000,
            ),
        )
        catalogSettings.refreshIntervalHours = 168
        catalogSettings.setShowContinueWatching(first.id, false)

        val backedUp = kotlinx.coroutines.runBlocking {
            manager.backup(
                sources = listOf(first, second),
                favoritesStore = favoritesStore,
                continueWatchingStore = continueWatchingStore,
                catalogSettings = catalogSettings,
                disabledSourceIds = setOf(first.id),
            )
        }
        assertTrue("the backup file was written", backedUp)
        val json = manager.backupFile().readText()
        assertFalse("the password must never reach the backup file", json.contains("synthetic-secret"))

        // Change everything, then restore.
        sourceStore.delete(second.id)
        favoritesStore.clear(first.id)
        continueWatchingStore.clear(first.id)
        catalogSettings.refreshIntervalHours = 72
        catalogSettings.setShowContinueWatching(first.id, true)

        val result = kotlinx.coroutines.runBlocking {
            manager.restore(
                sourceStore = sourceStore,
                favoritesStore = favoritesStore,
                continueWatchingStore = continueWatchingStore,
                catalogSettings = catalogSettings,
            )
        }

        assertEquals(
            MytvRestoreResult.Restored(sourceCount = 2, disabledSourceIds = setOf(first.id)),
            result,
        )
        val restored = sourceStore.load().associateBy { it.id }
        assertEquals("the existing password is kept", "synthetic-secret", restored[first.id]?.password)
        assertTrue("the deleted source is back", restored.containsKey(second.id))
        assertTrue(favoritesStore.load(first.id).contains("vod:1"))
        assertEquals(600_000L, continueWatchingStore.resumable(first.id).single().positionMs)
        assertEquals(168, catalogSettings.refreshIntervalHours)
        assertFalse(catalogSettings.showContinueWatching(first.id))
    }

    @Test
    fun `a failed source save is not counted and its disabled flag is not applied`() {
        favoritesStore.toggle(first.id, "vod:9")
        val backedUp = kotlinx.coroutines.runBlocking {
            manager.backup(
                sources = listOf(first, second),
                favoritesStore = favoritesStore,
                continueWatchingStore = continueWatchingStore,
                catalogSettings = catalogSettings,
                disabledSourceIds = setOf(first.id, second.id),
            )
        }
        assertTrue(backedUp)
        favoritesStore.clear(first.id)

        val saved = mutableListOf<PlaylistSource>()
        val result = kotlinx.coroutines.runBlocking {
            manager.restoreWith(
                saveSource = { source ->
                    if (source.id == first.id) error("disk full")
                    saved += source
                },
                favoritesStore = favoritesStore,
                continueWatchingStore = continueWatchingStore,
                catalogSettings = catalogSettings,
            )
        }

        assertEquals(listOf(second.id), saved.map { it.id })
        assertEquals(
            MytvRestoreResult.Restored(sourceCount = 1, disabledSourceIds = setOf(second.id)),
            result,
        )
        assertTrue(
            "favourites are only restored for a source that was saved",
            favoritesStore.load(first.id).isEmpty(),
        )
    }

    @Test
    fun `the restore screen hands the disabled ids back to the shell`() {
        sourceStore.save(first)
        val backedUp = kotlinx.coroutines.runBlocking {
            manager.backup(
                sources = listOf(first),
                favoritesStore = favoritesStore,
                continueWatchingStore = continueWatchingStore,
                catalogSettings = catalogSettings,
                disabledSourceIds = setOf(first.id),
            )
        }
        assertTrue(backedUp)

        var restoredDisabled: Set<String>? = null
        compose.setContent {
            NorthStreamMobileTheme {
                MytvBackupScreen(
                    sources = listOf(first),
                    sourceStore = sourceStore,
                    favoritesStore = favoritesStore,
                    continueWatchingStore = continueWatchingStore,
                    catalogSettings = catalogSettings,
                    disabledSourceIds = emptySet(),
                    onRestored = { ids -> restoredDisabled = ids },
                    onBack = {},
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("mytv_restore_run").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            restoredDisabled != null
        }
        compose.waitForIdle()

        assertEquals(setOf(first.id), restoredDisabled)
        compose.onNodeWithTag("mytv_backup_status")
            .assertTextEquals(context.getString(R.string.mytv_restore_done, 1))
    }
}
