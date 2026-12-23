package com.northstream.tv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.CatalogRefresh
import com.northstream.tv.ui.library.CatalogSort
import com.northstream.tv.ui.library.CatalogUiState
import com.northstream.tv.ui.library.FavoriteKeys
import com.northstream.tv.ui.library.LivePane
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.liveNameColumnMax
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Fas 12.9.3B (V3): at 1,5x/2x the group column must stay usable. The controls alone were taller
 * than the column, so the filter was cut at its lower edge and Alla grupper/Favoriter sat below the
 * screen. The column now scrolls as one list at those sizes.
 *
 * The pane is rendered in the geometry of a 1920x1080 television at density 320 (960x540 dp) with
 * the text scale set on [LocalDensity], which is the same trick [LargeTextStatePaneTest] uses.
 * Robolectric does not measure real glyphs, so the tests check reachability, order and bounds
 * rather than letter widths.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w960dp-h540dp")
class LiveGroupColumnLargeTextTest {

    @get:Rule
    val compose = createComposeRule()

    /** Enough groups that the list runs past the first screen at every text size. */
    private val groups = (1..12).map { "Grupp %02d".format(it) }

    private val longName = "Nordisk dokumentärkanal med långt namn"

    private val channels = listOf(
        channel("xt_1", "Svensk TV 1", 1),
        channel("xt_2", longName, 2),
        channel("xt_3", "TV 3", 3),
    )

    private fun channel(id: String, name: String, number: Int) = Channel(
        id = id,
        name = name,
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/$number.m3u8",
        groupTitle = groups.first(),
        sourceId = "xt",
        providerId = number.toString(),
        epgChannelId = "$id.se",
        number = number,
    )

    private val state = Loadable.Ready(
        CatalogData(
            categories = groups.map { Category(it, it) },
            items = channels,
        ),
    )

