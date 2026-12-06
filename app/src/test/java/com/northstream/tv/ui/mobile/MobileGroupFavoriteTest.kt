package com.northstream.tv.ui.mobile

import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.CatalogUiState
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.movieSort
import com.northstream.tv.ui.library.seriesSort
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Group stars on the phone: the star in a group chip toggles the favourite and never selects the
 * group, while a tap on the label still filters the list.
 *
 * The provider orders are intentionally not alphabetical, so a favourite-first sort that also
 * alphabetised the rails would fail these assertions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w400dp-h900dp")
class MobileGroupFavoriteTest {

    @get:Rule
    val compose = createComposeRule()

    private val liveGroups = listOf("MTI MALTA", "SWEDEN SPORT", "UK")
    private val movieGroups = listOf("KOMEDI", "ACTION", "DRAMA")
    private val seriesGroups = listOf("DOKUMENTÄR", "DRAMA", "KOMEDI")

    private val channels = liveGroups.mapIndexed { index, group ->
        Channel(
            id = "xt_${101 + index}",
            name = "Kanal ${index + 1}",
            streamUrl = "http://panel.example/live/$index.m3u8",
            groupTitle = group,
            sourceId = "xt",
        )
    }

    private val movies = movieGroups.mapIndexed { index, group ->
        Movie(
            id = "vod_${501 + index}",
            name = "Film ${index + 1}",
            streamUrl = "http://panel.example/movie/$index.mp4",
            groupTitle = group,
        )
    }

    private val series = seriesGroups.mapIndexed { index, group ->
        SeriesSummary(
            id = "series_${900 + index}",
            providerId = "${900 + index}",
            name = "Serie ${index + 1}",
            groupTitle = group,
        )
    }

    private val liveState = Loadable.Ready(
        CatalogData(
            categories = liveGroups.map { Category(it, it) },
            items = channels,
        ),
    )

    private fun leftOf(tag: String): Float = compose.onNodeWithTag(tag).getBoundsInRoot().left.value

    private fun setLive(
        favorites: Set<String>,
        onToggle: (String) -> Unit = {},
        onUiStateChange: (CatalogUiState) -> Unit = {},
        uiState: CatalogUiState = CatalogUiState(),
    ) {
        compose.setContent {
            NorthStreamTheme {
                MobileLiveScreen(
                    state = liveState,
                    guide = null,
                    favorites = favorites,
                    uiState = uiState,
                    onUiStateChange = onUiStateChange,
                    onToggleFavorite = onToggle,
                    onPlay = {},
                    onRetry = {},
                )
            }
        }
    }

    private fun setMovies(
        favorites: Set<String>,
        onToggle: (String) -> Unit = {},
        onUiStateChange: (CatalogUiState) -> Unit = {},
    ) {
        compose.setContent {
            NorthStreamTheme {
                MobileCatalogScreen(
                    title = "Filmer",
                    state = Loadable.Ready(
                        CatalogData(
                            categories = movieGroups.map { Category(it, it) },
                            items = movies,
                        ),
                    ),
                    emptyMessage = "Tomt",
                    emptyHint = null,
                    favoriteScope = "vod",
                    groupScope = GroupScope.MOVIES,
                    favorites = favorites,
                    onToggleFavorite = onToggle,
                    onRetry = {},
                    itemKey = { it.id },
                    itemTitle = { it.name },
                    itemSubtitle = { null },
                    itemImage = { null },
                    itemGroup = { it.groupTitle },
                    onItemClick = {},
                    uiState = CatalogUiState(),
                    onUiStateChange = onUiStateChange,
                    sort = movieSort(ContentSort.DEFAULT),
                    onSortChange = {},
                    searchHint = "Sök",
                    testTagPrefix = "mobile_movies",
                )
            }
        }
    }

    private fun setSeries(
        favorites: Set<String>,
        onToggle: (String) -> Unit = {},
    ) {
        compose.setContent {
            NorthStreamTheme {
                MobileCatalogScreen(
                    title = "Serier",
                    state = Loadable.Ready(
                        CatalogData(
                            categories = seriesGroups.map { Category(it, it) },
                            items = series,
                        ),
                    ),
                    emptyMessage = "Tomt",
                    emptyHint = null,
                    favoriteScope = "series",
                    groupScope = GroupScope.SERIES,
                    favorites = favorites,
                    onToggleFavorite = onToggle,
                    onRetry = {},
                    itemKey = { it.id },
                    itemTitle = { it.name },
                    itemSubtitle = { null },
                    itemImage = { null },
                    itemGroup = { it.groupTitle },
                    onItemClick = {},
                    uiState = CatalogUiState(),
                    onUiStateChange = {},
                    sort = seriesSort(ContentSort.DEFAULT),
                    onSortChange = {},
                    searchHint = "Sök",
                    testTagPrefix = "mobile_series",
                )
            }
        }
    }

