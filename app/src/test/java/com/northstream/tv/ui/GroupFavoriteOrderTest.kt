package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoriteKind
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

/**
 * Group stars on the television: a saved group moves to the top of its own rail, the group that is
 * selected stays selected, and the remote keeps its focus on the star it just pressed.
 *
 * The provider orders below are deliberately not alphabetical, so an accidental `sortedBy` on the
 * rail would be visible as a failure rather than look plausible.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class GroupFavoriteOrderTest {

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

    private val channels = listOf(
        Channel(
            id = "xt_101",
            name = "Kanal Ett",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
            groupTitle = "MTI MALTA",
            sourceId = "xt",
            providerId = "101",
        ),
        Channel(
            id = "xt_102",
            name = "Kanal Två",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/102.m3u8",
            groupTitle = "SWEDEN SPORT",
            sourceId = "xt",
            providerId = "102",
        ),
        Channel(
            id = "xt_103",
            name = "Kanal Tre",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/103.m3u8",
            groupTitle = "UK",
            sourceId = "xt",
            providerId = "103",
        ),
    )

    private val movies = listOf(
        Movie(id = "vod_501", name = "Film Ett", streamUrl = "u1", groupTitle = "KOMEDI"),
        Movie(id = "vod_502", name = "Film Två", streamUrl = "u2", groupTitle = "ACTION"),
        Movie(id = "vod_503", name = "Film Tre", streamUrl = "u3", groupTitle = "DRAMA"),
    )

    private val series = listOf(
        SeriesSummary(id = "series_900", providerId = "900", name = "Serie Ett", groupTitle = "DOKUMENTÄR"),
        SeriesSummary(id = "series_901", providerId = "901", name = "Serie Två", groupTitle = "DRAMA"),
        SeriesSummary(id = "series_902", providerId = "902", name = "Serie Tre", groupTitle = "KOMEDI"),
    )

    private class FakeRepository(
        private val channels: List<Channel>,
        private val movies: List<Movie>,
        private val series: List<SeriesSummary>,
    ) : ContentRepository {
        override suspend fun live(source: PlaylistSource) = Playlist(
            sourceId = source.id,
            categories = channels.map { Category(it.groupTitle, it.groupTitle) }.distinct(),
            channels = channels,
        )

        override suspend fun movies(source: PlaylistSource) = Catalog(
            categories = movies.map { Category(it.groupTitle, it.groupTitle, StreamKind.MOVIE) }.distinct(),
            items = movies,
        )

        override suspend fun series(source: PlaylistSource) = Catalog(
            categories = series.map { Category(it.groupTitle, it.groupTitle, StreamKind.SERIES) }.distinct(),
            items = series,
        )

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

    private fun openLibrary() {
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = FakeRepository(channels, movies, series),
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
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForFocus(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Focused) == true
            }
        }
    }

    private fun scrollGroupsTo(tag: String) {
        compose.onNodeWithTag("live_groups").performScrollToNode(hasTestTag(tag))
    }

    private fun topOf(tag: String): Float = compose.onNodeWithTag(tag).getBoundsInRoot().top.value

    @Test
    fun `starring a live group puts it first without changing the selection`() {
        openLibrary()
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Kanal Ett")

        scrollGroupsTo("live_group_star_UK")
        compose.onNodeWithTag("live_group_star_UK").performTouchInput { click() }
        compose.waitForIdle()

        assertEquals(setOf("group:live|UK"), favoritesStore.load("xt"))
        scrollGroupsTo("live_category_UK")
        assertTrue("the starred group must be first", topOf("live_category_UK") < topOf("live_category_MTI MALTA"))
        assertTrue("the provider order of the rest must stay", topOf("live_category_MTI MALTA") < topOf("live_category_SWEDEN SPORT"))

        // Starring is not selecting: every channel is still in the grid.
        compose.onNodeWithTag("live_channel_xt_101").assertExists()
        compose.onNodeWithTag("live_channel_xt_103").assertExists()
    }

    @Test
    fun `the remote keeps the focus on the star when its group moves up`() {
        openLibrary()
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Kanal Ett")

        scrollGroupsTo("live_group_star_UK")
        compose.onNodeWithTag("live_group_star_UK").requestFocus()
        compose.onNodeWithTag("live_group_star_UK").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()

        assertTrue(favoritesStore.isFavorite("xt", "group:live|UK"))
        // The same star is still the focus owner after the row was moved to the top.
        waitForFocus("live_group_star_UK")
        scrollGroupsTo("live_category_UK")
        assertTrue(topOf("live_category_UK") < topOf("live_category_MTI MALTA"))

        // OK on the same star removes it again, and the focus does not leave the rail.
        compose.onNodeWithTag("live_group_star_UK").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()
        assertTrue(favoritesStore.load("xt").isEmpty())
        waitForFocus("live_group_star_UK")
        scrollGroupsTo("live_category_MTI MALTA")
        assertTrue(topOf("live_category_MTI MALTA") < topOf("live_category_UK"))
    }

    @Test
    fun `a movie group is ordered for movies only`() {
        openLibrary()
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Film Ett")

        compose.onNodeWithTag("category_group_star_DRAMA").performTouchInput { click() }
        compose.waitForIdle()

        assertEquals(setOf("group:vod|DRAMA"), favoritesStore.load("xt"))
        assertTrue(topOf("category_DRAMA") < topOf("category_KOMEDI"))
        assertTrue(topOf("category_KOMEDI") < topOf("category_ACTION"))
    }

    @Test
    fun `a series group is ordered for series only`() {
        openLibrary()
        compose.onNodeWithTag("rail_series").performTouchInput { click() }
        waitForText("Serie Ett")

        compose.onNodeWithTag("category_group_star_KOMEDI").performTouchInput { click() }
        compose.waitForIdle()

        assertEquals(setOf("group:series|KOMEDI"), favoritesStore.load("xt"))
        assertTrue(topOf("category_KOMEDI") < topOf("category_DOKUMENTÄR"))
        assertTrue(topOf("category_DOKUMENTÄR") < topOf("category_DRAMA"))
    }

    @Test
    fun `a live star never reorders the movie rail`() {
        favoritesStore.toggle("xt", FavoriteKind.GROUP, "live|UK")
        openLibrary()
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Film Ett")

        // Provider order, not alphabetical: KOMEDI, ACTION, DRAMA.
        assertTrue(topOf("category_KOMEDI") < topOf("category_ACTION"))
        assertTrue(topOf("category_ACTION") < topOf("category_DRAMA"))
        assertEquals(setOf("group:live|UK"), favoritesStore.load("xt"))
    }

    @Test
    fun `a missing group is simply absent and the rail still works`() {
        favoritesStore.toggle("xt", FavoriteKind.GROUP, "vod|Saknad")
        openLibrary()
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Film Ett")

        assertEquals(setOf("group:vod|Saknad"), favoritesStore.load("xt"))
        assertTrue(topOf("category_KOMEDI") < topOf("category_ACTION"))
        compose.onNodeWithTag("category_group_star_KOMEDI").performTouchInput { click() }
        compose.waitForIdle()
        assertTrue(favoritesStore.isFavorite("xt", "group:vod|KOMEDI"))
    }
}
