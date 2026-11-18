package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoriteKind
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.local.GroupKey
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.StreamKind
import com.northstream.tv.data.model.SourceType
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
 * Whole categories: OK can pin a group in the group list, and every category is listed in
 * Favoriter by itself – opened from there it filters that section to the group.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class GroupFavoritesTest {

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
            name = "Sportkanalen",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
            groupTitle = "Sport VIP",
            sourceId = "xt",
            providerId = "101",
        ),
        Channel(
            id = "xt_102",
            name = "Nyhetskanalen",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/102.m3u8",
            groupTitle = "Nyheter",
            sourceId = "xt",
            providerId = "102",
        ),
    )

    private val movies = listOf(
        Movie(
            id = "vod_501",
            name = "Standupkväll",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
            groupTitle = "4K STAND-UP",
        ),
        Movie(
            id = "vod_502",
            name = "Gangsterfilm",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/502.mp4",
            groupTitle = "4K MAFIA",
        ),
    )

    private val series = listOf(
        SeriesSummary(id = "series_900", providerId = "900", name = "Testserie", groupTitle = "Drama"),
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

    /** Select a group with OK, move one D-pad step to its save pill, then activate it with OK. */
    private fun saveGroupWithRemote(groupTag: String, saveTag: String) {
        compose.onNodeWithTag(groupTag).requestFocus()
        compose.onNodeWithTag(groupTag).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        compose.onNodeWithTag(groupTag).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithTag(saveTag).assertIsFocused()
        compose.onNodeWithTag(saveTag).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        compose.onNodeWithTag(saveTag).assertIsFocused()
    }

    /** Select and save a group through Compose semantics for section-specific coverage. */
    private fun saveGroup(groupTag: String, saveTag: String) {
        compose.onNodeWithTag(groupTag).performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag(saveTag).performTouchInput { click() }
        compose.waitForIdle()
    }

    @Test
    fun `saving a live group with OK stores only that group and marks it`() {
        openLibrary()
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForText("Sportkanalen")

        // No group is selected yet, so there is nothing to save.
        compose.onNodeWithTag("live_group_save").assertDoesNotExist()

        saveGroupWithRemote("live_category_Sport VIP", "live_group_save")

        assertEquals(setOf("group:live|Sport VIP"), favoritesStore.load("xt"))
        // The saved state is visible in the list, so the viewer can see what is already saved.
        compose.onNodeWithTag("live_category_Sport VIP").assertExists()
        compose.onNodeWithText("Ta bort gruppen").assertExists()
        assertTrue(
            compose.onAllNodesWithText("★").fetchSemanticsNodes().isNotEmpty(),
        )

        // The same focused pill now removes it again with OK, without losing focus.
        compose.onNodeWithTag("live_group_save").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        compose.onNodeWithTag("live_group_save").assertIsFocused()
        assertTrue("the pill should toggle the group off", favoritesStore.load("xt").isEmpty())
        assertTrue("the group should no longer be marked", compose.onAllNodesWithText("★").fetchSemanticsNodes().size <= 1)

        // Return to the category row and resave with the remote: both D-pad and OK remain usable.
        compose.onNodeWithTag("live_group_save").performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNodeWithTag("live_category_Sport VIP").assertIsFocused()
        compose.onNodeWithTag("live_group_save").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("live_group_save").assertIsFocused()
        compose.onNodeWithTag("live_group_save").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertTrue(favoritesStore.isFavorite("xt", "group:live|Sport VIP"))
    }

    @Test
    fun `a movie category is saved for movies only and not mixed up with live channels`() {
        openLibrary()
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Standupkväll")

        saveGroup("category_4K STAND-UP", "category_group_save")

        assertEquals(setOf("group:vod|4K STAND-UP"), favoritesStore.load("xt"))
        // Selecting the category itself still only filters the grid.
        compose.onNodeWithTag("category_4K STAND-UP").performTouchInput { click() }
        // The grid is filtered off the UI thread, so the other film disappears a moment later.
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag("movie_item_vod_502").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(setOf("group:vod|4K STAND-UP"), favoritesStore.load("xt"))
        compose.onNodeWithTag("movie_item_vod_501").assertExists()
    }

    @Test
    fun `saved groups are listed in their own category and open that section filtered`() {
        favoritesStore.toggle("xt", FavoriteKind.GROUP, "live|Sport VIP")
        favoritesStore.toggle("xt", FavoriteKind.GROUP, "vod|4K STAND-UP")
        openLibrary()

        compose.onNodeWithTag("rail_favorites").performTouchInput { click() }
        waitForText("Sport VIP")

        // The live group sits first in Kanaler; the movie group does not leak into that category.
        compose.onNodeWithTag("favorites_group_live_Sport VIP").assertExists()
        compose.onNodeWithTag("favorites_group_vod_4K STAND-UP").assertDoesNotExist()
        // The shortcut says how much is behind it and where it belongs.
        compose.onAllNodesWithText("Live-TV · 1 kanal").assertCountEquals(1)

        compose.onNodeWithTag("favorites_filter_vod").performTouchInput { click() }
        compose.onNodeWithTag("favorites_group_vod_4K STAND-UP").assertExists()
        compose.onNodeWithTag("favorites_group_live_Sport VIP").assertDoesNotExist()

        compose.onNodeWithTag("favorites_filter_live").performTouchInput { click() }
        compose.onNodeWithTag("favorites_group_live_Sport VIP").performTouchInput { click() }
        compose.waitForIdle()

        // Live-TV is open with that group selected and focused: nothing outside the group is listed.
        compose.onNodeWithTag("live_pane").assertExists()
        compose.onNodeWithTag("live_channel_xt_101").assertExists()
        compose.onNodeWithTag("live_channel_xt_102").assertDoesNotExist()
        compose.onNodeWithTag("live_category_Sport VIP").assertIsFocused()
        assertTrue(favoritesStore.isFavorite("xt", "group:live|Sport VIP"))
        assertTrue(favoritesStore.isFavorite("xt", "group:vod|4K STAND-UP"))
    }

    @Test
    fun `saving a series group keeps the category rail and selected row reachable by dpad`() {
        openLibrary()
        compose.onNodeWithTag("rail_series").performTouchInput { click() }
        waitForText("Testserie")

        compose.onNodeWithTag("category_Drama").requestFocus()
        compose.onNodeWithTag("category_Drama").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        compose.onNodeWithTag("category_Drama").assertIsFocused()
        compose.onNodeWithTag("category_group_save").performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithTag("category_group_save").assertIsFocused()
        compose.onNodeWithTag("category_group_save").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        compose.onNodeWithTag("category_group_save").assertIsFocused()
        assertTrue(favoritesStore.isFavorite("xt", "group:series|Drama"))
    }

    @Test
    fun `a saved series group is listed under series and opens that catalogue`() {
        favoritesStore.toggle("xt", FavoriteKind.SERIES, "series_900")
        favoritesStore.toggle("xt", FavoriteKind.GROUP, "series|Drama")
        openLibrary()

        compose.onNodeWithTag("rail_favorites").performTouchInput { click() }
        waitForText("Favoriter")

        compose.onNodeWithTag("favorites_filter_series").performTouchInput { click() }
        compose.onNodeWithTag("favorites_group_series_Drama").assertExists()
        compose.onNodeWithTag("favorites_group_series_Drama").performTouchInput { click() }
        compose.waitForIdle()

        // The category rail opens on the saved group itself, highlighted and focused.
        compose.onNodeWithTag("category_Drama").assertExists()
        compose.onNodeWithTag("category_Drama").assertIsFocused()
        compose.onNodeWithTag("series_item_series_900").assertExists()
    }

    @Test
    fun `an unsaved group is not marked and saving it does not touch the catalogue items`() {
        favoritesStore.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        openLibrary()
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Standupkväll")

        assertFalse(favoritesStore.isFavorite("xt", "group:vod|4K STAND-UP"))

        saveGroup("category_4K STAND-UP", "category_group_save")

        assertTrue(favoritesStore.isFavorite("xt", "group:vod|4K STAND-UP"))
        assertTrue("the saved movie must survive saving a group", favoritesStore.isFavorite("xt", "vod:vod_501"))
        assertEquals(2, favoritesStore.count("xt"))
    }

    @Test
    fun `blank group is unavailable and unusual group names survive in storage`() {
        openLibrary()
        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForText("Standupkväll")

        // "Alla" represents no concrete category; no save action should be available there.
        compose.onNodeWithTag("category_all").performTouchInput { click() }
        compose.onNodeWithTag("category_group_save").assertDoesNotExist()

        val special = "Film | Drama & Action / 4K"
        val specialKey = "${FavoriteKind.GROUP.prefix}:vod|$special"
        favoritesStore.toggle("xt", specialKey)
        assertTrue(favoritesStore.isFavorite("xt", specialKey))
        assertEquals("$specialKey", GroupKey.parse(specialKey)?.key)

        // A second save is a toggle, not a duplicate; adding a profile-specific key stays isolated.
        favoritesStore.toggle("xt", specialKey)
        favoritesStore.toggle("other", specialKey)
        assertTrue(favoritesStore.load("xt").isEmpty())
        assertEquals(setOf(specialKey), favoritesStore.load("other"))
    }
}
