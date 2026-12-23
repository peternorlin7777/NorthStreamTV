package com.northstream.tv.ui.mytv

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.northstream.tv.R
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.local.MytvBackupManager
import com.northstream.tv.data.local.SourceStore
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Backup and restore on a real device: the restore screen writes the restored data through the
 * real stores and hands the disabled ids back to the shell on the main thread.
 */
@RunWith(AndroidJUnit4::class)
class MytvBackupRestoreInstrumentedTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private val first = PlaylistSource(
        id = "b_device_one",
        name = "Vardagsrummet",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-secret",
    )

    private val second = PlaylistSource(
        id = "b_device_two",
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
        clearPreferences()
        manager = MytvBackupManager(context)
        manager.backupFile().delete()
        sourceStore = SourceStore(context, cipher)
        favoritesStore = FavoritesStore(context)
        continueWatchingStore = ContinueWatchingStore(context)
        catalogSettings = CatalogSettings(context)
    }

    @After
    fun tearDown() {
        manager.backupFile().delete()
        clearPreferences()
    }

    private fun clearPreferences() {
        listOf(
            "northstream_sources",
            "northstream_favorites",
            "northstream_playback",
            "northstream_catalogs",
            "northstream_mytv_sources",
        ).forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun restoreScreenRestoresDataAndHandsDisabledIdsBackOnTheMainThread() {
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
        catalogSettings.setShowContinueWatching(first.id, false)

        val backedUp = runBlocking {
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

        // Remove everything the restore must bring back.
        sourceStore.delete(second.id)
        favoritesStore.clear(first.id)
        continueWatchingStore.clear(first.id)

        var restoredDisabled: Set<String>? = null
        var callbackOnMain = false
        compose.setContent {
            NorthStreamMobileTheme {
                MytvBackupScreen(
                    sources = listOf(first),
                    sourceStore = sourceStore,
                    favoritesStore = favoritesStore,
                    continueWatchingStore = continueWatchingStore,
                    catalogSettings = catalogSettings,
                    disabledSourceIds = emptySet(),
                    onRestored = { ids ->
                        restoredDisabled = ids
                        callbackOnMain = Looper.myLooper() == Looper.getMainLooper()
                    },
                    onBack = {},
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("mytv_restore_run").performClick()
        compose.waitUntil(timeoutMillis = 10_000) { restoredDisabled != null }

        assertEquals(setOf(first.id), restoredDisabled)
        assertTrue("the shell callback must run on the main thread", callbackOnMain)
        compose.onNodeWithTag("mytv_backup_status")
            .assertTextEquals(context.getString(R.string.mytv_restore_done, 2))

        val restored = sourceStore.load().associateBy { it.id }
        assertEquals("the existing password is kept", "synthetic-secret", restored[first.id]?.password)
        assertTrue("the deleted source is back", restored.containsKey(second.id))
        assertTrue(favoritesStore.load(first.id).contains("vod:1"))
        assertEquals(600_000L, continueWatchingStore.resumable(first.id).single().positionMs)
        assertFalse(catalogSettings.showContinueWatching(first.id))
    }
}
