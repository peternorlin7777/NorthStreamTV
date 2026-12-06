package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoriteKind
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
import com.northstream.tv.ui.PlaybackSession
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

/** Home rows and the favourites workspace, driven by an in-memory repository. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class HomeAndFavoritesTest {

    @get:Rule
    val compose = createComposeRule()

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
        outputFormats = listOf("m3u8", "ts"),
    )

    private val channels = listOf(
        Channel(
            id = "xt_101",
            name = "Sportkanalen",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
            groupTitle = "Sport",
            sourceId = "xt",
            providerId = "101",
            epgChannelId = "sport1.se",
        ),
        Channel(
            id = "xt_102",
            name = "Nyhetskanalen",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/102.m3u8",
            groupTitle = "Nyheter",
            sourceId = "xt",
            providerId = "102",
            epgChannelId = "nyheter.se",
        ),
    )

    private val movies = listOf(
        Movie(
            id = "vod_501",
            name = "Äldre film",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
            groupTitle = "Action",
            addedAtSeconds = 1_700_000_000,
        ),
        Movie(
            id = "vod_502",
            name = "Nyaste filmen",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/502.mp4",
            groupTitle = "Action",
            addedAtSeconds = 1_710_000_000,
        ),
    )

    private val series = listOf(
        SeriesSummary(
            id = "series_900",
            providerId = "900",
            name = "Testserie",
            groupTitle = "Drama",
            addedAtSeconds = 1_700_000_000,
        ),
    )

    private class FakeRepository(
        var channels: List<Channel> = emptyList(),
        var movies: List<Movie> = emptyList(),
        var series: List<SeriesSummary> = emptyList(),
    ) : ContentRepository {
        override suspend fun live(source: PlaylistSource) = Playlist(
            sourceId = source.id,
            categories = listOf(Category("c1", "Sport"), Category("c2", "Nyheter")),
            channels = channels,
        )

        override suspend fun movies(source: PlaylistSource) =
            Catalog(listOf(Category("m1", "Action", StreamKind.MOVIE)), movies)

        override suspend fun series(source: PlaylistSource) =
            Catalog(listOf(Category("s1", "Drama", StreamKind.SERIES)), series)

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = SeriesDetail(
            id = "series_$seriesId",
            providerId = seriesId,
            name = fallbackName,
            seasons = listOf(
                Season(
                    1,
                    "Säsong 1",
                    listOf(
                        Episode(
                            id = "ep_1",
                            title = "Första",
                            season = 1,
                            number = 1,
                            streamUrl = "http://panel.example:8080/series/testuser/synthetic-pass/7001.mp4",
                        ),
                    ),
                ),
            ),
        )

        override suspend fun epg(source: PlaylistSource, channel: Channel, limit: Int): List<EpgEntry> =
            emptyList()

        override suspend fun account(source: PlaylistSource) = XtreamAccount(
            username = "testuser",
            status = "Active",
            isActive = true,
        )
    }

    private lateinit var favoritesStore: FavoritesStore
    private lateinit var continueWatchingStore: ContinueWatchingStore
    private var lastRequest: PlaybackSession? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        favoritesStore = FavoritesStore(context)
        continueWatchingStore = ContinueWatchingStore(context)
        lastRequest = null
    }

    private fun setLibrary(repository: ContentRepository = FakeRepository(channels, movies, series)) {
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = repository,
                    favoritesStore = favoritesStore,
                    continueWatchingStore = continueWatchingStore,
                    connectionTester = XtreamConnectionTester {
                        XtreamAccount(username = "testuser", status = "Active", isActive = true)
                    },
                    onBack = {},
                    onPlay = { lastRequest = it },
                    onOpenDemo = {},
                    onProfileSaved = {},
                    onProfileDeleted = {},
                )
            }
        }
    }

    /**
     * Waits for a text on the test thread, idling Compose between attempts. `waitUntil` only
     * sleeps, so a state change that still needs a frame (the home rows are built off the UI
     * thread) may never be composed while it waits.
     */
    private fun waitForText(text: String, substring: Boolean = false) {
        val deadline = System.currentTimeMillis() + 10_000
        while (compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isEmpty()) {
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("the text \"$text\" did not appear within 10s")
            }
            compose.waitForIdle()
            Thread.sleep(10)
        }
    }

    /** The workspace opens on Favoriter, so the Home tests step over to Hem first. */
    private fun openHome() {
        waitForText("Hem")
        compose.onNodeWithTag("rail_home").performTouchInput { click() }
    }

    @Test
    fun `the workspace opens on the favourites section`() {
        setLibrary()

        waitForText("Favoriter")
        compose.onNodeWithTag("favorites_pane").assertExists()
        compose.onNodeWithTag("favorites_filter_live").assertExists()
        assertTrue(compose.onAllNodesWithText("Nya filmer").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `home shows a newest movies row only with added dates`() {
        setLibrary()
        openHome()

        waitForText("Nya filmer")
        compose.onNodeWithTag("home_new_movies_item_vod_vod_502").assertExists()
        compose.onNodeWithTag("home_new_movies_item_vod_vod_501").assertExists()
        // No favourites and no history yet.
        assertTrue(compose.onAllNodesWithText("Favoritkanaler").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Fortsätt titta").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `home hides the newest row when the provider sends no added dates`() {
        val withoutDates = movies.map { it.copy(addedAtSeconds = null) }
        setLibrary(FakeRepository(channels, withoutDates, emptyList()))
        openHome()

        waitForText("Inget att visa ännu")
        assertTrue(compose.onAllNodesWithText("Nya filmer").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Nya serier").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `continue watching row resumes the movie with its content key`() {
        continueWatchingStore.record(
            "xt",
            ContinueWatchingEntry(
                key = "vod:vod_501",
                title = "Äldre film",
                subtitle = "Action",
                positionMs = 600_000,
                durationMs = 3_600_000,
            ),
        )
        setLibrary()
        openHome()

        waitForText("Fortsätt titta")
        compose.onNodeWithTag("home_continue_item_vod_vod_501").performTouchInput { click() }

        compose.runOnIdle {
            val request = checkNotNull(lastRequest?.request)
            assertEquals("Äldre film", request.title)
            assertEquals("vod:vod_501", request.contentKey)
            assertTrue(request.sources.first().url.endsWith("/501.mp4"))
        }
    }

    @Test
    fun `continue watching row reopens a series episode and resumes it`() {
        continueWatchingStore.record(
            "xt",
            ContinueWatchingEntry(
                key = "series_ep:ep_1",
                title = "Testserie",
                subtitle = "S1 · A1 · Första",
                positionMs = 600_000,
                durationMs = 3_600_000,
                seriesProviderId = "900",
                seriesName = "Testserie",
                seasonNumber = 1,
                episodeNumber = 1,
                episodeTitle = "Första",
            ),
        )
        setLibrary()
        openHome()

        waitForText("Fortsätt titta")
        compose.onNodeWithTag("home_continue_item_series_ep_ep_1").performTouchInput { click() }

        compose.onNodeWithTag("series_detail").assertExists()
        compose.waitUntil(timeoutMillis = 10_000) { lastRequest != null }
        compose.runOnIdle {
            assertEquals("series_ep:ep_1", lastRequest?.request?.contentKey)
            assertEquals("900", lastRequest?.request?.seriesProviderId)
            assertEquals(1, lastRequest?.request?.seasonNumber)
        }
    }

    @Test
    fun `favourites row on home appears after favouriting a channel in live`() {
        setLibrary()
        waitForText("Hem")

        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Sportkanalen")
        compose.onNodeWithTag("live_fav_xt_101").performTouchInput { click() }
        compose.onNodeWithTag("rail_home").performTouchInput { click() }

        waitForText("Favoritkanaler")
        compose.onNodeWithTag("home_favourite_channels_item_live_xt_101").performTouchInput { click() }
        compose.runOnIdle { assertEquals("Sportkanalen", lastRequest?.request?.title) }
    }

    @Test
    fun `favourites view splits the starred items into channels movies and series`() {
        favoritesStore.toggle("xt", FavoriteKind.CHANNEL, "xt_101")
        favoritesStore.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        favoritesStore.toggle("xt", FavoriteKind.SERIES, "series_900")
        setLibrary()
        waitForText("Hem")

        compose.onNodeWithTag("rail_favorites").performTouchInput { click() }
        waitForText("Favoriter")

        // Kanaler opens first and holds only the starred channel, not the whole catalogue.
        compose.onNodeWithTag("favorites_item_live_xt_101").assertExists()
        compose.onNodeWithTag("favorites_item_live_xt_102").assertDoesNotExist()
        compose.onNodeWithTag("favorites_item_vod_vod_501").assertDoesNotExist()

        compose.onNodeWithTag("favorites_item_live_xt_101").performTouchInput { click() }
        compose.runOnIdle { assertEquals("Sportkanalen", lastRequest?.request?.title) }

        compose.onNodeWithTag("favorites_filter_vod").performTouchInput { click() }
        compose.onNodeWithTag("favorites_item_vod_vod_501").assertExists()
        compose.onNodeWithTag("favorites_item_live_xt_101").assertDoesNotExist()

        compose.onNodeWithTag("favorites_item_vod_vod_501").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals("Äldre film", lastRequest?.request?.title)
            assertEquals("vod:vod_501", lastRequest?.request?.contentKey)
        }

        compose.onNodeWithTag("favorites_filter_series").performTouchInput { click() }
        compose.onNodeWithTag("favorites_item_series_series_900").performTouchInput { click() }
        compose.onNodeWithTag("series_detail").assertExists()
        compose.onNodeWithTag("series_title").assertExists()
    }

    @Test
    fun `the category chips replace the mixed all filter`() {
        setLibrary()
        waitForText("Hem")

        compose.onNodeWithTag("rail_favorites").performTouchInput { click() }
        waitForText("Favoriter")

        // The three categories are the only chips: no "Alla" and no separate groups chip.
        compose.onNodeWithTag("favorites_filter_live").assertExists()
        compose.onNodeWithTag("favorites_filter_vod").assertExists()
        compose.onNodeWithTag("favorites_filter_series").assertExists()
        compose.onNodeWithTag("favorites_filter_all").assertDoesNotExist()
        compose.onNodeWithTag("favorites_filter_group").assertDoesNotExist()
    }

    @Test
    fun `removing a favourite in its category persists`() {
        favoritesStore.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        setLibrary()
        waitForText("Hem")

        compose.onNodeWithTag("rail_favorites").performTouchInput { click() }
        waitForText("Favoriter")
        compose.onNodeWithTag("favorites_filter_vod").performTouchInput { click() }
        compose.onNodeWithTag("favorites_toggle_vod_vod_501").performTouchInput { click() }

        waitForText("Inga favoriter i filmer")
        assertTrue(favoritesStore.load("xt").isEmpty())
    }

    @Test
    fun `an empty catalogue explains itself in the favourites view`() {
        setLibrary(FakeRepository())
        waitForText("Hem")

        compose.onNodeWithTag("rail_favorites").performTouchInput { click() }

        waitForText("Inga favoriter i kanaler")
        compose.onNodeWithTag("favorites_open_live").assertExists()
    }

    @Test
    fun `home without content shows the empty state instead of the header shortcut`() {
        setLibrary(FakeRepository())
        openHome()

        waitForText("Inget att visa ännu")
        // Nothing to play, so the start shortcut must not be offered.
        compose.onNodeWithTag("home_open_live").assertDoesNotExist()
        compose.onNodeWithTag("home_open_guide").assertDoesNotExist()
    }

    @Test
    fun `home row shortcut opens the matching section`() {
        setLibrary()
        openHome()
        waitForText("Nya filmer")

        compose.onNodeWithTag("home_more_movies").performTouchInput { click() }

        waitForText("Filmer")
        compose.onNodeWithTag("rail_movies").assertExists()
        compose.onNodeWithTag("field_search").assertExists()
    }

    @Test
    fun `the section rail is navigable with the d-pad`() {
        setLibrary()
        waitForText("Hem")

        compose.onNodeWithTag("rail_home").requestFocus()
        compose.onNodeWithTag("rail_home").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("rail_live").assertIsFocused()

        compose.onNodeWithTag("rail_live").performKeyInput { pressKey(Key.DirectionCenter) }
        waitForText("Sportkanalen")
    }

    @Test
    fun `favourites remain after switching sections and are persisted per profile`() {
        setLibrary()
        waitForText("Hem")
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Sportkanalen")
        compose.onNodeWithTag("live_fav_xt_102").performTouchInput { click() }

        // Leaving and re-entering the workspace section keeps the star state.
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        compose.onNodeWithTag("rail_favorites").performTouchInput { click() }
        waitForText("Favoriter")
        compose.onNodeWithTag("favorites_item_live_xt_102").assertExists()

        // The key is written to storage, so an app restart keeps it.
        val reopened = FavoritesStore(ApplicationProvider.getApplicationContext<Context>())
        assertEquals(setOf("live:xt_102"), reopened.load("xt"))
    }
}
