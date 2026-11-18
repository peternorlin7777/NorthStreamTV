package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.epg.GuideChannel
import com.northstream.tv.data.epg.GuideProgramme
import com.northstream.tv.data.epg.GuideResult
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

/** One search across channels, movies, series and guide programmes. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class UnifiedSearchTest {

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

    private val channel = Channel(
        id = "xt_101",
        name = "Testkanalen",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
        groupTitle = "Sport",
        sourceId = "xt",
        providerId = "101",
        epgChannelId = "sport1.se",
        number = 101,
    )

    private val secondChannel = Channel(
        id = "xt_102",
        name = "Andra kanalen",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/102.m3u8",
        groupTitle = "Sport",
        sourceId = "xt",
        providerId = "102",
        number = 102,
    )

    private val movie = Movie(
        id = "vod_501",
        name = "Testfilm Ett",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
        groupTitle = "Action",
        containerExtension = "mp4",
        year = "2021",
        genre = "Action",
        rating = "7.5",
        sourceId = "xt",
    )

    private val series = SeriesSummary(
        id = "series_900",
        providerId = "900",
        name = "Testserie",
        groupTitle = "Drama",
        year = "2020",
        sourceId = "xt",
    )

    private val detail = SeriesDetail(
        id = "series_900",
        providerId = "900",
        name = "Testserie",
        seasons = listOf(
            Season(
                1,
                "Säsong 1",
                listOf(
                    Episode(
                        id = "ep_1",
                        title = "Första avsnittet",
                        season = 1,
                        number = 1,
                        streamUrl = "http://panel.example:8080/series/testuser/synthetic-pass/7001.mp4",
                    ),
                ),
            ),
        ),
    )

    private val now = System.currentTimeMillis()

    private val guide = GuideResult.Ready(
        channels = listOf(
            GuideChannel(
                channel = channel,
                programmes = listOf(
                    GuideProgramme(
                        id = "p1",
                        channelId = "sport1.se",
                        title = "Pågående program",
                        description = "Handlar om sport.",
                        startMillis = now - 30 * 60 * 1000,
                        endMillis = now + 30 * 60 * 1000,
                    ),
                ),
            ),
        ),
        windowStartMillis = now - 6 * 60 * 60 * 1000,
        windowEndMillis = now + 18 * 60 * 60 * 1000,
    )

    private class FakeRepository(
        private val channels: List<Channel>,
        private val movie: Movie,
        private val series: SeriesSummary,
        private val detail: SeriesDetail,
        private val guide: GuideResult,
    ) : ContentRepository {
        override suspend fun live(source: PlaylistSource) = Playlist(
            sourceId = source.id,
            categories = listOf(Category("1", "Sport")),
            channels = channels,
        )

        override suspend fun movies(source: PlaylistSource) =
            Catalog(listOf(Category("10", "Action", StreamKind.MOVIE)), listOf(movie))

        override suspend fun series(source: PlaylistSource) =
            Catalog(listOf(Category("20", "Drama", StreamKind.SERIES)), listOf(series))

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = detail

        override suspend fun epg(source: PlaylistSource, channel: Channel, limit: Int): List<EpgEntry> =
            emptyList()

        override suspend fun account(source: PlaylistSource) =
            XtreamAccount(username = "testuser", status = "Active", isActive = true)

        override suspend fun guide(
            source: PlaylistSource,
            channels: List<Channel>,
            windowStartMillis: Long,
            windowEndMillis: Long,
            force: Boolean,
        ): GuideResult = guide
    }

    private lateinit var favoritesStore: FavoritesStore
    private var lastSession: PlaybackSession? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        favoritesStore = FavoritesStore(context)
        lastSession = null
    }

    private fun setLibrary() {
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = FakeRepository(
                        channels = listOf(channel, secondChannel),
                        movie = movie,
                        series = series,
                        detail = detail,
                        guide = guide,
                    ),
                    favoritesStore = favoritesStore,
                    continueWatchingStore = ContinueWatchingStore(
                        ApplicationProvider.getApplicationContext<Context>(),
                    ),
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

    private fun openSearch(query: String) {
        setLibrary()
        compose.onNodeWithTag("rail_search").performTouchInput { click() }
        compose.onNodeWithTag("search_field").requestFocus()
        compose.onNodeWithTag("search_field").performTextInput(query)
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text, substring = substring)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    /** The search runs off the UI thread, so a hit is waited for by its own tag. */
    private fun waitForHit(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `one query finds channels movies and series`() {
        openSearch("Test")

        waitForText("Kanaler")
        waitForText("Filmer")
        waitForText("Serier")
        compose.onNodeWithTag("search_pane").assertExists()
    }

    @Test
    fun `a channel hit starts playback directly`() {
        openSearch("Testkanalen")

        waitForHit("search_channel_xt_101")
        compose.onNodeWithTag("search_channel_xt_101").performTouchInput { click() }

        compose.runOnIdle {
            assertEquals("Testkanalen", lastSession?.request?.title)
            // The search result carries the channel list, so the player can zap from here too.
            assertTrue(lastSession?.canZap == true)
        }
    }

    @Test
    fun `a movie hit opens the information view`() {
        openSearch("Testfilm")

        waitForHit("search_movie_vod_501")
        compose.onNodeWithTag("search_movie_vod_501").performTouchInput { click() }

        compose.onNodeWithTag("movie_detail").assertExists()
        compose.onNodeWithTag("movie_detail_title").assertExists()
    }

    @Test
    fun `a series hit opens the series view`() {
        openSearch("Testserie")

        waitForHit("search_series_series_900")
        compose.onNodeWithTag("search_series_series_900").performTouchInput { click() }

        compose.onNodeWithTag("series_detail").assertExists()
    }

    @Test
    fun `programmes in the guide are searchable and play their channel`() {
        setLibrary()
        // Opening Live-TV loads the bulk guide that also feeds the search.
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Testkanalen")
        compose.waitForIdle()

        compose.onNodeWithTag("rail_search").performTouchInput { click() }
        compose.onNodeWithTag("search_field").requestFocus()
        compose.onNodeWithTag("search_field").performTextInput("Pågående")

        waitForText("Program i TV-guiden")
        waitForHit("search_programme_xt_101_p1")
        waitForText("Pågående program")
        compose.onNodeWithTag("search_programme_xt_101_p1").performTouchInput { click() }

        compose.runOnIdle {
            assertEquals("Testkanalen", lastSession?.request?.title)
        }
    }

    @Test
    fun `short queries and empty results are explained`() {
        openSearch("T")

        waitForText("Sök i hela utbudet")
        assertTrue(
            compose.onAllNodesWithText("Kanaler").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun `a query without hits says so`() {
        openSearch("zzzznone")

        waitForText("Inga träffar på ”zzzznone”", substring = true)
    }
}
