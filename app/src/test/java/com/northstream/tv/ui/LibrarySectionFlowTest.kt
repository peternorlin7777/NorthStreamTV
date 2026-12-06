package com.northstream.tv.ui

import android.content.Context
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.CatalogMaintenance
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.http.HttpStatusException
import com.northstream.tv.data.local.ContinueWatchingStore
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
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Phase 8.5.2 F: the library's flows are now read by the section that shows them.
 *
 * These tests cover what the placement promises the viewer: every catalog keeps its own data,
 * an EPG update only changes guide state, a favourite change reaches the star and the favourites
 * pane, a reload shows the new content, rapid updates end in the last state, and a profile switch
 * never shows the previous profile's catalog.
 *
 * The recomposition counts themselves are not asserted here: Compose offers no stable public
 * counter in this setup, and a test that infers them from call counts would be misleading. They
 * were measured with a temporary composition probe (removed after measuring) and are reported in
 * the phase notes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class LibrarySectionFlowTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val source = PlaylistSource(
        id = "flow",
        name = "Profil F",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
        outputFormats = listOf("m3u8", "ts"),
    )

    private val other = source.copy(id = "other", name = "Profil O")

    private val channel = Channel(
        id = "flow_101",
        name = "Flowkanal Ett",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
        groupTitle = "Sport",
        sourceId = source.id,
        providerId = "101",
    )

    private val movie = Movie(
        id = "vod_1",
        name = "Flowfilm Ett",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mp4",
        groupTitle = "Action",
        providerId = "1",
        sourceId = source.id,
    )

    private val series = SeriesSummary(
        id = "series_1",
        providerId = "1",
        name = "Flowserie Ett",
        groupTitle = "Drama",
        sourceId = source.id,
    )

    private val account = XtreamAccount(
        username = "testuser",
        status = "Active",
        isActive = true,
        maxConnections = 2,
        activeConnections = 0,
        allowedOutputFormats = listOf("m3u8", "ts"),
    )

    private val epg = listOf(
        EpgEntry(
            id = "programme_1",
            channelId = channel.id,
            title = "Flowprogrammet",
            description = "Ett program i tablån.",
            startMillis = 1_710_000_000_000,
            endMillis = 1_710_003_600_000,
            nowPlaying = true,
        ),
    )

    private class FakeRepository(
        private val failFirstLiveCall: Boolean = false,
    ) : ContentRepository, CatalogMaintenance {
        var liveData: List<Channel> = emptyList()
        var movieData: List<Movie> = emptyList()
        var seriesData: List<SeriesSummary> = emptyList()
        var epgData: List<EpgEntry> = emptyList()
        var liveCalls = 0

        override suspend fun live(source: PlaylistSource): Playlist {
            liveCalls++
            if (failFirstLiveCall && liveCalls == 1) throw HttpStatusException(500)
            return Playlist(
                sourceId = source.id,
                categories = listOf(Category("c1", "Sport")),
                channels = liveData,
            )
        }

        override suspend fun movies(source: PlaylistSource) = Catalog(
            listOf(Category("m1", "Action", StreamKind.MOVIE)),
            movieData,
        )

        override suspend fun series(source: PlaylistSource) = Catalog(
            listOf(Category("s1", "Drama", StreamKind.SERIES)),
            seriesData,
        )

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = throw UnsupportedOperationException()

        override suspend fun epg(source: PlaylistSource, channel: Channel, limit: Int) = epgData

        override suspend fun account(source: PlaylistSource) = XtreamAccount(
            username = "testuser",
            status = "Active",
            isActive = true,
            maxConnections = 2,
            activeConnections = 0,
            allowedOutputFormats = listOf("m3u8", "ts"),
        )

        override suspend fun lastFetchedAt(source: PlaylistSource): Long? = null

        override suspend fun expire(source: PlaylistSource) = Unit

        override suspend fun isStale(source: PlaylistSource): Boolean = true
    }

    private lateinit var favoritesStore: FavoritesStore
    private lateinit var continueWatchingStore: ContinueWatchingStore

    @Before
    fun setUp() {
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_catalogs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        favoritesStore = FavoritesStore(context)
        continueWatchingStore = ContinueWatchingStore(context)
    }

    private fun repository(failFirstLiveCall: Boolean = false) =
        FakeRepository(failFirstLiveCall).apply {
            liveData = listOf(channel)
            movieData = listOf(movie)
            seriesData = listOf(series)
            epgData = epg
        }

    private fun setLibrary(content: @Composable () -> Unit) {
        compose.setContent { NorthStreamTheme { content() } }
    }

    @Composable
    private fun library(repository: ContentRepository, profile: PlaylistSource = source) {
        LibraryScreen(
            source = profile,
            repository = repository,
            favoritesStore = favoritesStore,
            continueWatchingStore = continueWatchingStore,
            connectionTester = XtreamConnectionTester { account },
            onBack = {},
            onPlay = {},
            onOpenDemo = {},
            onProfileSaved = {},
            onProfileDeleted = {},
        )
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openLive() {
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Flowkanal Ett")
    }

    @Test
    fun `every section shows its own catalog after switching between them`() {
        setLibrary { library(repository()) }
        openLive()
        compose.onNodeWithText("1 av 1 kanaler").assertExists()

        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Flowfilm Ett")

        compose.onNodeWithTag("rail_series").performTouchInput { click() }
        waitForText("Flowserie Ett")

        compose.onNodeWithTag("rail_guide").performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("TV-guide").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("guide_pane").assertExists()

        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("1 av 1 kanaler")
        compose.onNodeWithTag("live_pane").assertExists()
    }

    @Test
    fun `an epg update only changes guide state`() {
        val repository = repository()
        val viewModel = LibraryViewModel(source, repository)
        pumpUntil { viewModel.live.value is Loadable.Ready }

        val liveBefore = viewModel.live.value
        val moviesBefore = viewModel.movies.value
        val seriesBefore = viewModel.series.value
        val accountBefore = viewModel.account.value

        viewModel.selectGuideChannel(channel)
        pumpUntil { viewModel.epg.value is Loadable.Ready }

        assertSame("the EPG belongs to the guide, nothing else", liveBefore, viewModel.live.value)
        assertSame(moviesBefore, viewModel.movies.value)
        assertSame(seriesBefore, viewModel.series.value)
        assertSame(accountBefore, viewModel.account.value)
        assertEquals(channel, viewModel.guideChannel.value)
        assertEquals(
            "Flowprogrammet",
            (viewModel.epg.value as Loadable.Ready).value.entries.single().title,
        )
    }

    @Test
    fun `a favourite change updates the star and the favourites pane`() {
        setLibrary { library(repository()) }
        openLive()

        compose.onAllNodesWithContentDescription("Gör kanalen till favorit")[0]
            .performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription("Ta bort favoritkanal")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        assertEquals(setOf("live:${channel.id}"), favoritesStore.load(source.id))

        compose.onNodeWithTag("rail_favorites").performTouchInput { click() }
        waitForText("Flowkanal Ett")
    }

    @Test
    fun `a catalog reload shows the new content`() {
        val repository = repository(failFirstLiveCall = true)
        setLibrary { library(repository) }
        compose.onNodeWithTag("rail_live").performTouchInput { click() }

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag("btn_retry").fetchSemanticsNodes().isNotEmpty()
        }
        repository.liveData = listOf(
            channel.copy(id = "flow_202", name = "Flowkanal Två", providerId = "202"),
        )
        compose.onNodeWithTag("btn_retry").performTouchInput { click() }

        waitForText("Flowkanal Två")
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Flowkanal Ett", substring = true)
                .fetchSemanticsNodes()
                .isEmpty()
        }
    }

    @Test
    fun `rapid updates end in the last state, in order`() {
        val repository = repository()
        val viewModel = LibraryViewModel(source, repository)
        pumpUntil { viewModel.live.value is Loadable.Ready }

        repository.liveData = listOf(channel.copy(id = "flow_2", name = "Andra", providerId = "2"))
        viewModel.retryLive()
        repository.liveData = listOf(channel.copy(id = "flow_3", name = "Tredje", providerId = "3"))
        viewModel.retryLive()
        repository.liveData = listOf(channel.copy(id = "flow_4", name = "Fjärde", providerId = "4"))
        viewModel.retryLive()

        pumpUntil {
            (viewModel.live.value as? Loadable.Ready)?.value?.items?.singleOrNull()?.name == "Fjärde"
        }
        assertEquals(
            "Fjärde",
            (viewModel.live.value as Loadable.Ready).value.items.single().name,
        )
    }

    @Test
    fun `a profile switch never shows the previous profile's catalog`() {
        var profile by mutableStateOf(source)
        val firstRepository = repository()
        val secondRepository = FakeRepository().apply {
            liveData = listOf(
                channel.copy(id = "other_1", name = "Andra profilens kanal", sourceId = other.id),
            )
            movieData = emptyList()
            seriesData = emptyList()
            epgData = emptyList()
        }

        setLibrary {
            val active = if (profile.id == source.id) firstRepository else secondRepository
            library(active, profile)
        }
        openLive()

        compose.runOnIdle { profile = other }
        // A new profile starts on Favoriter, like reopening the workspace on the television.
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Andra profilens kanal")
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Flowkanal Ett", substring = true)
                .fetchSemanticsNodes()
                .isEmpty()
        }
        assertFalse(compose.onAllNodesWithText("1 av 1 kanaler").fetchSemanticsNodes().isEmpty())
    }

    private fun pumpUntil(timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            if (System.currentTimeMillis() >= deadline) {
                error("the condition was not met within ${timeoutMillis}ms")
            }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }
}
