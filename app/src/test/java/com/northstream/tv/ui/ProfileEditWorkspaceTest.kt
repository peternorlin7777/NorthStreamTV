package com.northstream.tv.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.local.ContinueWatchingStore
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
import com.northstream.tv.ui.library.LibraryScreen
import com.northstream.tv.ui.library.ProfileViewModelHost
import com.northstream.tv.ui.library.workspaceKey
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import com.northstream.tv.ui.mytv.MytvRoot
import com.northstream.tv.ui.theme.NorthStreamTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.coroutines.cancellation.CancellationException

/**
 * What a saved profile edit does to the workspace that is open on it (phase 10.1).
 *
 * The workspace used to be keyed by the profile id alone, so saving a new server or new login
 * details left the old ViewModel — with the old connection, its catalogs and its account — in
 * charge. These tests drive the real shells' wiring (`ProfileViewModelHost` + `LibraryScreen` /
 * `MytvRoot`) against a repository that records every source it is asked with, so the
 * assertion is about the calls and the rendered content, not about a key string.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class ProfileEditWorkspaceTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val favorites = FavoritesStore(context)
    private val history = ContinueWatchingStore(context)
    private val repository = RecordingRepository()

    private val original = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://old.example:8080",
        username = "olduser",
        password = "old-pass",
    )

    private val edited = original.copy(
        name = "Testpanel 2",
        url = "http://new.example:9090",
        username = "newuser",
        password = "new-pass",
    )

    private val other = PlaylistSource(
        id = "other",
        name = "Andra panelen",
        type = SourceType.XTREAM,
        url = "http://other.example:8080",
        username = "otheruser",
        password = "other-pass",
    )

    private val tester = XtreamConnectionTester {
        XtreamAccount(
            username = "testuser",
            status = "Active",
            isActive = true,
            maxConnections = 2,
            activeConnections = 1,
            allowedOutputFormats = listOf("m3u8", "ts"),
        )
    }

    private lateinit var sourceState: MutableState<PlaylistSource>

    private fun setTelevisionWorkspace(initial: PlaylistSource) {
        sourceState = mutableStateOf(initial)
        compose.setContent {
            NorthStreamTheme {
                ProfileViewModelHost(sourceState.value.workspaceKey()) {
                    LibraryScreen(
                        source = sourceState.value,
                        repository = repository,
                        favoritesStore = favorites,
                        continueWatchingStore = history,
                        connectionTester = tester,
                        onBack = {},
                        onPlay = {},
                        onOpenDemo = {},
                        onProfileSaved = { updated -> sourceState.value = updated },
                        onProfileDeleted = {},
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    /** Waits until a workspace for profile [id] has asked for its live catalog. */
    private fun waitForSource(id: String) {
        compose.waitForIdle()
        if (repository.liveSources.any { it.id == id }) return
        compose.waitUntil(timeoutMillis = 10_000) { repository.liveSources.any { it.id == id } }
        compose.waitForIdle()
    }

    private fun showLive() {
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        compose.waitForIdle()
    }

    /** Asserts that the workspace renders [text], wherever it appears. */
    private fun assertShows(text: String) {
        assertTrue(
            "the workspace does not show $text",
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
    }

    /** Asserts that nothing in the workspace renders [text]. */
    private fun assertHides(text: String) {
        assertTrue(
            "the workspace still shows $text",
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty(),
        )
    }

    private fun waitForLiveLoads(count: Int) {
        compose.waitForIdle()
        if (repository.liveSources.size >= count) return
        compose.waitUntil(timeoutMillis = 10_000) { repository.liveSources.size >= count }
        compose.waitForIdle()
    }

    @Test
    fun `an edited profile reloads its workspace with the new connection`() {
        setTelevisionWorkspace(original)
        waitForLiveLoads(1)
        compose.runOnIdle {
            assertEquals("http://old.example:8080", repository.liveSources.single().url)
            assertEquals("olduser", repository.accountSources.last().username)
        }
        showLive()
        assertShows("Kanal http://old.example:8080")

        compose.runOnIdle { sourceState.value = edited }
        waitForLiveLoads(2)

        compose.runOnIdle {
            val used = repository.liveSources.last()
            assertEquals("http://new.example:9090", used.url)
            assertEquals("newuser", used.username)
            assertEquals("new-pass", used.password)
            // The account block is asked again, with the edited login.
            assertEquals("newuser", repository.accountSources.last().username)
            assertEquals("new-pass", repository.accountSources.last().password)
        }
        // The open section kept its place, and it now shows the new server's channel.
        assertShows("Kanal http://new.example:9090")
        assertHides("Kanal http://old.example:8080")
    }

    @Test
    fun `a load that finishes after the edit cannot reach the new workspace`() {
        val gate = CompletableDeferred<Unit>()
        repository.firstLiveGate = gate
        setTelevisionWorkspace(original)
        waitForLiveLoads(1)

        compose.runOnIdle { sourceState.value = edited }
        waitForLiveLoads(2)
        showLive()
        assertShows("Kanal http://new.example:9090")

        // The old connection now answers. It must land nowhere: the workspace that asked is gone.
        gate.complete(Unit)
        compose.waitForIdle()

        compose.runOnIdle {
            assertTrue("the old load was not cancelled", repository.firstLiveCancelled)
            assertEquals("http://new.example:9090", repository.liveSources.last().url)
        }
        assertShows("Kanal http://new.example:9090")
        assertHides("Kanal http://old.example:8080")
    }

    @Test
    fun `unchanged connection details do not build a second workspace`() {
        setTelevisionWorkspace(original)
        waitForLiveLoads(1)

        // A name change is not a connection change: the workspace, its catalogs and its network
        // state stay as they are.
        compose.runOnIdle { sourceState.value = original.copy(name = "Bara ett nytt namn") }
        compose.waitForIdle()

        compose.runOnIdle {
            assertEquals("the workspace reloaded without a connection change", 1, repository.liveSources.size)
            assertEquals(1, repository.accountSources.size)
        }
    }

    @Test
    fun `editing one profile leaves the other profile alone`() {
        favorites.toggle("other", FavoriteKind.CHANNEL, "ch-other")
        setTelevisionWorkspace(original)
        waitForLiveLoads(1)

        compose.runOnIdle { sourceState.value = edited }
        waitForLiveLoads(2)

        compose.runOnIdle { sourceState.value = other }
        waitForSource("other")

        compose.runOnIdle {
            val used = repository.liveSources.last()
            assertEquals("http://other.example:8080", used.url)
            assertEquals("otheruser", used.username)
            // The edit of the first profile did not touch the second profile's data.
            assertTrue(favorites.load("other").isNotEmpty())
            assertTrue("the first profile's favourites were changed", favorites.load("xt").isEmpty())
        }
    }

    @Test
    fun `favourites and watch history survive the edit`() {
        favorites.toggle("xt", FavoriteKind.CHANNEL, "ch-1")
        history.record(
            "xt",
            ContinueWatchingEntry(
                key = "vod:1",
                title = "En film",
                positionMs = 60_000,
                durationMs = 7_200_000,
                updatedAtMillis = 1,
            ),
        )
        val favoritesBefore = favorites.load("xt")

        setTelevisionWorkspace(original)
        waitForLiveLoads(1)
        compose.runOnIdle { sourceState.value = edited }
        waitForLiveLoads(2)

        compose.runOnIdle {
            assertEquals(favoritesBefore, favorites.load("xt"))
            assertEquals(1, history.resumable("xt").size)
            assertEquals("En film", history.resumable("xt").single().title)
        }
    }

    @Test
    fun `the phone workspace also reopens with the new connection`() {
        // The test cipher never touches the keystore; the real container only supplies the
        // stores the new shell already uses in production.
        val cipher = object : CredentialCipher {
            override fun encrypt(plain: String): String = plain

            override fun decrypt(stored: String): String = stored
        }
        val container = AppContainer(context, cipher)
        sourceState = mutableStateOf(original)
        compose.setContent {
            NorthStreamMobileTheme {
                val current = sourceState.value
                ProfileViewModelHost(current.workspaceKey()) {
                    MytvRoot(
                        source = current,
                        repository = repository,
                        container = container,
                        sources = listOf(current),
                        onBack = {},
                        onPlay = {},
                        onOpenDemo = {},
                        onProfileSaved = { updated -> sourceState.value = updated },
                        onProfileDeleted = {},
                        onDeleteSource = {},
                        onSwitchProfile = {},
                        onReloadSources = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        waitForLiveLoads(1)
        compose.runOnIdle {
            assertEquals("http://old.example:8080", repository.liveSources.single().url)
        }

        compose.runOnIdle { sourceState.value = edited }
        waitForLiveLoads(2)
        compose.waitUntil(timeoutMillis = 10_000) {
            repository.accountSources.any { it.username == "newuser" }
        }
        compose.waitForIdle()

        compose.runOnIdle {
            val used = repository.liveSources.last()
            assertEquals("http://new.example:9090", used.url)
            assertEquals("newuser", used.username)
            assertEquals("new-pass", used.password)
            // The account block is asked again, with the edited login.
            assertEquals("newuser", repository.accountSources.last().username)
            assertEquals("new-pass", repository.accountSources.last().password)
        }
        // The workspace is the edited profile's: its name is in the Home header.
        assertShows(edited.name)
    }

    @Test
    fun `the workspace identity follows the connection and never carries the password`() {
        assertEquals(
            "a name change must not start a new workspace",
            original.workspaceKey(),
            original.copy(name = "annat").workspaceKey(),
        )
        assertNotEquals(original.workspaceKey(), edited.workspaceKey())
        assertNotEquals(
            "a password change must start a new workspace",
            original.workspaceKey(),
            original.copy(password = "another-pass").workspaceKey(),
        )
        assertNotEquals(original.workspaceKey(), original.copy(username = "someone").workspaceKey())
        assertFalse(
            "the identity carries the password",
            original.workspaceKey().contains("old-pass"),
        )
        assertTrue("the identity starts with the profile id", original.workspaceKey().startsWith("xt@"))
    }

    /** Records the source of every call; the first live load can be held open by the test. */
    private class RecordingRepository : ContentRepository {
        val liveSources = mutableListOf<PlaylistSource>()
        val accountSources = mutableListOf<PlaylistSource>()

        var firstLiveGate: CompletableDeferred<Unit>? = null
        var firstLiveCancelled = false

        override suspend fun live(source: PlaylistSource): Playlist {
            liveSources += source
            val isFirst = liveSources.size == 1
            if (isFirst) {
                firstLiveGate?.let { gate ->
                    try {
                        gate.await()
                    } catch (cancelled: CancellationException) {
                        firstLiveCancelled = true
                        throw cancelled
                    }
                }
            }
            return Playlist(
                sourceId = source.id,
                categories = emptyList(),
                channels = listOf(
                    Channel(
                        id = "channel-${liveSources.size}",
                        name = "Kanal ${source.url}",
                        streamUrl = "${source.url}/live/${source.username}/${source.password}/1.m3u8",
                        sourceId = source.id,
                    ),
                ),
            )
        }

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> =
            Catalog(categories = emptyList(), items = emptyList())

        override suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> =
            Catalog(categories = emptyList(), items = emptyList())

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = error("not used by these tests")

        override suspend fun epg(source: PlaylistSource, channel: Channel, limit: Int): List<EpgEntry> =
            emptyList()

        override suspend fun account(source: PlaylistSource): XtreamAccount {
            accountSources += source
            return XtreamAccount(
                username = source.username.orEmpty(),
                status = "Active",
                isActive = true,
            )
        }
    }
}
