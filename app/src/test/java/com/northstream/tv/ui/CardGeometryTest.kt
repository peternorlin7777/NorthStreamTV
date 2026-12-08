package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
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
import com.northstream.tv.ui.library.favoritesCardWidth
import com.northstream.tv.ui.library.favoritesGridMinSize
import com.northstream.tv.ui.theme.CardSize
import com.northstream.tv.ui.theme.NorthStreamTheme
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The card geometry of Hem, Favoriter, Filmer and Serier.
 *
 * The numbers here are the contract, not a screenshot: a poster card is 164 dp around 156 dp of
 * 2:3 artwork and a wide card is 240 dp around 228 dp of 16:9 artwork, on every surface. The
 * favourites grid is checked separately because it is the one place where a cell, a group row and
 * two card shapes meet.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class CardGeometryTest {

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

    private val channels = (1..6).map { index ->
        Channel(
            id = "xt_10$index",
            name = "Kanal $index",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/10$index.m3u8",
            groupTitle = "Sport",
            sourceId = "xt",
            providerId = "10$index",
        )
    }

    private val movies = (1..8).map { index ->
        Movie(
            id = "vod_50$index",
            name = "Film $index",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/50$index.mp4",
            groupTitle = "Action",
            addedAtSeconds = 1_700_000_000L + index,
        )
    }

    private val series = listOf(
        SeriesSummary(
            id = "series_900",
            providerId = "900",
            name = "Testserie",
            groupTitle = "Drama",
        ),
    )

    private class FakeRepository(
        private val channels: List<Channel>,
        private val movies: List<Movie>,
        private val series: List<SeriesSummary>,
    ) : ContentRepository {
        override suspend fun live(source: PlaylistSource) = Playlist(
            sourceId = source.id,
            categories = listOf(Category("sport", "Sport")),
            channels = channels,
        )

        override suspend fun movies(source: PlaylistSource) = Catalog(
            categories = listOf(Category("action", "Action", StreamKind.MOVIE)),
            items = movies,
        )

        override suspend fun series(source: PlaylistSource) = Catalog(
            categories = listOf(Category("drama", "Drama", StreamKind.SERIES)),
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

    private fun setLibrary() {
        val repository = FakeRepository(channels, movies, series)
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = repository,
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

    /**
     * Waits for a text on the test thread, idling Compose between attempts. The home rows are built
     * off the UI thread, so `waitUntil` alone can sit in front of a frame that never composes.
     */
    private fun waitForText(text: String) {
        val deadline = System.currentTimeMillis() + 10_000
        while (compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()) {
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("the text \"$text\" did not appear within 10s")
            }
            compose.waitForIdle()
            Thread.sleep(10)
        }
    }

    private fun waitForTag(tag: String) {
        val deadline = System.currentTimeMillis() + 10_000
        while (compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()) {
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("the tag \"$tag\" did not appear within 10s")
            }
            compose.waitForIdle()
            Thread.sleep(10)
        }
    }

    private fun openChip(prefix: String) {
        compose.onNodeWithTag("favorites_filter_$prefix").performTouchInput { click() }
        compose.waitForIdle()
    }

    /** Distinct left edges of the composed cards, which is the number of columns they fill. */
    private fun columnsOf(tags: List<String>): Int {
        val lefts = tags.mapNotNull { tag ->
            runCatching { compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().left.value }
                .getOrNull()
        }.sorted()
        // A focused card lifts by a scale, which offsets its reported bounds by ~4 dp. Edges are
        // merged with a tolerance far below the column pitch (190–290 dp at this window), so the
        // focused card still counts as the column it belongs to.
        var columns = 0
        var previous: Float? = null
        for (left in lefts) {
            if (previous == null || left - previous > 6f) columns++
            previous = left
        }
        return columns
    }

    @Test
    fun `a poster card is 164 dp around 156 dp of 2-3 artwork`() {
        favoritesStore.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        setLibrary()
        waitForText("Favoriter")
        openChip("vod")
        waitForTag("favorites_item_vod_vod_501")

        compose.onNodeWithTag("favorites_item_vod_vod_501")
            .assertWidthIsEqualTo(CardSize.poster)

        // 164 - 2 x 4 dp of inset, and 156 x 3/2 dp tall.
        compose.onNodeWithTag("favorites_item_vod_vod_501_artwork", useUnmergedTree = true)
            .assertWidthIsEqualTo(156.dp)
            .assertHeightIsEqualTo(234.dp)
    }

    @Test
    fun `a channel card is 240 dp around 228 dp of 16-9 artwork`() {
        favoritesStore.toggle("xt", FavoriteKind.CHANNEL, "xt_101")
        setLibrary()
        waitForText("Favoriter")
        // Kanaler is the chip the pane opens on.
        waitForTag("favorites_item_live_xt_101")

        compose.onNodeWithTag("favorites_item_live_xt_101")
            .assertWidthIsEqualTo(CardSize.wide)

        // 240 - 2 x 6 dp of inset, and 228 x 9/16 dp tall.
        compose.onNodeWithTag("favorites_item_live_xt_101_artwork", useUnmergedTree = true)
            .assertWidthIsEqualTo(228.dp)
            .assertHeightIsEqualTo(128.25.dp)
    }

    @Test
    fun `posters and channel cards get their own grid arithmetic`() {
        assertEquals(CardSize.wide, favoritesGridMinSize(FavoriteKind.CHANNEL))
        assertEquals(CardSize.poster, favoritesGridMinSize(FavoriteKind.MOVIE))
        assertEquals(CardSize.poster, favoritesGridMinSize(FavoriteKind.SERIES))
        assertEquals(CardSize.poster, favoritesCardWidth(poster = true))
        assertEquals(CardSize.wide, favoritesCardWidth(poster = false))

        channels.forEach { favoritesStore.toggle("xt", FavoriteKind.CHANNEL, it.id) }
        movies.forEach { favoritesStore.toggle("xt", FavoriteKind.MOVIE, it.id) }
        setLibrary()
        waitForText("Favoriter")

        // Pane 1280 - 24 - 88 - 18 = 1150 dp, grid padded by 4 dp on each side and 12 dp between
        // cells: floor((1142 + 12) / (240 + 12)) = 4 channels and
        // floor((1142 + 12) / (164 + 12)) = 6 posters.
        val channelTags = channels.map { "favorites_item_live_${it.id}" }
        waitForTag(channelTags.first())
        assertEquals("the channel grid should be four cells wide", 4, columnsOf(channelTags))

        openChip("vod")
        val movieTags = movies.map { "favorites_item_vod_${it.id}" }
        waitForTag(movieTags.first())
        assertEquals("the poster grid should be six cells wide", 6, columnsOf(movieTags))
    }

    @Test
    fun `a saved group is a wide card in its own row above the posters`() {
        favoritesStore.toggle("xt", "group:vod|Action")
        favoritesStore.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        setLibrary()
        waitForText("Favoriter")
        openChip("vod")
        waitForTag("favorites_group_vod_Action")
        waitForTag("favorites_item_vod_vod_501")

        compose.onNodeWithTag("favorites_group_vod_Action")
            .assertWidthIsEqualTo(CardSize.wide)

        val group = compose.onNodeWithTag("favorites_group_vod_Action")
            .getUnclippedBoundsInRoot()
        val poster = compose.onNodeWithTag("favorites_item_vod_vod_501")
            .getUnclippedBoundsInRoot()
        assertTrue(
            "the group row (top ${group.top}) should sit above the posters (top ${poster.top})",
            group.top < poster.top,
        )
    }

    @Test
    fun `the focus walks from the group row into the posters and back`() {
        favoritesStore.toggle("xt", "group:vod|Action")
        favoritesStore.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        setLibrary()
        waitForText("Favoriter")
        openChip("vod")
        waitForTag("favorites_item_vod_vod_501")

        // The group row owns the first focus when there is one.
        compose.onNodeWithTag("favorites_group_vod_Action").assertIsFocused()

        compose.onNodeWithTag("favorites_group_vod_Action")
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithTag("favorites_item_vod_vod_501").assertIsFocused()

        compose.onNodeWithTag("favorites_item_vod_vod_501")
            .performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNodeWithTag("favorites_group_vod_Action").assertIsFocused()
    }

    @Test
    fun `without saved groups the first poster owns the focus`() {
        favoritesStore.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        setLibrary()
        waitForText("Favoriter")
        openChip("vod")
        waitForTag("favorites_item_vod_vod_501")

        compose.onNodeWithTag("favorites_item_vod_vod_501").assertIsFocused()
    }

    @Test
    fun `existing favourites stay through a chip round trip and never leak to another profile`() {
        favoritesStore.toggle("xt", FavoriteKind.CHANNEL, "xt_101")
        favoritesStore.toggle("xt", FavoriteKind.MOVIE, "vod_501")
        favoritesStore.toggle("xt", FavoriteKind.SERIES, "series_900")
        setLibrary()
        waitForText("Favoriter")
        waitForTag("favorites_item_live_xt_101")

        openChip("vod")
        waitForTag("favorites_item_vod_vod_501")
        openChip("series")
        waitForTag("favorites_item_series_series_900")
        openChip("live")
        waitForTag("favorites_item_live_xt_101")

        // Reading the three chips never rewrites the store, and nothing is written for a profile
        // that was not opened.
        assertEquals(
            setOf("live:xt_101", "vod:vod_501", "series:series_900"),
            favoritesStore.load("xt"),
        )
        assertTrue(favoritesStore.load("other").isEmpty())
    }

    @Test
    fun `hem, filmer and serier all draw the same poster card and artwork`() {
        setLibrary()
        waitForText("Hem")
        compose.onNodeWithTag("rail_home").performTouchInput { click() }
        waitForText("Nya filmer")
        val homeCard = "home_new_movies_item_vod_vod_508"
        waitForTag(homeCard)
        compose.onNodeWithTag(homeCard).assertWidthIsEqualTo(CardSize.poster)
        compose.onNodeWithTag("${homeCard}_artwork", useUnmergedTree = true)
            .assertWidthIsEqualTo(156.dp)
            .assertHeightIsEqualTo(234.dp)

        compose.onNodeWithTag("rail_movies").performTouchInput { click() }
        waitForTag("movie_item_vod_501")
        compose.onNodeWithTag("movie_item_vod_501").assertWidthIsEqualTo(CardSize.poster)
        compose.onNodeWithTag("movie_item_vod_501_artwork", useUnmergedTree = true)
            .assertWidthIsEqualTo(156.dp)
            .assertHeightIsEqualTo(234.dp)

        compose.onNodeWithTag("rail_series").performTouchInput { click() }
        waitForTag("series_item_series_900")
        compose.onNodeWithTag("series_item_series_900").assertWidthIsEqualTo(CardSize.poster)
        compose.onNodeWithTag("series_item_series_900_artwork", useUnmergedTree = true)
            .assertWidthIsEqualTo(156.dp)
            .assertHeightIsEqualTo(234.dp)
    }
}
