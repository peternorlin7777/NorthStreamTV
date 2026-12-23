package com.northstream.tv.ui

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.core.AppContainer
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.StreamKind
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.library.LibraryScreen
import com.northstream.tv.ui.library.LibraryViewModel
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.workspaceKey
import com.northstream.tv.ui.mytv.MytvRoot
import com.northstream.tv.ui.theme.NorthStreamTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Phase 8.5.2 F, livscykelkontroll: the flows collected in a `LaunchedEffect`.
 *
 * A profile switch replaces the screen's [LibraryViewModel] without the screen leaving composition,
 * so the effects are keyed on the view model as well as on the section/tab. These tests drive
 * controlled flows and check the order and number of loads: the closed profile's collectors stop,
 * the new profile starts its own, and the guide is loaded once per visit.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class LibraryFlowLifecycleTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val profileA = PlaylistSource(
        id = "life_a",
        name = "Profil A",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val profileB = profileA.copy(id = "life_b", name = "Profil B")

    private fun channelFor(profile: PlaylistSource) = Channel(
        id = "${profile.id}_1",
        name = if (profile.id == profileA.id) "Kanal A" else "Kanal B",
        streamUrl = "",
        groupTitle = "Live",
        sourceId = profile.id,
        providerId = "1",
    )

    private val movie = Movie(
        id = "vod_1",
        name = "Film",
        streamUrl = "",
        groupTitle = "Filmer",
        providerId = "1",
        sourceId = profileA.id,
    )

    private class FakeRepository(private val profileId: String) : ContentRepository {
        var liveCalls = 0
        var movieCalls = 0
        var seriesCalls = 0
        var guideCalls = 0
        var gate: CompletableDeferred<Unit>? = null
        var liveData: List<Channel> = emptyList()
        var movieData: List<Movie> = emptyList()

        override suspend fun live(source: PlaylistSource): Playlist {
            liveCalls++
            return Playlist(sourceId = source.id, categories = emptyList(), channels = liveData)
        }

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> {
            movieCalls++
            return Catalog(listOf(Category("m1", "Filmer", StreamKind.MOVIE)), movieData)
        }

        override suspend fun series(source: PlaylistSource) = Catalog(
            listOf(Category("s1", "Serier", StreamKind.SERIES)),
            emptyList<SeriesSummary>(),
        ).also { seriesCalls++ }

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = throw UnsupportedOperationException()

        override suspend fun epg(source: PlaylistSource, channel: Channel, limit: Int) =
            emptyList<EpgEntry>()

        override suspend fun account(source: PlaylistSource) = XtreamAccount(
            username = "testuser",
            status = "Active",
            isActive = true,
            maxConnections = 2,
            activeConnections = 0,
            allowedOutputFormats = listOf("m3u8", "ts"),
        )

        override suspend fun guide(
            source: PlaylistSource,
            channels: List<Channel>,
            windowStartMillis: Long,
            windowEndMillis: Long,
            force: Boolean,
        ): GuideResult {
            guideCalls++
            gate?.await()
            return GuideResult.Empty(UserMessage(R.string.guide_unavailable_for_profile))
        }
    }

    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private lateinit var container: AppContainer
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var continueWatchingStore: ContinueWatchingStore
    private lateinit var repositoryA: FakeRepository
    private lateinit var repositoryB: FakeRepository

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
        continueWatchingStore = ContinueWatchingStore(context)
        repositoryA = FakeRepository(profileA.id).apply {
            liveData = listOf(channelFor(profileA))
            movieData = listOf(movie)
        }
        repositoryB = FakeRepository(profileB.id).apply {
            liveData = listOf(channelFor(profileB))
        }
    }

    private fun setContent(content: @Composable () -> Unit) {
        compose.setContent { NorthStreamTheme { content() } }
    }

    @Composable
    private fun library(profile: PlaylistSource, repository: FakeRepository) {
        LibraryScreen(
            source = profile,
            repository = repository,
            favoritesStore = favoritesStore,
            continueWatchingStore = continueWatchingStore,
            connectionTester = XtreamConnectionTester { error("unused") },
            onBack = {},
            onPlay = {},
            onOpenDemo = {},
            onProfileSaved = {},
            onProfileDeleted = {},
        )
    }

    @Composable
    private fun mobileLibrary(profile: PlaylistSource, repository: FakeRepository) {
        MytvRoot(
            source = profile,
            repository = repository,
            container = container,
            sources = listOf(profile),
            onBack = {},
            onPlay = {},
            onOpenDemo = {},
            onProfileSaved = {},
            onProfileDeleted = {},
            onDeleteSource = {},
            onSwitchProfile = {},
            onReloadSources = {},
        )
    }

    private fun libraryViewModel(profile: PlaylistSource): LibraryViewModel {
        val mapField = ViewModelStore::class.java.declaredFields
            .first { Map::class.java.isAssignableFrom(it.type) }
        mapField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val viewModels = mapField.get(compose.activity.viewModelStore) as Map<String, ViewModel>
        // The workspace is keyed by the profile *and* its connection since phase 10.1.
        return viewModels["library_${profile.workspaceKey()}"] as? LibraryViewModel
            ?: error("no view model for ${profile.id}: ${viewModels.keys}")
    }

    private fun pumpUntil(timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            if (System.currentTimeMillis() >= deadline) {
                error("the condition was not met within ${timeoutMillis}ms")
            }
            // Frames for Compose and the main looper for the view model's coroutines.
            runCatching { compose.waitForIdle() }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    private fun waitForText(text: String) {
        val deadline = System.currentTimeMillis() + 10_000
        while (compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty()) {
            if (System.currentTimeMillis() >= deadline) error("\"$text\" did not appear")
            compose.waitForIdle()
            Thread.sleep(10)
        }
    }

    private fun click(tag: String) {
        compose.onNodeWithTag(tag).performTouchInput { click() }
    }

    @Test
    fun `switching profile shows only the new profile's catalog`() {
        var profile by mutableStateOf(profileA)
        setContent { library(profile, if (profile.id == profileA.id) repositoryA else repositoryB) }
        click("rail_live")
        waitForText("Kanal A")
        val liveCallsA = repositoryA.liveCalls

        // A new profile starts on Favoriter, like reopening the workspace.
        compose.runOnIdle { profile = profileB }
        click("rail_live")
        waitForText("Kanal B")

        assertTrue(
            "the previous profile's channel must be gone",
            compose.onAllNodesWithText("Kanal A", substring = true).fetchSemanticsNodes().isEmpty(),
        )
        assertTrue("the new profile loads its own catalog", repositoryB.liveCalls > 0)
        assertEquals("the closed profile's view model is not used again", liveCallsA, repositoryA.liveCalls)
    }

    @Test
    fun `leaving a guide section stops the live collector`() {
        setContent { library(profileA, repositoryA) }
        click("rail_live")
        pumpUntil { repositoryA.guideCalls == 1 }
        val viewModel = libraryViewModel(profileA)

        click("rail_movies")
        compose.waitForIdle()
        repositoryA.liveData = listOf(channelFor(profileA).copy(id = "life_a_9", name = "Kanal A9"))
        viewModel.retryLive()
        pumpUntil { (viewModel.live.value as? Loadable.Ready)?.value?.items?.size == 1 }
        compose.waitForIdle()

        assertEquals("Filmer does not watch the live catalog", 1, repositoryA.guideCalls)
    }

    @Test
    fun `leaving the workspace cancels its collectors`() {
        var shown by mutableStateOf(true)
        setContent { if (shown) library(profileA, repositoryA) }
        click("rail_live")
        pumpUntil { repositoryA.guideCalls == 1 }
        val viewModel = libraryViewModel(profileA)

        compose.runOnIdle { shown = false }
        compose.waitForIdle()
        repositoryA.liveData = listOf(channelFor(profileA).copy(id = "life_a_8", name = "Kanal A8"))
        viewModel.retryLive()
        pumpUntil { (viewModel.live.value as? Loadable.Ready)?.value?.items?.size == 1 }
        compose.waitForIdle()

        assertEquals("the effect is cancelled with the composition", 1, repositoryA.guideCalls)
    }

    @Test
    fun `a profile switch cancels the previous profile's guide collector`() {
        var profile by mutableStateOf(profileA)
        setContent { library(profile, if (profile.id == profileA.id) repositoryA else repositoryB) }
        click("rail_live")
        waitForText("Kanal A")
        pumpUntil { repositoryA.guideCalls == 1 }
        val viewModelA = libraryViewModel(profileA)

        compose.runOnIdle { profile = profileB }
        compose.waitForIdle()

        // The closed profile's catalog updates again; its collector must not load the guide.
        repositoryA.liveData = listOf(channelFor(profileA).copy(id = "life_a_2", name = "Kanal A2"))
        viewModelA.retryLive()
        pumpUntil { (viewModelA.live.value as? Loadable.Ready)?.value?.items?.size == 1 }
        compose.waitForIdle()
        assertEquals("the old profile's collector is gone", 1, repositoryA.guideCalls)
        assertEquals("and it did not touch the new profile", 0, repositoryB.guideCalls)
    }

    @Test
    fun `the guide is loaded once per visit, not on every catalog update`() {
        setContent { library(profileA, repositoryA) }
        click("rail_live")
        pumpUntil { repositoryA.guideCalls == 1 }
        val viewModel = libraryViewModel(profileA)

        viewModel.retryLive()
        pumpUntil { (viewModel.live.value as? Loadable.Ready)?.value?.items?.size == 1 }
        viewModel.retryLive()
        pumpUntil { (viewModel.live.value as? Loadable.Ready)?.value?.items?.size == 1 }
        compose.waitForIdle()
        assertEquals("a loaded guide is not fetched again", 1, repositoryA.guideCalls)

        // Leaving and re-entering a guide section keeps the loaded guide.
        click("rail_guide")
        click("rail_live")
        compose.waitForIdle()
        assertEquals(1, repositoryA.guideCalls)
    }

    @Test
    fun `rapid profile switches end on the last profile`() {
        var profile by mutableStateOf(profileA)
        setContent { library(profile, if (profile.id == profileA.id) repositoryA else repositoryB) }

        compose.runOnIdle { profile = profileB }
        compose.runOnIdle { profile = profileA }
        compose.runOnIdle { profile = profileB }

        click("rail_live")
        waitForText("Kanal B")
        assertTrue(
            compose.onAllNodesWithText("Kanal A", substring = true).fetchSemanticsNodes().isEmpty(),
        )
        assertEquals("no stale guide work from a closed profile", 0, repositoryA.guideCalls)
    }

    @Test
    fun `a slow guide load of the previous profile stays with that profile`() {
        repositoryA.gate = CompletableDeferred()
        var profile by mutableStateOf(profileA)
        setContent { library(profile, if (profile.id == profileA.id) repositoryA else repositoryB) }
        click("rail_live")
        waitForText("Kanal A")
        pumpUntil { repositoryA.guideCalls == 1 }
        val viewModelA = libraryViewModel(profileA)
        val viewModelB = run {
            compose.runOnIdle { profile = profileB }
            compose.waitForIdle()
            libraryViewModel(profileB)
        }

        // The old profile's answer arrives after the switch.
        repositoryA.gate?.complete(Unit)
        pumpUntil { viewModelA.guide.value is Loadable.Ready }
        compose.waitForIdle()

        assertTrue("the old profile got its own answer", viewModelA.guide.value is Loadable.Ready)
        assertNull("the new profile never receives it", viewModelB.guide.value)
        assertEquals(0, repositoryB.guideCalls)
    }

    @Test
    fun `the phone shell cancels its guide collector on profile switch`() {
        var profile by mutableStateOf(profileA)
        setContent { mobileLibrary(profile, if (profile.id == profileA.id) repositoryA else repositoryB) }
        click("mytv_tab_live")
        waitForText("KANAL A")
        // The new shell loads the guide when the TV-guide tab inside Live-TV is opened.
        click("mytv_live_tab_guide")
        pumpUntil { repositoryA.guideCalls == 1 }
        val viewModelA = libraryViewModel(profileA)

        compose.runOnIdle { profile = profileB }
        compose.waitForIdle()

        repositoryA.liveData = listOf(channelFor(profileA).copy(id = "life_a_3", name = "Kanal A3"))
        viewModelA.retryLive()
        pumpUntil { (viewModelA.live.value as? Loadable.Ready)?.value?.items?.size == 1 }
        compose.waitForIdle()
        assertEquals("the phone shell drops the old collector too", 1, repositoryA.guideCalls)
        assertEquals("and the new profile has no guide work", 0, repositoryB.guideCalls)
    }
}
