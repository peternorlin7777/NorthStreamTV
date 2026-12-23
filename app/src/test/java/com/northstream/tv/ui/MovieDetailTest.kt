package com.northstream.tv.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.ContinueWatchingEntry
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
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Movies as a first-class library: catalog → information view → playback, with resume. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class MovieDetailTest {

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

    private val movies = listOf(
        Movie(
            id = "vod_501",
            name = "Testfilm Ett",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
            groupTitle = "Action",
            containerExtension = "mp4",
            rating = "7.5",
            duration = "01:32:00",
            year = "2021",
            genre = "Action",
            sourceId = "xt",
        ),
        Movie(
            id = "vod_502",
            name = "Testfilm Två",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/502.mkv",
            groupTitle = "Action",
            containerExtension = "mkv",
            sourceId = "xt",
        ),
    )

    private class FakeRepository(private val movies: List<Movie>) : ContentRepository {
        override suspend fun live(source: PlaylistSource) =
            Playlist(sourceId = source.id, categories = emptyList(), channels = emptyList())

        override suspend fun movies(source: PlaylistSource) = Catalog(
            listOf(Category("10", "Action", StreamKind.MOVIE)),
            movies,
        )

        // The plot is no longer part of the catalog: it comes from the film's own
        // `get_vod_info` when the information view opens.
        override suspend fun moviePlot(source: PlaylistSource, movie: Movie): String? =
            if (movie.id == "vod_501") "En handling som leverantören skickade." else null

        override suspend fun series(source: PlaylistSource) =
            Catalog(emptyList(), emptyList<SeriesSummary>())

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = SeriesDetail(id = seriesId, name = fallbackName)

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

    private fun openMovies() {
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = FakeRepository(movies),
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
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text, substring = substring)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    private fun openFirstMovie() {
        waitForText("Testfilm Ett")
        compose.onNodeWithTag("movie_item_vod_501").performTouchInput { click() }
        compose.onNodeWithTag("movie_detail").assertExists()
    }

    @Test
    fun `the catalog opens the information view instead of starting playback`() {
        openMovies()
        openFirstMovie()

        compose.runOnIdle { assertEquals(null, lastSession) }
    }

    @Test
    fun `the information view shows metadata that the provider sent`() {
        openMovies()
        openFirstMovie()

        compose.onNodeWithTag("movie_detail_title").assertExists()
        waitForText("En handling som leverantören skickade.")
        compose.onNodeWithText("En handling som leverantören skickade.").assertExists()
        // The chip row and the information rows both carry these values.
        assertTrue(compose.onAllNodesWithText("2021").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Action").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("1 tim 32 min").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("★ 7,5").fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText("År").assertExists()
        compose.onNodeWithText("Genre").assertExists()
        compose.onNodeWithText("Speltid").assertExists()
        compose.onNodeWithText("Betyg").assertExists()
        compose.onNodeWithTag("movie_detail_plot").assertExists()
    }

    @Test
    fun `missing metadata is explained instead of invented`() {
        openMovies()
        waitForText("Testfilm Två")
        compose.onNodeWithTag("movie_item_vod_502").performTouchInput { click() }

        compose.onNodeWithTag("movie_detail").assertExists()
        // No description is not a failure: the block is simply absent, with no empty frame and no
        // message about it.
        compose.waitForIdle()
        compose.onNodeWithTag("movie_detail_plot").assertDoesNotExist()
        // No year/genre/runtime rows for a film without them.
        assertTrue(compose.onAllNodesWithText("År").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Genre").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `playback starts from the information view`() {
        openMovies()
        openFirstMovie()

        compose.onNodeWithTag("movie_detail_play").performTouchInput { click() }

        compose.runOnIdle {
            val request = checkNotNull(lastSession?.request)
            assertEquals("Testfilm Ett", request.title)
            assertEquals("vod:vod_501", request.contentKey)
            assertTrue(request.sources.first().url.endsWith("/501.mp4"))
        }
    }

    @Test
    fun `favourite is stored per profile from the information view`() {
        openMovies()
        openFirstMovie()

        compose.onNodeWithTag("movie_detail_favorite").performTouchInput { click() }

        compose.waitForIdle()
        assertTrue(favoritesStore.load("xt").contains("vod:vod_501"))
        compose.onNodeWithText("★ Favorit").assertExists()
    }

    @Test
    fun `a saved position is offered and resumes from the information view`() {
        continueWatchingStore.record(
            "xt",
            ContinueWatchingEntry(
                key = "vod:vod_501",
                title = "Testfilm Ett",
                subtitle = "Action",
                positionMs = 600_000,
                durationMs = 3_600_000,
            ),
        )
        openMovies()
        openFirstMovie()

        waitForText("Fortsätt titta · 10:00 spelat av 1:00:00", substring = true)
        compose.onNodeWithText("Fortsätt från 10:00", substring = true).assertExists()
    }

    @Test
    fun `a resume position stored while the information view is open is shown`() {
        var token by mutableIntStateOf(0)
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = FakeRepository(movies),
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
                    playbackClosedToken = token,
                )
            }
        }
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        openFirstMovie()
        // Nothing is stored yet, so the pane offers no resume button.
        assertTrue(
            compose.onAllNodesWithText("Fortsätt från", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )

        // Playback writes its position while the pane is open, and closing the player is what
        // refreshes the resume list the pane is keyed on.
        continueWatchingStore.record(
            "xt",
            ContinueWatchingEntry(
                key = "vod:vod_501",
                title = "Testfilm Ett",
                subtitle = "Action",
                positionMs = 600_000,
                durationMs = 3_600_000,
            ),
        )
        compose.runOnIdle { token++ }

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Fortsätt från 10:00", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `back returns to the same filtered catalog with focus on the movie`() {
        openMovies()
        waitForText("Testfilm Ett")

        compose.onNodeWithTag("field_search").requestFocus()
        compose.onNodeWithTag("field_search").performTextInput("Testfilm Ett")
        waitForText("1 av 2")

        compose.onNodeWithTag("movie_item_vod_501").performTouchInput { click() }
        compose.onNodeWithTag("movie_detail").assertExists()

        compose.onNodeWithTag("movie_detail_back").performTouchInput { click() }

        compose.onNodeWithTag("movie_detail").assertDoesNotExist()
        waitForText("1 av 2")
        compose.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                compose.onNodeWithTag("movie_item_vod_501").assertIsFocused()
            }.isSuccess
        }
    }
}
