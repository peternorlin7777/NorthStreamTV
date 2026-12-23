package com.northstream.tv.ui.library

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.local.FavoriteKind
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.PlaybackSession
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import com.northstream.tv.ui.mytv.MytvRoot
import com.northstream.tv.ui.theme.NorthStreamTheme
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 8.5.2 E: what happens to the library when a profile is left and opened again.
 *
 * The screen is driven exactly like the shells drive it: [ProfileViewModelHost] around
 * `LibraryScreen`/`MytvRoot`, and a null profile meaning "back to the profile list".
 * The repository is the same shape the real one has (a local read per open), with counters so the
 * tests can see that leaving cancels work and that reopening reloads instead of reusing state.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class ProfileLifecycleTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private lateinit var container: AppContainer
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var watchingStore: ContinueWatchingStore
    private val repository = ProfileRepository()
    private var screenProfile by mutableStateOf<String?>(null)
    private var lastSession: PlaybackSession? = null

    private fun profile(id: String) = PlaylistSource(
        id = id,
        name = "Profil ${id.uppercase()}",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private fun channel(profileId: String) = Channel(
        id = "${profileId}_ch1",
        name = "Kanal ${profileId.uppercase()}",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/1.m3u8",
        groupTitle = "Live",
        sourceId = profileId,
        providerId = "1",
    )

    /**
     * One local read per catalogue, like the stored copy the real repository hands back. [gate]
     * holds the live catalogue open so a test can leave the profile while it is still loading.
     */
    private class ProfileRepository : ContentRepository {
        val liveCalls = LinkedHashMap<String, Int>()
        val cancelled = mutableListOf<String>()
        val releasedCatalogues = AtomicReference<WeakReference<List<Channel>>>()
        @Volatile
        var gate: CompletableDeferred<Unit>? = null
        @Volatile
        var catalogueSize: Int = 1

        override suspend fun live(source: PlaylistSource): Playlist {
            synchronized(liveCalls) {
                liveCalls[source.id] = (liveCalls[source.id] ?: 0) + 1
            }
            gate?.let { waiting ->
                try {
                    waiting.await()
                } catch (cancelled: CancellationException) {
                    synchronized(this.cancelled) { this.cancelled += source.id }
                    throw cancelled
                }
            }
            val channels = (1..catalogueSize).map { index ->
                Channel(
                    id = "${source.id}_ch$index",
                    name = if (index == 1) "Kanal ${source.id.uppercase()}" else "Kanal $index",
                    streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/$index.m3u8",
                    groupTitle = "Live",
                    sourceId = source.id,
                    providerId = index.toString(),
                )
            }
            releasedCatalogues.set(WeakReference(channels))
            return Playlist(
                sourceId = source.id,
                categories = emptyList(),
                channels = channels,
            )
        }

        override suspend fun movies(source: PlaylistSource) = Catalog(emptyList(), emptyList<Movie>())

        override suspend fun series(source: PlaylistSource) =
            Catalog(emptyList(), emptyList<SeriesSummary>())

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ) = SeriesDetail(id = seriesId, name = fallbackName)

        override suspend fun epg(
            source: PlaylistSource,
            channel: Channel,
            limit: Int,
        ): List<EpgEntry> = emptyList()

        override suspend fun account(source: PlaylistSource) =
            XtreamAccount(username = "testuser", status = "Active", isActive = true)
    }

    @Before
    fun setUp() {
        context.getSharedPreferences("northstream_sources", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        container = AppContainer(context, cipher)
        favoritesStore = FavoritesStore(context)
        watchingStore = ContinueWatchingStore(context)
        screenProfile = null
        lastSession = null
        repository.gate = null
        repository.catalogueSize = 1
    }

    private fun setTvContent() {
        compose.setContent {
            NorthStreamTheme {
                screenProfile?.let { id ->
                    ProfileViewModelHost(id) {
                        LibraryScreen(
                            source = profile(id),
                            repository = repository,
                            favoritesStore = favoritesStore,
                            continueWatchingStore = watchingStore,
                            connectionTester = XtreamConnectionTester {
                                XtreamAccount(username = "testuser", status = "Active", isActive = true)
                            },
                            onBack = {},
                            onPlay = { lastSession = it },
                            onOpenDemo = {},
                            onProfileSaved = {},
                            onProfileDeleted = {},
                        )
                    }
                }
            }
        }
    }

    private fun setMobileContent() {
        compose.setContent {
            NorthStreamMobileTheme {
                screenProfile?.let { id ->
                    ProfileViewModelHost(id) {
                        MytvRoot(
                            source = profile(id),
                            repository = repository,
                            container = container,
                            sources = listOf(profile(id)),
                            onBack = {},
                            onPlay = { lastSession = it },
                            onOpenDemo = {},
                            onProfileSaved = {},
                            onProfileDeleted = {},
                            onDeleteSource = {},
                            onSwitchProfile = {},
                            onReloadSources = {},
                        )
                    }
                }
            }
        }
    }

    /**
     * Waits on the test thread, idling Compose between attempts: a state change only becomes a new
     * composition (and the effects of the old one run) on a frame, which `waitUntil` does not run.
     */
    private fun waitFor(timeoutMillis: Long = 15_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("the condition was not met within ${timeoutMillis}ms")
            }
            compose.waitForIdle()
            Thread.sleep(10)
        }
    }

    private fun waitForText(text: String) {
        waitFor { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForTextGone(text: String) {
        waitFor { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun `leaving and reopening a profile reloads it from the repository`() {
        favoritesStore.toggle("a", FavoriteKind.CHANNEL, "a_ch1")
        screenProfile = "a"
        setTvContent()

        waitForText("Kanal A")
        assertEquals("the open profile loads its catalogue once", 1, repository.liveCalls["a"])

        compose.runOnIdle { screenProfile = null }
        waitForTextGone("Kanal A")

        compose.runOnIdle { screenProfile = "a" }
        waitForText("Kanal A")
        assertEquals(
            "reopening the profile reads the catalogue again instead of reusing a retained one",
            2,
            repository.liveCalls["a"],
        )
    }

    @Test
    fun `leaving a profile cancels its running catalogue load`() {
        repository.gate = CompletableDeferred()
        screenProfile = "a"
        setTvContent()

        waitFor { synchronized(repository.liveCalls) { repository.liveCalls["a"] == 1 } }
        compose.runOnIdle { screenProfile = null }

        waitFor { synchronized(repository.cancelled) { repository.cancelled.contains("a") } }
    }

    @Test
    fun `a profile switch shows only the new profile and keeps the favourites`() {
        favoritesStore.toggle("a", FavoriteKind.CHANNEL, "a_ch1")
        favoritesStore.toggle("b", FavoriteKind.CHANNEL, "b_ch1")
        screenProfile = "a"
        setTvContent()

        waitForText("Kanal A")

        compose.runOnIdle { screenProfile = "b" }
        waitForText("Kanal B")
        assertTrue(
            "the previous profile's catalogue is still on screen",
            compose.onAllNodesWithText("Kanal A").fetchSemanticsNodes().isEmpty(),
        )

        assertEquals(setOf("live:a_ch1"), favoritesStore.load("a"))
        assertEquals(setOf("live:b_ch1"), favoritesStore.load("b"))
    }

    @Test
    fun `favourites and resume positions survive the destruction of the view model`() {
        favoritesStore.toggle("a", FavoriteKind.CHANNEL, "a_ch1")
        watchingStore.record(
            "a",
            ContinueWatchingEntry(
                key = "vod:vod_1",
                title = "Film",
                positionMs = 600_000,
                durationMs = 3_600_000,
            ),
        )
        screenProfile = "a"
        setTvContent()
        waitForText("Kanal A")

        compose.runOnIdle { screenProfile = null }
        waitForTextGone("Kanal A")

        // Clearing the ViewModel only frees its catalogues; the stored data is untouched.
        assertEquals(setOf("live:a_ch1"), favoritesStore.load("a"))
        assertEquals(600_000L, watchingStore.positionFor("a", "vod:vod_1"))

        compose.runOnIdle { screenProfile = "a" }
        waitForText("Kanal A")
        assertEquals("a new view model but the same stored favourites", setOf("live:a_ch1"), favoritesStore.load("a"))
    }

    @Test
    fun `leaving a profile releases the catalogue it loaded`() {
        repository.catalogueSize = 3_000
        favoritesStore.toggle("a", FavoriteKind.CHANNEL, "a_ch1")
        screenProfile = "a"
        setTvContent()
        waitForText("Kanal A")

        val catalogues = repository.releasedCatalogues.get()
        assertTrue("the harness must have read a catalogue", catalogues.get() != null)
        println("PERF profileHeap whileOpenMb=${retainedMb()}")

        compose.runOnIdle { screenProfile = null }
        waitForTextGone("Kanal A")

        assertTrue(
            "the catalogue of the left profile is still reachable",
            awaitCollected(catalogues),
        )
        println("PERF profileHeap afterLeavingMb=${retainedMb()}")
    }

    @Test
    fun `the mobile workspace gets its own profile view model too`() {
        favoritesStore.toggle("a", FavoriteKind.CHANNEL, "a_ch1")
        favoritesStore.toggle("b", FavoriteKind.CHANNEL, "b_ch1")
        screenProfile = "a"
        setMobileContent()

        // The new shell opens on Home; Live-TV shows the loaded channels.
        compose.onNodeWithTag("mytv_tab_live").performClick()
        waitForText("KANAL A")

        compose.runOnIdle { screenProfile = "b" }
        waitFor { repository.liveCalls["b"] == 1 }
        // A new profile starts on Home again, so open Live-TV on it too.
        compose.onNodeWithTag("mytv_tab_live").performClick()
        waitForText("KANAL B")
        assertEquals(1, repository.liveCalls["b"])
        assertTrue(
            "the previous profile's catalogue is still on screen",
            compose.onAllNodesWithText("KANAL A").fetchSemanticsNodes().isEmpty(),
        )
    }

    private fun awaitCollected(reference: WeakReference<*>): Boolean {
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            System.gc()
            Thread.sleep(50)
            if (reference.get() == null) return true
        }
        return false
    }

    private fun retainedMb(): Long {
        val runtime = Runtime.getRuntime()
        return (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
    }
}
