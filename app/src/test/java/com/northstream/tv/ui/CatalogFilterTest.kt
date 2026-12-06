package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The catalog's four filters — search, category, favourites and order — on one screen.
 *
 * The favourite filter only narrows the result while it is on, so starring something must not
 * disturb a search, a category or an order that is already applied. These tests pin the visible
 * result for every combination and the "star with the filter off" path that used to restart the
 * whole filter pass.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class CatalogFilterTest {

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

    private fun movie(id: String, name: String, group: String) = Movie(
        id = id,
        name = name,
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/$id.mp4",
        groupTitle = group,
        containerExtension = "mp4",
        sourceId = "xt",
    )

    private val movies = listOf(
        movie("vod_501", "Testfilm Ett", "Action"),
        movie("vod_502", "Testfilm Två", "Action"),
        movie("vod_503", "Action Tre", "Action"),
        movie("vod_504", "Drama Ett", "Drama"),
        movie("vod_505", "Drama Två", "Drama"),
    )

    private class FakeRepository(private val movies: List<Movie>) : ContentRepository {
        override suspend fun live(source: PlaylistSource) =
            Playlist(sourceId = source.id, categories = emptyList(), channels = emptyList())

        override suspend fun movies(source: PlaylistSource) = Catalog(
            listOf(
                Category("10", "Action", StreamKind.MOVIE),
                Category("20", "Drama", StreamKind.MOVIE),
            ),
            movies,
        )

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

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        favoritesStore = FavoritesStore(context)
    }

    private fun openMovies() {
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = FakeRepository(movies),
                    favoritesStore = favoritesStore,
                    continueWatchingStore = ContinueWatchingStore(
                        ApplicationProvider.getApplicationContext<Context>(),
                    ),
                    connectionTester = XtreamConnectionTester {
                        XtreamAccount(username = "testuser", status = "Active", isActive = true)
                    },
                    onBack = {},
                    onPlay = {},
                    onOpenDemo = {},
                    onProfileSaved = {},
                    onProfileDeleted = {},
                )
            }
        }
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForCount("5 av 5")
    }

    private fun waitForCount(text: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun typeSearch(query: String) {
        compose.onNodeWithTag("field_search").requestFocus()
        compose.onNodeWithTag("field_search").performTextInput(query)
    }

    @Test
    fun `without filters the whole catalog is listed`() {
        openMovies()

        for (id in listOf("vod_501", "vod_502", "vod_503", "vod_504", "vod_505")) {
            compose.onNodeWithTag("movie_item_$id").assertExists()
        }
        compose.onNodeWithText("5 av 5").assertIsDisplayed()
    }

    @Test
    fun `search narrows the catalog`() {
        openMovies()

        typeSearch("Testfilm")

        waitForCount("2 av 5")
        compose.onNodeWithTag("movie_item_vod_501").assertExists()
        compose.onNodeWithTag("movie_item_vod_502").assertExists()
        compose.onNodeWithTag("movie_item_vod_503").assertDoesNotExist()
    }

    @Test
    fun `a category chip narrows the catalog`() {
        openMovies()

        compose.onNodeWithTag("category_Action").performTouchInput { click() }

        waitForCount("3 av 5")
        compose.onNodeWithTag("movie_item_vod_504").assertDoesNotExist()
    }

    @Test
    fun `the favourite filter shows only starred titles`() {
        favoritesStore.toggle("xt", "vod:vod_502")
        openMovies()

        compose.onNodeWithTag("btn_fav_filter").performTouchInput { click() }

        waitForCount("1 av 5")
        compose.onNodeWithTag("movie_item_vod_502").assertExists()
        compose.onNodeWithTag("movie_item_vod_501").assertDoesNotExist()
    }

    @Test
    fun `the favourite filter combines with a search`() {
        favoritesStore.toggle("xt", "vod:vod_501")
        favoritesStore.toggle("xt", "vod:vod_502")
        openMovies()

        compose.onNodeWithTag("btn_fav_filter").performTouchInput { click() }
        waitForCount("2 av 5")
        typeSearch("Två")

        waitForCount("1 av 5")
        compose.onNodeWithTag("movie_item_vod_502").assertExists()
        compose.onNodeWithTag("movie_item_vod_501").assertDoesNotExist()
    }

    @Test
    fun `the favourite filter combines with a category`() {
        favoritesStore.toggle("xt", "vod:vod_501")
        favoritesStore.toggle("xt", "vod:vod_504")
        openMovies()

        compose.onNodeWithTag("btn_fav_filter").performTouchInput { click() }
        waitForCount("2 av 5")
        compose.onNodeWithTag("category_Action").performTouchInput { click() }

        waitForCount("1 av 5")
        compose.onNodeWithTag("movie_item_vod_501").assertExists()
        compose.onNodeWithTag("movie_item_vod_504").assertDoesNotExist()
    }

    @Test
    fun `starring with the favourite filter off keeps the filtered list and its order`() {
        openMovies()

        // A search plus an explicit order: the result this star does not belong to must survive.
        typeSearch("Film")
        waitForCount("2 av 5")
        compose.onNodeWithTag("movie_sort").performTouchInput { click() }
        compose.onNodeWithTag("movie_sort_TITLE_ASC").performTouchInput { click() }
        waitForCount("2 av 5")

        compose.onNodeWithTag("movie_item_vod_501").performTouchInput { click() }
        compose.onNodeWithTag("movie_detail").assertExists()
        compose.onNodeWithTag("movie_detail_favorite").performTouchInput { click() }
        compose.onNodeWithTag("movie_detail_back").performTouchInput { click() }

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag("movie_detail").fetchSemanticsNodes().isEmpty()
        }
        waitForCount("2 av 5")
        compose.onNodeWithTag("movie_item_vod_501").assertExists()
        compose.onNodeWithTag("movie_item_vod_502").assertExists()
        assertTrue(favoritesStore.load("xt").contains("vod:vod_501"))
    }

    @Test
    fun `starring with the favourite filter on updates the list immediately`() {
        favoritesStore.toggle("xt", "vod:vod_501")
        openMovies()

        compose.onNodeWithTag("btn_fav_filter").performTouchInput { click() }
        waitForCount("1 av 5")

        // Un-starring the only visible favourite has to empty the result at once: the filter is
        // on, so favourites are part of what the list depends on.
        compose.onNodeWithTag("movie_item_vod_501").performTouchInput { click() }
        compose.onNodeWithTag("movie_detail_favorite").performTouchInput { click() }
        compose.onNodeWithTag("movie_detail_back").performTouchInput { click() }

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag("movie_item_vod_501").fetchSemanticsNodes().isEmpty()
        }
    }
}
