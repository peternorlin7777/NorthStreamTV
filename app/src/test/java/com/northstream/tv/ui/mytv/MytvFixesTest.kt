package com.northstream.tv.ui.mytv

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.local.FavoriteKind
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
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for the fixes from the fresh-eyes review (pass 1):
 * a saved live group opens Live-TV, the cover in a "Fortsätt titta" row plays, the TMDB switches
 * survive a tab change and the bounded top list keeps its rules.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class MytvFixesTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private val source = PlaylistSource(
        id = "xt_fixes",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val channel = Channel(
        id = "xt_101",
        name = "Testkanal Ett",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
        groupTitle = "Sport",
        sourceId = "xt_fixes",
    )

    private val movies = listOf(
        Movie(
            id = "vod_1",
            name = "Alfa Film",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mp4",
            groupTitle = "Action",
            rating = "5.0",
        ),
        Movie(
            id = "vod_2",
            name = "Beta Film",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/2.mp4",
            groupTitle = "Action",
            rating = "9.0",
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

    private val detail = SeriesDetail(id = "series_900", name = "Testserie", seasons = emptyList())

    private class FakeRepository(
        private val channels: List<Channel>,
        private val movies: List<Movie>,
        private val series: List<SeriesSummary>,
        private val detail: SeriesDetail,
    ) : ContentRepository {

        override suspend fun live(source: PlaylistSource) = Playlist(
            sourceId = source.id,
            categories = listOf(Category("c1", "Sport")),
            channels = channels,
        )

        override suspend fun movies(source: PlaylistSource) = Catalog(
            listOf(Category("m1", "Action", StreamKind.MOVIE)),
            movies,
        )

        override suspend fun series(source: PlaylistSource) = Catalog(
            listOf(Category("s1", "Drama", StreamKind.SERIES)),
            series,
        )

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = detail

        override suspend fun epg(
            source: PlaylistSource,
            channel: Channel,
            limit: Int,
        ): List<EpgEntry> = emptyList()

        override suspend fun account(source: PlaylistSource) = XtreamAccount(
            username = "testuser",
            status = "Active",
            isActive = true,
            maxConnections = 2,
            activeConnections = 0,
            allowedOutputFormats = listOf("m3u8"),
        )
    }

    @Before
    fun setUp() {
        listOf(
            "northstream_sources",
            "northstream_favorites",
            "northstream_playback",
            "northstream_catalogs",
            "northstream_mytv_sources",
            "northstream_mytv_search",
        ).forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private fun startRoot(container: AppContainer) {
        compose.setContent {
            NorthStreamMobileTheme {
                MytvRoot(
                    source = source,
                    repository = FakeRepository(listOf(channel), movies, series, detail),
                    container = container,
                    sources = listOf(source),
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
        }
        compose.waitForIdle()
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    // --- fix 1: a saved live group opens Live-TV -------------------------------------------------

    @Test
    fun `a saved live group opens the Live tab and not the movie catalog`() {
        val container = AppContainer(context, cipher)
        container.favoritesStore.toggle(source.id, "group:live|Sport")

        startRoot(container)
        waitForTag("mytv_tab_favorites")
        compose.onNodeWithTag("mytv_tab_favorites").performClick()
        waitForTag("mytv_fav_group_Sport")

        compose.onNodeWithTag("mytv_fav_group_Sport").performClick()
        waitForTag("mytv_live")

        compose.onNodeWithTag("mytv_live").assertExists()
        assertTrue(
            "the movie catalog must not be opened by a Live group",
            compose.onAllNodesWithTag("mytv_movies_root").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun `the group rule sends live groups to Live and library groups to their own tab`() {
        assertEquals(MytvGroupTarget.Live, mytvGroupTarget(FavoriteKind.CHANNEL, "Sport"))
        assertEquals(
            MytvGroupTarget.Library(MytvLibraryKind.MOVIE, "Action"),
            mytvGroupTarget(FavoriteKind.MOVIE, "Action"),
        )
        assertEquals(
            MytvGroupTarget.Library(MytvLibraryKind.SERIES, "Drama"),
            mytvGroupTarget(FavoriteKind.SERIES, "Drama"),
        )
    }

    // --- fix 2: the cover in a continue-watching row plays --------------------------------------

    @Test
    fun `tapping the cover in the continue watching row plays the movie`() {
        val movie = movies.first()
        val entry = ContinueWatchingEntry(
            key = "vod:${movie.id}",
            title = movie.name,
            positionMs = 600_000,
            durationMs = 3_600_000,
        )
        val resumes = resolveMytvResumes(
            entries = listOf(entry),
            channels = emptyList(),
            movies = listOf(movie),
            series = emptyList(),
        )
        var played: Movie? = null
        compose.setContent {
            NorthStreamMobileTheme {
                MytvContinueScreen(
                    resumes = resumes,
                    onPlayChannel = {},
                    onPlayMovie = { played = it },
                    onOpenSeries = { _, _ -> },
                    onOpenSearch = {},
                )
            }
        }
        compose.waitForIdle()

        val rowTag = "mytv_resume_${entry.key}"
        // Touch the top-left of the row, where the 160 dp cover sits. Before the fix, the cover was
        // its own clickable card with an empty click handler and swallowed this tap.
        compose.onNodeWithTag(rowTag).performTouchInput { click(Offset(40f, 30f)) }
        compose.waitForIdle()

        assertEquals("the cover tap must play the saved movie", movie, played)
    }

    // --- fix 9: the TMDB switches stay as chosen after a tab change ------------------------------

    @Test
    fun `the TMDB switch stays off after leaving and returning to Home`() {
        val container = AppContainer(context, cipher)
        startRoot(container)
        waitForTag("mytv_tmdb_movies")
        waitForText("Alfa Film")
        waitForText("Beta Film")

        // TMDB on: highest rating first, so Beta Film leads.
        compose.waitUntil(timeoutMillis = 10_000) {
            val beta = compose.onAllNodesWithText("Beta Film").fetchSemanticsNodes().firstOrNull()
            val alfa = compose.onAllNodesWithText("Alfa Film").fetchSemanticsNodes().firstOrNull()
            beta != null && alfa != null && beta.boundsInRoot.left < alfa.boundsInRoot.left
        }

        // TMDB off: provider order, so Alfa Film leads.
        compose.onNodeWithTag("mytv_tmdb_movies").performClick()
        waitForIdleUntilOrder(leading = "Alfa Film", trailing = "Beta Film")

        // Leave Home and come back: the switch must still be off.
        compose.onNodeWithTag("mytv_tab_live").performClick()
        waitForTag("mytv_live")
        compose.onNodeWithTag("mytv_tab_home").performClick()
        waitForTag("mytv_tmdb_movies")
        waitForText("Alfa Film")
        waitForText("Beta Film")
        waitForIdleUntilOrder(leading = "Alfa Film", trailing = "Beta Film")
    }

    private fun waitForIdleUntilOrder(leading: String, trailing: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            val first = compose.onAllNodesWithText(leading).fetchSemanticsNodes().firstOrNull()
            val second = compose.onAllNodesWithText(trailing).fetchSemanticsNodes().firstOrNull()
            first != null && second != null && first.boundsInRoot.left < second.boundsInRoot.left
        }
        compose.waitForIdle()
    }

    // --- pass 3: the shared bounded top list -----------------------------------------------------

    @Test
    fun `the bounded top list ranks highest first, keeps ties in provider order and skips bad values`() {
        val items = listOf(
            "low" to 5.0,
            "top" to 9.0,
            "none" to null,
            "zero" to 0.0,
            "tie" to 9.0,
            "mid" to 7.0,
        )
        assertEquals(
            listOf("top", "tie"),
            mytvTopBounded(items, 2) { it.second }.map { it.first },
        )
        assertEquals(
            listOf("top", "tie", "mid"),
            mytvTopBounded(items, 3) { it.second }.map { it.first },
        )
        assertEquals(emptyList<Pair<String, Double?>>(), mytvTopBounded(items, 0) { it.second })
        assertEquals(
            emptyList<Pair<String, Double?>>(),
            mytvTopBounded(emptyList<Pair<String, Double?>>(), 5) { it.second },
        )
    }
}
