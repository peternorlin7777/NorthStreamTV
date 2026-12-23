package com.northstream.tv.ui.mytv

import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.northstream.tv.data.local.FavoriteKind
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.movieSort
import com.northstream.tv.ui.library.seriesSort
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Group favourites in the MYTVOnline+-shaped phone shell.
 *
 * The old shell had a row of group chips with a star; the new shell shows the provider's groups
 * as full-width category rows with a star at the end. The saved keys are the same
 * `group:<scope>|<name>` strings, so the rules stay the same: the star toggles the favourite
 * without opening the group, the label opens the group, saved groups move first (inside their
 * own section only), and saved live groups appear as rows in Favorites › Live-TV.
 *
 * The provider orders are intentionally not alphabetical, so a favourite-first sort that also
 * alphabetised the list would fail these assertions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class MytvFavoriteGroupsTest {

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

    private fun topOf(tag: String): Float = compose.onNodeWithTag(tag).getBoundsInRoot().top.value

    private fun setMovies(
        favorites: Set<String>,
        onToggle: (String) -> Unit = {},
        onSelect: (String?) -> Unit = {},
    ) {
        compose.setContent {
            NorthStreamMobileTheme {
                MytvCatalogScreen(
                    kindTitle = "VOD",
                    state = Loadable.Ready(
                        CatalogData(
                            categories = movieGroups.map { Category(it, it) },
                            items = movies,
                        ),
                    ),
                    favorites = favorites,
                    groupScope = GroupScope.MOVIES,
                    selectedGroup = null,
                    onSelectGroup = onSelect,
                    onToggleFavorite = onToggle,
                    onOpenSearch = {},
                    onRetry = {},
                    itemKey = { it.id },
                    itemTitle = { it.name },
                    itemImage = { null },
                    itemGroup = { it.groupTitle },
                    sort = movieSort(ContentSort.DEFAULT),
                    onSortChange = {},
                    onItemClick = {},
                    emptyMessage = "Tomt",
                    testTagPrefix = "mytv_movies",
                )
            }
        }
    }

    private fun setSeries(
        favorites: Set<String>,
        onToggle: (String) -> Unit = {},
        onSelect: (String?) -> Unit = {},
    ) {
        compose.setContent {
            NorthStreamMobileTheme {
                MytvCatalogScreen(
                    kindTitle = "TV Serier",
                    state = Loadable.Ready(
                        CatalogData(
                            categories = seriesGroups.map { Category(it, it) },
                            items = series,
                        ),
                    ),
                    favorites = favorites,
                    groupScope = GroupScope.SERIES,
                    selectedGroup = null,
                    onSelectGroup = onSelect,
                    onToggleFavorite = onToggle,
                    onOpenSearch = {},
                    onRetry = {},
                    itemKey = { it.id },
                    itemTitle = { it.name },
                    itemImage = { null },
                    itemGroup = { it.groupTitle },
                    sort = seriesSort(ContentSort.DEFAULT),
                    onSortChange = {},
                    onItemClick = {},
                    emptyMessage = "Tomt",
                    testTagPrefix = "mytv_series",
                )
            }
        }
    }

    @Test
    fun `tapping the movie star saves the group without opening it`() {
        val toggled = mutableListOf<String>()
        val selected = mutableListOf<String?>()
        setMovies(
            favorites = emptySet(),
            onToggle = { toggled += it },
            onSelect = { selected += it },
        )

        compose.onNodeWithTag("mytv_movies_group_star_ACTION", useUnmergedTree = true)
            .performClick()
        compose.waitForIdle()

        assertEquals(listOf("group:vod|ACTION"), toggled)
        assertTrue("a star press must not choose the group", selected.isEmpty())
    }

    @Test
    fun `tapping the movie category label opens the group`() {
        val toggled = mutableListOf<String>()
        val selected = mutableListOf<String?>()
        setMovies(
            favorites = emptySet(),
            onToggle = { toggled += it },
            onSelect = { selected += it },
        )

        compose.onNodeWithTag("mytv_movies_group_ACTION").performClick()
        compose.waitForIdle()

        assertEquals(listOf<String?>("ACTION"), selected)
        assertTrue("a label press must not star anything", toggled.isEmpty())
    }

    @Test
    fun `a saved movie group is shown before the others`() {
        setMovies(favorites = setOf("group:vod|DRAMA"))

        assertTrue(
            "the saved group must lead the list",
            topOf("mytv_movies_group_DRAMA") < topOf("mytv_movies_group_KOMEDI"),
        )
        assertTrue(
            "the provider order of the rest must stay",
            topOf("mytv_movies_group_KOMEDI") < topOf("mytv_movies_group_ACTION"),
        )
    }

    @Test
    fun `a star from another section does not reorder the movie groups`() {
        setMovies(favorites = setOf("group:live|ACTION"))

        assertTrue(topOf("mytv_movies_group_KOMEDI") < topOf("mytv_movies_group_ACTION"))
        assertTrue(topOf("mytv_movies_group_ACTION") < topOf("mytv_movies_group_DRAMA"))
    }

    @Test
    fun `the series star saves a series group only`() {
        val toggled = mutableListOf<String>()
        val selected = mutableListOf<String?>()
        setSeries(
            favorites = emptySet(),
            onToggle = { toggled += it },
            onSelect = { selected += it },
        )

        compose.onNodeWithTag("mytv_series_group_star_DRAMA", useUnmergedTree = true)
            .performClick()
        compose.waitForIdle()

        assertEquals(listOf("group:series|DRAMA"), toggled)
        assertTrue(selected.isEmpty())
    }

    @Test
    fun `a saved series group leads the series list and a live star cannot reorder it`() {
        setSeries(favorites = setOf("group:series|KOMEDI", "group:live|UK"))

        assertTrue(
            topOf("mytv_series_group_KOMEDI") < topOf("mytv_series_group_DOKUMENTÄR"),
        )
        assertTrue(
            topOf("mytv_series_group_DOKUMENTÄR") < topOf("mytv_series_group_DRAMA"),
        )
    }

    @Test
    fun `a saved group that the catalog no longer lists is harmless`() {
        val toggled = mutableListOf<String>()
        setMovies(favorites = setOf("group:vod|Saknad"), onToggle = { toggled += it })

        // Provider order is untouched and the remaining rows are still usable.
        assertTrue(topOf("mytv_movies_group_KOMEDI") < topOf("mytv_movies_group_ACTION"))
        compose.onNodeWithTag("mytv_movies_group_star_DRAMA", useUnmergedTree = true)
            .performClick()
        compose.waitForIdle()
        assertEquals(listOf("group:vod|DRAMA"), toggled)
        assertTrue(
            compose.onAllNodesWithTag("mytv_movies_group_KOMEDI").fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun `saved live groups are listed in Favorites and the row opens the Live tab`() {
        val opened = mutableListOf<Pair<FavoriteKind, String>>()
        compose.setContent {
            NorthStreamMobileTheme {
                MytvFavoritesScreen(
                    kind = FavoriteKind.CHANNEL,
                    onKindChange = {},
                    live = Loadable.Ready(
                        CatalogData(
                            categories = liveGroups.map { Category(it, it) },
                            items = channels,
                        ),
                    ),
                    movies = Loadable.Ready(CatalogData(categories = emptyList(), items = emptyList())),
                    series = Loadable.Ready(CatalogData(categories = emptyList(), items = emptyList())),
                    favorites = setOf("group:live|UK", "group:vod|ACTION"),
                    onToggleFavorite = {},
                    onOpenSearch = {},
                    onPlayChannel = {},
                    onOpenMovie = {},
                    onOpenSeries = {},
                    onOpenGroup = { kind, name -> opened += kind to name },
                )
            }
        }
        compose.waitForIdle()

        // Only the live group belongs under Favorites › Live-TV.
        compose.onNodeWithTag("mytv_fav_group_UK").assertExists()
        assertTrue(
            "a movie group must not be listed under Live-TV",
            compose.onAllNodesWithTag("mytv_fav_group_ACTION").fetchSemanticsNodes().isEmpty(),
        )

        compose.onNodeWithTag("mytv_fav_group_UK").performClick()
        compose.waitForIdle()

        assertEquals(listOf(FavoriteKind.CHANNEL to "UK"), opened)
        assertEquals(MytvGroupTarget.Live, mytvGroupTarget(FavoriteKind.CHANNEL, "UK"))
        assertEquals(
            MytvGroupTarget.Library(MytvLibraryKind.MOVIE, "ACTION"),
            mytvGroupTarget(FavoriteKind.MOVIE, "ACTION"),
        )
        assertEquals(
            MytvGroupTarget.Library(MytvLibraryKind.SERIES, "DRAMA"),
            mytvGroupTarget(FavoriteKind.SERIES, "DRAMA"),
        )
    }
}
