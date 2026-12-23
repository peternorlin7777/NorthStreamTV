package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.CatalogMaintenance
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.http.HttpStatusException
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.ContentSort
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
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Library UI driven by an in-memory repository; no network and no real credentials. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class LibraryScreenTest {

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
            name = "Testkanal Ett",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
            groupTitle = "Sport",
            sourceId = "xt",
            providerId = "101",
        ),
        Channel(
            id = "xt_102",
            name = "Testkanal Två",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/102.m3u8",
            groupTitle = "Sport",
            sourceId = "xt",
            providerId = "102",
        ),
        Channel(
            id = "xt_103",
            name = "Nyhetskanal",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/103.m3u8",
            groupTitle = "Nyheter",
            sourceId = "xt",
            providerId = "103",
        ),
    )

    private val movies = listOf(
        Movie(
            id = "vod_501",
            name = "Testfilm Ett",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
            groupTitle = "Action",
            containerExtension = "mp4",
        ),
    )

    private val series = listOf(
        SeriesSummary(
            id = "series_900",
            providerId = "900",
            name = "Testserie",
            groupTitle = "Drama",
        ),
    )

    private val detail = SeriesDetail(
        id = "series_900",
        name = "Testserie",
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
                    ),
                ),
            ),
        ),
    )

    private val account = XtreamAccount(
        username = "testuser",
        status = "Active",
        isActive = true,
        maxConnections = 2,
        activeConnections = 0,
        allowedOutputFormats = listOf("m3u8", "ts"),
    )

    private class FakeRepository(private val failFirstLiveCall: Boolean = false) :
        ContentRepository, CatalogMaintenance {
        var liveCalls = 0
        var movieCalls = 0

        /** When the fake says its catalogs were downloaded; null means "nothing stored". */
        var fetchedAt: Long? = null

        var liveData: List<Channel> = emptyList()
        var movieData: List<Movie> = emptyList()
        var seriesData: List<SeriesSummary> = emptyList()
        var detailData: SeriesDetail? = null
        var epgData: List<EpgEntry> = emptyList()
        var accountData: XtreamAccount? = null

        override suspend fun live(source: PlaylistSource): Playlist {
            liveCalls++
            if (failFirstLiveCall && liveCalls == 1) {
                throw HttpStatusException(500)
            }
            return Playlist(
                sourceId = source.id,
                categories = listOf(
                    Category("c1", "Sport"),
                    Category("c2", "Nyheter"),
                ),
                channels = liveData,
            )
        }

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> {
            movieCalls++
            return Catalog(
                listOf(Category("m1", "Action", StreamKind.MOVIE)),
                movieData,
            )
        }

        override suspend fun lastFetchedAt(source: PlaylistSource): Long? = fetchedAt

        override suspend fun expire(source: PlaylistSource) {
            fetchedAt = null
        }

        override suspend fun isStale(source: PlaylistSource): Boolean = fetchedAt == null

        override suspend fun series(source: PlaylistSource) = Catalog(
            listOf(Category("s1", "Drama", StreamKind.SERIES)),
            seriesData,
        )

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = checkNotNull(detailData)

        override suspend fun epg(
            source: PlaylistSource,
            channel: Channel,
            limit: Int,
        ): List<EpgEntry> = epgData

        override suspend fun account(source: PlaylistSource): XtreamAccount =
            checkNotNull(accountData)
    }

    private lateinit var favoritesStore: FavoritesStore
    private lateinit var continueWatchingStore: ContinueWatchingStore
    private var lastRequest: PlaybackSession? = null

    private fun repository(failFirstLiveCall: Boolean = false) = FakeRepository(failFirstLiveCall).apply {
        liveData = channels
        movieData = movies
        seriesData = series
        detailData = detail
        accountData = account
        epgData = listOf(
            EpgEntry(
                id = "ep1",
                channelId = "101",
                title = "Testprogram",
                description = "Ett program i tablån.",
                startMillis = 1_710_000_000_000,
                endMillis = 1_710_003_600_000,
                nowPlaying = true,
            ),
        )
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_catalogs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        favoritesStore = FavoritesStore(context)
        continueWatchingStore = ContinueWatchingStore(context)
    }

    private fun setLibrary(repository: ContentRepository) {
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = repository,
                    favoritesStore = favoritesStore,
                    continueWatchingStore = continueWatchingStore,
                    connectionTester = XtreamConnectionTester { account },
                    onBack = {},
                    onPlay = { lastRequest = it },
                    onOpenDemo = {},
                    onProfileSaved = {},
                    onProfileDeleted = {},
                )
            }
        }
    }

    /** The workspace opens on Hem; the catalog tests need the Live-TV section. */
    private fun openLive() {
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text, substring = substring)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun `live section shows channels from the profile`() {
        setLibrary(repository())
        openLive()

        waitForText("Testkanal Ett")
        compose.onNodeWithText("3 av 3 kanaler").assertExists()
        compose.onNodeWithTag("live_channel_xt_103").assertExists()
    }

    @Test
    fun `search narrows the channel grid`() {
        setLibrary(repository())
        openLive()
        waitForText("Testkanal Ett")

        compose.onNodeWithTag("live_search").requestFocus()
        compose.onNodeWithTag("live_search").performTextInput("Nyhets")

        waitForText("Nyhetskanal")
        compose.onNodeWithTag("live_channel_xt_101").assertDoesNotExist()
        compose.onNodeWithText("1 av 3 kanaler").assertExists()
    }

    @Test
    fun `category filters the channel grid`() {
        setLibrary(repository())
        openLive()
        waitForText("Testkanal Ett")

        // The group list scrolls. Since the section header (12.1) lives above both columns, the
        // third group sits below the fold on a 720 dp pane - just as it does on a 1080p TV - so
        // scroll to it first: the point of the test is that the filter still works, not where the
        // row happens to land.
        compose.onNodeWithTag("live_groups")
            .performScrollToNode(hasTestTag("live_category_Nyheter"))
        compose.onNodeWithTag("live_category_Nyheter").performTouchInput { click() }

        waitForText("Nyhetskanal")
        compose.onNodeWithTag("live_channel_xt_101").assertDoesNotExist()
    }

    @Test
    fun `each tv section names itself in a page header above its content`() {
        setLibrary(repository())
        waitForText("Hem")

        // Twelve point one: the rail is icons only once the content has the focus, so every
        // catalog section has to say which one is open, exactly like Guide and Favorites do.
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Testkanal Ett")
        compose.onNode(hasTestTag("live_header") and hasAnyDescendant(hasText("Live-TV")))
            .assertExists()
        // The header sits above the channel information, not beside or below it.
        assertTrue(
            compose.onNodeWithTag("live_header").getUnclippedBoundsInRoot().top <
                compose.onNodeWithTag("live_info").getUnclippedBoundsInRoot().top,
        )

        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Testfilm Ett")
        compose.onNode(hasTestTag("movie_header") and hasAnyDescendant(hasText("Filmer")))
            .assertExists()

        compose.onNodeWithTag("rail_series").performTouchInput { click() }
        waitForText("Testserie")
        compose.onNode(hasTestTag("series_header") and hasAnyDescendant(hasText("Serier")))
            .assertExists()
    }

    @Test
    fun `movies and series sections load their own content`() {
        setLibrary(repository())
        waitForText("Hem")

        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Testfilm Ett")

        compose.onNodeWithTag("rail_series").performTouchInput { click() }
        waitForText("Testserie")
        compose.onNodeWithTag("series_item_series_900").performTouchInput { click() }

        compose.onNodeWithTag("series_detail").assertExists()
        compose.onNodeWithTag("series_title").assertExists()
    }

    @Test
    fun `favorite can be toggled and used as a filter`() {
        setLibrary(repository())
        openLive()
        waitForText("Testkanal Ett")

        compose.onNodeWithTag("live_fav_xt_101").performTouchInput { click() }
        compose.onNodeWithTag("live_fav_filter").performTouchInput { click() }

        waitForText("1 av 3 kanaler")
        compose.onNodeWithTag("live_channel_xt_101").assertExists()
        compose.onNodeWithTag("live_channel_xt_102").assertDoesNotExist()
        assertTrue(favoritesStore.load("xt").contains("live:xt_101"))
    }

    @Test
    fun `tv guide shows programme listings for the selected channel`() {
        setLibrary(repository())
        waitForText("Hem")

        compose.onNodeWithTag("rail_guide").performTouchInput { click() }
        waitForText("Välj en kanal för att se programtablån från leverantören.", substring = true)
        compose.onNodeWithTag("guide_channel_xt_101").performTouchInput { click() }

        waitForText("Testprogram")
        compose.onNodeWithText("Ett program i tablån.").assertExists()
        compose.onNodeWithText("NU").assertExists()
    }

    @Test
    fun `settings show account details and never the password`() {
        setLibrary(repository())
        waitForText("Hem")

        compose.onNodeWithTag("rail_settings").performTouchInput { click() }

        waitForText("Aktivt konto", substring = true)
        compose.onNodeWithText("http://panel.example:8080").assertExists()
        compose.onNodeWithText("Sparat, krypterat med Android Keystore").assertExists()
        assertTrue(
            compose.onAllNodesWithText("synthetic-pass").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun `the catalog refresh interval is chosen in settings`() {
        setLibrary(repository())
        waitForText("Hem")

        compose.onNodeWithTag("rail_settings").performTouchInput { click() }
        waitForText("Kataloger")
        compose.onNodeWithTag("btn_refresh_interval_168").assertExists()

        compose.onNodeWithTag("btn_refresh_interval_24").performScrollTo()
        compose.onNodeWithTag("btn_refresh_interval_24").performTouchInput { click() }

        compose.runOnIdle {
            val settings = CatalogSettings(ApplicationProvider.getApplicationContext())
            assertEquals(24, settings.refreshIntervalHours)
            assertEquals(24L * 60 * 60 * 1000, settings.refreshIntervalMillis)
        }
        compose.onNodeWithText("efter 24 timmar").assertExists()
    }

    @Test
    fun `the catalog order is chosen in the sort menu and remembered`() {
        setLibrary(repository())
        waitForText("Hem")

        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Testfilm Ett")
        compose.onNodeWithText("Sortering: Standard").assertExists()
        compose.onNodeWithTag("movie_sort").assertExists()

        compose.onNodeWithTag("movie_sort").performTouchInput { click() }
        compose.onNodeWithTag("movie_sort_TITLE_ASC").performTouchInput { click() }

        waitForText("Sortering: A–Ö")
        compose.runOnIdle {
            val settings = CatalogSettings(ApplicationProvider.getApplicationContext())
            assertEquals(ContentSort.TITLE_ASC, settings.movieSort)
            assertEquals(ContentSort.DEFAULT, settings.seriesSort)
            assertEquals(ContentSort.DEFAULT, settings.liveSort)
        }
        // The film stays in the grid after the list is re-ordered.
        compose.onNodeWithTag("movie_item_vod_501").assertExists()
    }

    @Test
    fun `favorites follow the order chosen in the catalogs`() {
        setLibrary(repository())
        waitForText("Hem")

        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Testfilm Ett")
        compose.onNodeWithTag("movie_sort").performTouchInput { click() }
        compose.onNodeWithTag("movie_sort_TITLE_ASC").performTouchInput { click() }
        waitForText("Sortering: A–Ö")

        compose.onNodeWithTag("rail_favorites").performTouchInput { click() }
        // Kanaler keeps the live order; filmer show the order picked in Filmer.
        waitForText("Sortering: Standard")
        compose.onNodeWithTag("favorites_filter_vod").performTouchInput { click() }
        waitForText("Sortering: A–Ö")

        // Changing it here is the same setting, so Filmer follows too.
        compose.onNodeWithTag("favorites_sort").performTouchInput { click() }
        compose.onNodeWithTag("favorites_sort_RATING").performTouchInput { click() }
        waitForText("Sortering: Betyg")
        compose.runOnIdle {
            val settings = CatalogSettings(ApplicationProvider.getApplicationContext())
            assertEquals(ContentSort.RATING, settings.movieSort)
        }
    }

    @Test
    fun `hämta nu downloads the catalogs again on demand`() {
        val repository = repository().apply { fetchedAt = 1_700_000_000_000 }
        setLibrary(repository)

        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Testfilm Ett")
        assertEquals(1, repository.movieCalls)
        compose.onNodeWithTag("btn_refresh_catalog").assertExists()

        compose.onNodeWithTag("btn_refresh_catalog").performTouchInput { click() }

        compose.waitUntil(timeoutMillis = 10_000) { repository.movieCalls == 2 }
    }

    @Test
    fun `failed section shows an error and retry loads the data`() {
        setLibrary(repository(failFirstLiveCall = true))
        openLive()

        waitForText("Kunde inte hämta Live-TV")
        compose.onNodeWithText("Servern svarade HTTP 500.").assertExists()

        compose.onNodeWithTag("btn_retry").performTouchInput { click() }

        waitForText("Testkanal Ett")
    }

    @Test
    fun `a catalog is only read when its section is opened`() {
        val repository = repository()
        setLibrary(repository)

        compose.waitUntil(timeoutMillis = 10_000) { repository.liveCalls == 1 }
        compose.waitForIdle()
        assertEquals("Filmer must not be read on start", 0, repository.movieCalls)

        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Testfilm Ett")
        assertEquals(1, repository.movieCalls)
    }

    @Test
    fun `filtering a movie catalog updates the grid and the count`() {
        setLibrary(repository())
        waitForText("Hem")
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Testfilm Ett")

        compose.onNodeWithTag("field_search").requestFocus()
        compose.onNodeWithTag("field_search").performTextInput("finns inte")

        waitForText("0 av 1")
        compose.onNodeWithTag("movie_item_vod_501").assertDoesNotExist()
        compose.onNodeWithText("Inga träffar").assertExists()
    }

    @Test
    fun `the category rail can be filtered`() {
        setLibrary(repository())
        openLive()
        waitForText("Testkanal Ett")
        compose.onNodeWithTag("live_category_Sport").assertExists()

        compose.onNodeWithTag("live_category_filter").requestFocus()
        compose.onNodeWithTag("live_category_filter").performTextInput("Nyh")

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag("live_category_Sport").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("live_category_Nyheter").assertExists()
    }

    @Test
    fun `typing a letter opens the search with that letter`() {
        setLibrary(repository())
        waitForText("Hem")

        compose.onNodeWithTag("rail_home").requestFocus()
        compose.onNodeWithTag("rail_home").performKeyInput { pressKey(Key.K) }

        waitForText("Sök i hela utbudet")
        compose.onNodeWithTag("search_pane").assertExists()
        // The key's character as the remote sends it; the search is case-insensitive.
        compose.onNodeWithTag("search_field").assertTextContains("k")
    }

    @Test
    fun `channel keys zap in the live list without opening the info panel`() {
        setLibrary(repository())
        openLive()
        waitForText("Testkanal Ett")

        compose.onNodeWithTag("live_channel_xt_101").requestFocus()
        compose.onNodeWithTag("live_channel_xt_101").performKeyInput { pressKey(Key.ChannelDown) }

        compose.runOnIdle {
            assertEquals("Testkanal Två", checkNotNull(lastRequest?.request).title)
        }

        // Channel up goes back again, from whatever channel is playing.
        compose.onNodeWithTag("live_channel_xt_101").performKeyInput { pressKey(Key.ChannelUp) }
        compose.runOnIdle {
            assertEquals("Testkanal Ett", checkNotNull(lastRequest?.request).title)
        }
    }

    @Test
    fun `dpad center on a channel starts playback with the right request`() {
        setLibrary(repository())
        openLive()
        waitForText("Testkanal Ett")

        compose.onNodeWithTag("live_channel_xt_101").requestFocus()
        compose.onNodeWithTag("live_channel_xt_101").performKeyInput { pressKey(Key.DirectionCenter) }

        compose.runOnIdle {
            val request = checkNotNull(lastRequest?.request)
            assertEquals("Testkanal Ett", request.title)
            assertTrue(request.sources.first().url.endsWith("/101.m3u8"))
            assertEquals("application/x-mpegURL", request.sources.first().mimeType)
        }
    }

    @Test
    fun `continue watching can be switched off and on for the profile`() {
        continueWatchingStore.record(
            "xt",
            ContinueWatchingEntry(
                key = "vod:vod_501",
                title = "Testfilm Ett",
                positionMs = 600_000,
                durationMs = 3_600_000,
            ),
        )
        setLibrary(repository())
        waitForText("Hem")

        compose.onNodeWithTag("rail_home").performTouchInput { click() }
        waitForText("Fortsätt titta")
        compose.onNodeWithText("Testfilm Ett").assertExists()

        compose.onNodeWithTag("rail_settings").performTouchInput { click() }
        waitForText("Visa Fortsätt titta på startsidan")
        compose.onNodeWithTag("btn_show_continue_off").performScrollTo()
        compose.onNodeWithTag("btn_show_continue_off").performTouchInput { click() }
        compose.runOnIdle {
            assertFalse(
                CatalogSettings(ApplicationProvider.getApplicationContext())
                    .showContinueWatching("xt"),
            )
        }

        compose.onNodeWithTag("rail_home").performTouchInput { click() }
        waitForText("Inget att visa ännu")
        assertTrue(
            "the hidden row must not be drawn",
            compose.onAllNodesWithText("Fortsätt titta").fetchSemanticsNodes().isEmpty(),
        )

        compose.onNodeWithTag("rail_settings").performTouchInput { click() }
        waitForText("Visa Fortsätt titta på startsidan")
        compose.onNodeWithTag("btn_show_continue_on").performScrollTo()
        compose.onNodeWithTag("btn_show_continue_on").performTouchInput { click() }
        compose.runOnIdle {
            assertTrue(
                CatalogSettings(ApplicationProvider.getApplicationContext())
                    .showContinueWatching("xt"),
            )
        }

        compose.onNodeWithTag("rail_home").performTouchInput { click() }
        waitForText("Fortsätt titta")
        compose.onNodeWithText("Testfilm Ett").assertExists()
    }

    @Test
    fun `the clear button works while the home row is hidden`() {
        continueWatchingStore.record(
            "xt",
            ContinueWatchingEntry(
                key = "vod:vod_501",
                title = "Testfilm Ett",
                positionMs = 600_000,
                durationMs = 3_600_000,
            ),
        )
        CatalogSettings(ApplicationProvider.getApplicationContext())
            .setShowContinueWatching("xt", false)
        setLibrary(repository())
        waitForText("Hem")

        compose.onNodeWithTag("rail_settings").performTouchInput { click() }
        waitForText("Visa Fortsätt titta på startsidan")
        compose.onNodeWithTag("btn_clear_continue").performScrollTo()
        compose.onNodeWithTag("btn_clear_continue").performTouchInput { click() }

        compose.runOnIdle {
            assertTrue(
                "the explicit clear action must still empty the history",
                continueWatchingStore.resumable("xt").isEmpty(),
            )
            assertFalse(
                "clearing the history must not change the visibility choice",
                CatalogSettings(ApplicationProvider.getApplicationContext())
                    .showContinueWatching("xt"),
            )
        }
    }

    @Test
    fun `profile edit dialog is reachable from settings`() {
        setLibrary(repository())
        waitForText("Hem")

        compose.onNodeWithTag("rail_settings").performTouchInput { click() }
        compose.onNodeWithTag("btn_edit_profile").performTouchInput { click() }

        compose.onNodeWithTag("field_xtream_server").assertExists()
        compose.onNodeWithText("Redigera Xtream-profil").assertExists()
    }
}