    private fun setLive(fontScale: Float) {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                NorthStreamTheme {
                    Box(
                        modifier = Modifier
                            .size(width = 960.dp, height = 540.dp)
                            .testTag("pane"),
                    ) {
                        LivePane(
                            state = state,
                            guide = null,
                            favorites = FavoriteKeys.Empty,
                            uiState = CatalogUiState(),
                            onUiStateChange = {},
                            onToggleFavorite = {},
                            onPlay = { _, _ -> },
                            onRetry = {},
                            onOpenGuide = {},
                            refresh = CatalogRefresh(available = true),
                            sort = CatalogSort<Channel>(title = { it.name }),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun bounds(tag: String) =
        compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun assertInsidePane(tag: String) {
        val inner = bounds(tag)
        val pane = bounds("pane")
        assertTrue(
            "$tag ligger ovanför fönstret (${inner.top} < ${pane.top})",
            inner.top >= pane.top - 0.5f,
        )
        assertTrue(
            "$tag ligger under fönstret (${inner.bottom} > ${pane.bottom})",
            inner.bottom <= pane.bottom + 0.5f,
        )
        assertTrue(
            "$tag ligger utanför fönstrets högerkant (${inner.right} > ${pane.right})",
            inner.right <= pane.right + 0.5f,
        )
    }

    /** Scrolls the group list to the named row the way the D-pad would, then focuses it. */
    private fun scrollTo(tag: String) {
        compose.onNodeWithTag("live_groups").performScrollToNode(hasTestTag(tag))
        compose.waitForIdle()
    }

    @Test
    fun filterFieldIsInsideTheColumnAtNormalText() = assertFilterReachable(1f)

    @Test
    fun filterFieldIsInsideTheColumnAtOneAndAHalfText() = assertFilterReachable(1.5f)

    @Test
    fun filterFieldIsInsideTheColumnAtDoubleText() = assertFilterReachable(2f)

    private fun assertFilterReachable(fontScale: Float) {
        setLive(fontScale)
        scrollTo("live_category_filter")
        compose.onNodeWithTag("live_category_filter").requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag("live_category_filter").assertIsFocused()
        // The field used to be cut by the bottom edge of the column; it has to fit whole.
        assertInsidePane("live_category_filter")
    }

    @Test
    fun allGroupsAndFavoritesAreInsideTheColumnAtOneAndAHalfText() = assertRowsReachable(1.5f)

    @Test
    fun allGroupsAndFavoritesAreInsideTheColumnAtDoubleText() = assertRowsReachable(2f)

    private fun assertRowsReachable(fontScale: Float) {
        setLive(fontScale)
        for (tag in listOf("live_category_all", "live_fav_filter")) {
            scrollTo(tag)
            compose.onNodeWithTag(tag).assertIsDisplayed()
            compose.onNodeWithTag(tag).requestFocus()
            compose.waitForIdle()
            compose.onNodeWithTag(tag).assertIsFocused()
            assertInsidePane(tag)
        }
    }

    @Test
    fun theLastGroupCanBeScrolledToAndFocusedAtDoubleText() {
        setLive(2f)
        val last = "live_category_${groups.last()}"
        scrollTo(last)
        compose.onNodeWithTag(last).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag(last).assertIsFocused()
        assertInsidePane(last)
    }

    /** The D-pad walks the whole column: channel keys, filter, Alla grupper, Favoriter, groups. */
    @Test
    fun theDpadWalksFromTheFilterIntoTheGroupListAtOneAndAHalfText() {
        setLive(1.5f)
        scrollTo("live_category_filter")
        compose.onNodeWithTag("live_category_filter").requestFocus()
        compose.waitForIdle()

        compose.onNodeWithTag("live_category_filter")
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithTag("live_category_all").assertIsFocused()

        compose.onNodeWithTag("live_category_all")
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithTag("live_fav_filter").assertIsFocused()

        compose.onNodeWithTag("live_fav_filter")
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithTag("live_category_${groups.first()}").assertIsFocused()

        // And back up: the filter still names the channel keys as its own UP neighbour.
        compose.onNodeWithTag("live_category_${groups.first()}")
            .performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNodeWithTag("live_fav_filter").assertIsFocused()
    }

    @Test
    fun upFromTheFilterReachesTheChannelDownKeyAtDoubleText() {
        setLive(2f)
        scrollTo("live_category_filter")
        compose.onNodeWithTag("live_category_filter").requestFocus()
        compose.waitForIdle()

        compose.onNodeWithTag("live_category_filter")
            .performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()

        compose.onNodeWithTag("live_info_next").assertIsFocused()
        assertInsidePane("live_info_next")
    }

    /**
     * V4: the channel name column follows the text scale, so the name keeps its two lines instead
     * of being cut by a fixed 116 dp width. Robolectric does not measure glyphs, so the cap itself
     * is checked as a value and the column only as a node inside the pane.
     */
    @Test
    fun theNameColumnCapFollowsTheTextScale() {
        assertEquals(116f, liveNameColumnMax(1f).value, 0.01f)
        assertEquals(174f, liveNameColumnMax(1.5f).value, 0.01f)
        assertEquals(232f, liveNameColumnMax(2f).value, 0.01f)
        assertEquals(
            "taket ska inte växa förbi 2x",
            232f,
            liveNameColumnMax(2.5f).value,
            0.01f,
        )
    }

    @Test
    fun theChannelNameStaysInsideThePaneAtOneAndAHalfText() {
        setLive(1.5f)
        compose.onNodeWithTag("live_info_name_column").assertIsDisplayed()
        assertInsidePane("live_info_name_column")
        assertInsidePane("live_info_name")
        val name = bounds("live_info_name")
        val column = bounds("live_info_name_column")
        assertTrue(
            "namnet ligger utanför namnkolumnen (${name.right} > ${column.right})",
            name.right <= column.right + 0.5f,
        )
    }
}