    @Test
    fun `tapping the live star saves the group without selecting it`() {
        val toggled = mutableListOf<String>()
        var state = CatalogUiState()
        setLive(
            favorites = emptySet(),
            onToggle = { toggled += it },
            onUiStateChange = { state = it },
        )

        compose.onNodeWithTag("mobile_live_group_star_UK").performTouchInput { click() }
        compose.waitForIdle()

        assertEquals(listOf("group:live|UK"), toggled)
        assertNull("a star press must not choose the group", state.category)
        assertEquals(false, state.onlyFavorites)
    }

    @Test
    fun `tapping the live label still selects the group`() {
        val toggled = mutableListOf<String>()
        var state = CatalogUiState()
        setLive(
            favorites = emptySet(),
            onToggle = { toggled += it },
            onUiStateChange = { state = it },
        )

        // The channel rows carry their group name too, so the chip is addressed by its own tag.
        compose.onNodeWithTag("mobile_live_group_UK").performTouchInput { click() }
        compose.waitForIdle()

        assertEquals("UK", state.category)
        assertTrue("a label press must not star anything", toggled.isEmpty())
    }

    @Test
    fun `a saved live group is shown before the others`() {
        setLive(favorites = setOf("group:live|UK"))

        assertTrue(
            "the saved group must lead the row",
            leftOf("mobile_live_group_star_UK") < leftOf("mobile_live_group_star_MTI MALTA"),
        )
        assertTrue(
            leftOf("mobile_live_group_star_MTI MALTA") < leftOf("mobile_live_group_star_SWEDEN SPORT"),
        )
    }

    @Test
    fun `a star from another section does not reorder the live chips`() {
        setLive(favorites = setOf("group:vod|UK"))

        assertTrue(leftOf("mobile_live_group_star_MTI MALTA") < leftOf("mobile_live_group_star_SWEDEN SPORT"))
        assertTrue(leftOf("mobile_live_group_star_SWEDEN SPORT") < leftOf("mobile_live_group_star_UK"))
    }

    @Test
    fun `the movie star saves a movie group only`() {
        val toggled = mutableListOf<String>()
        var state = CatalogUiState()
        setMovies(
            favorites = setOf("group:vod|DRAMA"),
            onToggle = { toggled += it },
            onUiStateChange = { state = it },
        )

        // DRAMA leads the row because it is already saved...
        assertTrue(leftOf("mobile_movies_group_star_DRAMA") < leftOf("mobile_movies_group_star_KOMEDI"))
        // ...and the star of another movie group still only toggles that group.
        compose.onNodeWithTag("mobile_movies_group_star_ACTION").performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(listOf("group:vod|ACTION"), toggled)
        assertNull(state.category)
    }

    @Test
    fun `the series star saves a series group only`() {
        val toggled = mutableListOf<String>()
        setSeries(favorites = emptySet(), onToggle = { toggled += it })

        compose.onNodeWithTag("mobile_series_group_star_DRAMA").performTouchInput { click() }
        compose.waitForIdle()

        assertEquals(listOf("group:series|DRAMA"), toggled)
    }

    @Test
    fun `a saved series group leads the series row and live stars cannot reorder it`() {
        setSeries(favorites = setOf("group:series|KOMEDI", "group:live|UK"))

        assertTrue(leftOf("mobile_series_group_star_KOMEDI") < leftOf("mobile_series_group_star_DOKUMENTÄR"))
        assertTrue(leftOf("mobile_series_group_star_DOKUMENTÄR") < leftOf("mobile_series_group_star_DRAMA"))
    }

    @Test
    fun `a saved group that the catalog no longer lists is harmless`() {
        setMovies(favorites = setOf("group:vod|Saknad"), onToggle = {})

        // Provider order is untouched and the remaining chips are still usable.
        assertTrue(leftOf("mobile_movies_group_star_KOMEDI") < leftOf("mobile_movies_group_star_ACTION"))
        compose.onNodeWithTag("mobile_movies_group_star_DRAMA").performTouchInput { click() }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("KOMEDI").fetchSemanticsNodes().isNotEmpty())
    }
}
