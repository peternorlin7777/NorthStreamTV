package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Episode
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.Season
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.StreamKind
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.library.LibraryScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Catalog → series information → season → episode → playback, with saved positions. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class SeriesFlowTest {

    @get:Rule
    val compose = createComposeRule()

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val summary = SeriesSummary(
        id = "series_900",
        providerId = "900",
        name = "Testserie",
        groupTitle = "Drama",
        plot = "En serie om tester.",
        rating = "8.2",
        year = "2020",
        sourceId = "xt",
    )

    private val detail = SeriesDetail(
        id = "series_900",
        providerId = "900",
        name = "Testserie",
        coverUrl = null,
        plot = "En serie om tester.",
        rating = "8.2",
        year = "2020",
        seasons = listOf(
            Season(
                number = 1,
                name = "Säsong 1",
                episodes = listOf(
                    Episode(
                        id = "ep_1",
                        title = "Första avsnittet",
                        season = 1,
                        number = 1,
                        streamUrl = "http://panel.example:8080/series/testuser/synthetic-pass/7001.mp4",
                        plot = "Första avsnittets handling.",
                        duration = "00:42:00",
                    ),
                    Episode(
                        id = "ep_2",
                        title = "Andra avsnittet",
                        season = 1,
                        number = 2,
                        streamUrl = "http://panel.example:8080/series/testuser/synthetic-pass/7002.mp4",
                        duration = "00:40:00",
                    ),
                ),
            ),
            Season(
                number = 2,
                name = "Säsong 2",
                episodes = listOf(
                    Episode(
                        id = "ep_3",
                        title = "Tredje avsnittet",
                        season = 2,
                        number = 1,
                        streamUrl = "http://panel.example:8080/series/testuser/synthetic-pass/7003.mp4",
                    ),
                ),
            ),
        ),
    )

    private class FakeRepository(
        private val summary: SeriesSummary,
        private val detail: SeriesDetail,
    ) : ContentRepository {
        override suspend fun live(source: PlaylistSource) =
            Playlist(sourceId = source.id, categories = emptyList(), channels = emptyList())

        override suspend fun movies(source: PlaylistSource) =
            Catalog(emptyList(), emptyList<Movie>())

        override suspend fun series(source: PlaylistSource) =
            Catalog(listOf(Category("1", "Drama", StreamKind.SERIES)), listOf(summary))

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = detail

        override suspend fun epg(source: PlaylistSource, channel: Channel, limit: Int): List<EpgEntry> =
            emptyList()

        override suspend fun account(source: PlaylistSource) =
            XtreamAccount(username = "testuser", status = "Active", isActive = true)
    }

    private lateinit var favoritesStore: FavoritesStore
    private lateinit var continueWatchingStore: ContinueWatchingStore
    private var lastSession: PlaybackSession? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        favoritesStore = FavoritesStore(context)
        continueWatchingStore = ContinueWatchingStore(context)
        lastSession = null
    }

    private fun openSeriesCatalog() {
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = FakeRepository(summary, detail),
                    favoritesStore = favoritesStore,
                    continueWatchingStore = continueWatchingStore,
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
        compose.onNodeWithTag("rail_series").performTouchInput { click() }
    }

    private fun openDetail() {
        waitForText("Testserie")
        compose.onNodeWithTag("series_item_series_900").performTouchInput { click() }
        compose.onNodeWithTag("series_detail").assertExists()
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text, substring = substring)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun `the series information view lists seasons and episodes`() {
        openSeriesCatalog()
        openDetail()

        compose.onNodeWithTag("season_selector").assertExists()
        compose.onNodeWithTag("season_1").assertExists()
        compose.onNodeWithTag("season_2").assertExists()
        compose.onNodeWithTag("episode_ep_1").assertExists()
        compose.onNodeWithTag("episode_ep_2").assertExists()
        compose.onNodeWithText("Första avsnittets handling.").assertExists()
        compose.onNodeWithText("42 min", substring = true).assertExists()
    }

    @Test
    fun `the season selector switches the episode list`() {
        openSeriesCatalog()
        openDetail()

        compose.onNodeWithTag("season_2").performTouchInput { click() }

        compose.onNodeWithTag("episode_ep_3").assertExists()
        compose.onNodeWithTag("episode_ep_1").assertDoesNotExist()
    }

    @Test
    fun `series metadata and favourite are available`() {
        openSeriesCatalog()
        openDetail()

        compose.onNodeWithText("2020").assertExists()
        compose.onNodeWithText("★ 8,2").assertExists()
        compose.onNodeWithText("En serie om tester.").assertExists()

        compose.onNodeWithTag("series_favorite").performTouchInput { click() }

        compose.waitForIdle()
        assertTrue(favoritesStore.load("xt").contains("series:series_900"))
    }

    @Test
    fun `the last watched episode is marked and can be continued`() {
        continueWatchingStore.record(
            "xt",
            ContinueWatchingEntry(
                key = "series_ep:ep_2",
                title = "Testserie",
                subtitle = "S1 · A2 · Andra avsnittet",
                positionMs = 1_200_000,
                durationMs = 3_600_000,
                seriesProviderId = "900",
                seriesName = "Testserie",
                seasonNumber = 1,
                episodeNumber = 2,
                episodeTitle = "Andra avsnittet",
            ),
        )
        openSeriesCatalog()
        openDetail()

        waitForText("SENAST SEDD")
        compose.onNodeWithText("Fortsätt 1x2", substring = true).assertExists()

        compose.onNodeWithTag("series_resume").performTouchInput { click() }

        compose.runOnIdle {
            val request = checkNotNull(lastSession?.request)
            assertEquals("series_ep:ep_2", request.contentKey)
            assertEquals("900", request.seriesProviderId)
            assertEquals(1, request.seasonNumber)
            assertEquals(2, request.episodeNumber)
            assertTrue(request.sources.first().url.endsWith("/7002.mp4"))
        }
    }

    @Test
    fun `playing an episode carries enough metadata to resume it later`() {
        openSeriesCatalog()
        openDetail()

        compose.onNodeWithTag("episode_ep_1").performTouchInput { click() }

        compose.runOnIdle {
            val request = checkNotNull(lastSession?.request)
            assertEquals("series_ep:ep_1", request.contentKey)
            assertEquals("Testserie", request.title)
            assertEquals("900", request.seriesProviderId)
            assertEquals("Första avsnittet", request.episodeTitle)
        }
    }

    @Test
    fun `the first episode is offered when nothing has been watched`() {
        openSeriesCatalog()
        openDetail()

        compose.onNodeWithText("Spela första avsnittet", substring = true).assertExists()
        compose.onNodeWithTag("series_resume").performTouchInput { click() }

        compose.runOnIdle {
            assertEquals("series_ep:ep_1", lastSession?.request?.contentKey)
        }
    }

    @Test
    fun `back returns from the series to the catalog`() {
        openSeriesCatalog()
        openDetail()

        compose.onNodeWithTag("btn_back").performTouchInput { click() }

        compose.onNodeWithTag("series_detail").assertDoesNotExist()
        waitForText("Testserie")
        compose.onNodeWithTag("series_item_series_900").assertExists()
    }
}
