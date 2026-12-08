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
import androidx.compose.ui.test.performTextInput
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
import org.junit.Assert.assertFalse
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

    private fun focused(tag: String): Boolean =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().any { node ->
            node.config.getOrNull(SemanticsProperties.Focused) == true
        }

    private fun waitForFocus(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) { focused(tag) }
    }

    private fun scrollGroupsTo(tag: String) {
        compose.onNodeWithTag("live_groups").performScrollToNode(hasTestTag(tag))
    }

    private fun scrollCategoriesTo(tag: String) {
        compose.onNodeWithTag("category_groups").performScrollToNode(hasTestTag(tag))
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

    // ---- focus after a star (12.8.1) -------------------------------------------------------

    @Test
    fun `saving live groups in a row keeps the focus on the next unsaved one`() {
        openLibrary()
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Kanal Ett")

        scrollGroupsTo("live_group_star_MTI MALTA")
        compose.onNodeWithTag("live_group_star_MTI MALTA").requestFocus()
        compose.onNodeWithTag("live_group_star_MTI MALTA").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()

        assertEquals(setOf("group:live|MTI MALTA"), favoritesStore.load("xt"))
        // The saved group moved to the top, and the focus did not follow it there...
        assertFalse("the saved star must hand the focus on", focused("live_group_star_MTI MALTA"))
        // ...it is on the next group of the provider's own order.
        waitForFocus("live_group_star_SWEDEN SPORT")
        scrollGroupsTo("live_category_MTI MALTA")
        assertTrue(
            "the saved group must still lead the rail",
            topOf("live_category_MTI MALTA") < topOf("live_category_SWEDEN SPORT"),
        )

        // OK again, without touching the D-pad, saves the next group and steps on once more.
        compose.onNodeWithTag("live_group_star_SWEDEN SPORT").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()

        assertEquals(
            setOf("group:live|MTI MALTA", "group:live|SWEDEN SPORT"),
            favoritesStore.load("xt"),
        )
        waitForFocus("live_group_star_UK")
        // Two saved groups keep the provider order between them: MTI MALTA, SWEDEN SPORT, UK.
        scrollGroupsTo("live_category_MTI MALTA")
        assertTrue(
            "the saved half keeps the provider order",
            topOf("live_category_MTI MALTA") < topOf("live_category_SWEDEN SPORT"),
        )
        assertTrue(topOf("live_category_SWEDEN SPORT") < topOf("live_category_UK"))

        // The last group of the rail has no successor left, so its star keeps the focus.
        compose.onNodeWithTag("live_group_star_UK").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()

        assertEquals(3, favoritesStore.load("xt").size)
        waitForFocus("live_group_star_UK")
        scrollGroupsTo("live_category_MTI MALTA")
        assertTrue(
            "with every group saved the provider order is the only order left",
            topOf("live_category_MTI MALTA") < topOf("live_category_UK"),
        )
    }

    @Test
    fun `the last group keeps the focus and OK again takes the star back`() {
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
        // UK is the end of the provider order: nothing to step on to.
        waitForFocus("live_group_star_UK")
        scrollGroupsTo("live_category_UK")
        assertTrue(topOf("live_category_UK") < topOf("live_category_MTI MALTA"))

        // Taking a star back is an undo, so the focus stays on the same group.
        compose.onNodeWithTag("live_group_star_UK").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()

        assertTrue("the pill should toggle the group off", favoritesStore.load("xt").isEmpty())
        waitForFocus("live_group_star_UK")
        scrollGroupsTo("live_category_MTI MALTA")
        assertTrue(topOf("live_category_MTI MALTA") < topOf("live_category_UK"))
    }

    @Test
    fun `an already saved group is skipped when the focus moves on`() {
        favoritesStore.toggle("xt", FavoriteKind.GROUP, "live|SWEDEN SPORT")
        openLibrary()
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Kanal Ett")

        scrollGroupsTo("live_group_star_MTI MALTA")
        compose.onNodeWithTag("live_group_star_MTI MALTA").requestFocus()
        compose.onNodeWithTag("live_group_star_MTI MALTA").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()

        assertEquals(
            setOf("group:live|MTI MALTA", "group:live|SWEDEN SPORT"),
            favoritesStore.load("xt"),
        )
        // SWEDEN SPORT already has a star, so the focus goes past it to UK.
        waitForFocus("live_group_star_UK")
    }

    @Test
    fun `the group filter decides which group follows`() {
        openLibrary()
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Kanal Ett")

        // "T" keeps MTI MALTA and SWEDEN SPORT; UK is not in the rail any more.
        compose.onNodeWithTag("live_category_filter").requestFocus()
        compose.onNodeWithTag("live_category_filter").performTextInput("T")
        compose.waitForIdle()
        compose.onNodeWithTag("live_group_star_UK").assertDoesNotExist()

        scrollGroupsTo("live_group_star_MTI MALTA")
        compose.onNodeWithTag("live_group_star_MTI MALTA").requestFocus()
        compose.onNodeWithTag("live_group_star_MTI MALTA").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()

        assertEquals(setOf("group:live|MTI MALTA"), favoritesStore.load("xt"))
        waitForFocus("live_group_star_SWEDEN SPORT")
        scrollGroupsTo("live_category_MTI MALTA")
        assertTrue(topOf("live_category_MTI MALTA") < topOf("live_category_SWEDEN SPORT"))
    }

    @Test
    fun `a movie group star moves the focus on inside the movies only`() {
        openLibrary()
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Film Ett")

        // Provider order: KOMEDI, ACTION, DRAMA. Saving the middle one proves both halves move:
        // ACTION leads the rail and the focus steps on to DRAMA.
        compose.onNodeWithTag("category_group_star_ACTION").requestFocus()
        compose.onNodeWithTag("category_group_star_ACTION").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()

        assertEquals(setOf("group:vod|ACTION"), favoritesStore.load("xt"))
        waitForFocus("category_group_star_DRAMA")
        scrollCategoriesTo("category_ACTION")
        assertTrue("the saved movie group must lead the rail", topOf("category_ACTION") < topOf("category_KOMEDI"))

        compose.onNodeWithTag("category_group_star_DRAMA").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()

        assertEquals(setOf("group:vod|ACTION", "group:vod|DRAMA"), favoritesStore.load("xt"))
        // DRAMA is the last movie group, so its star keeps the focus.
        waitForFocus("category_group_star_DRAMA")
        scrollCategoriesTo("category_ACTION")
        assertTrue(topOf("category_ACTION") < topOf("category_DRAMA"))
        assertTrue(topOf("category_DRAMA") < topOf("category_KOMEDI"))
    }

    @Test
    fun `a series group star moves the focus on inside the series only`() {
        openLibrary()
        compose.onNodeWithTag("rail_series").performTouchInput { click() }
        waitForText("Serie Ett")

        // Provider order: DOKUMENTÄR, DRAMA, KOMEDI. Saving the middle one proves both halves
        // move: DRAMA leads the rail and the focus steps on to KOMEDI.
        compose.onNodeWithTag("category_group_star_DRAMA").requestFocus()
        compose.onNodeWithTag("category_group_star_DRAMA").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()

        assertEquals(setOf("group:series|DRAMA"), favoritesStore.load("xt"))
        waitForFocus("category_group_star_KOMEDI")
        scrollCategoriesTo("category_DRAMA")
        assertTrue(
            "the saved series group must lead the rail",
            topOf("category_DRAMA") < topOf("category_DOKUMENTÄR"),
        )

        compose.onNodeWithTag("category_group_star_KOMEDI").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        compose.waitForIdle()

        assertEquals(
            setOf("group:series|DRAMA", "group:series|KOMEDI"),
            favoritesStore.load("xt"),
        )
        // KOMEDI is the last series group, so its star keeps the focus.
        waitForFocus("category_group_star_KOMEDI")
        scrollCategoriesTo("category_DRAMA")
        assertTrue(topOf("category_DRAMA") < topOf("category_KOMEDI"))
        assertTrue(topOf("category_KOMEDI") < topOf("category_DOKUMENTÄR"))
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
