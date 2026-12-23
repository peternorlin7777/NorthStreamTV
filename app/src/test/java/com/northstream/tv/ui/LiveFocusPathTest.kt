package com.northstream.tv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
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
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Fas 12.9.3C (V2 + V6): the D-pad between the group column and the content.
 *
 * V2: UP from the channel search field landed on the channel header's star in the top-right
 * corner, and UP from that star had nowhere to go, so the remote stopped dead there.
 * V6: RIGHT from either filter field jumped to the "Hide info" button below the field instead of
 * the channel list.
 *
 * The pane is rendered in the geometry of a 1920x1080 television at density 320 (960x540 dp).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w960dp-h540dp")
class LiveFocusPathTest {

    @get:Rule
    val compose = createComposeRule()

    private val groups = (1..6).map { "Grupp %02d".format(it) }

    private val channels = listOf(
        channel("xt_1", "Svensk TV 1", 1),
        channel("xt_2", "Svensk TV 2", 2),
        channel("xt_3", "Svensk TV 3", 3),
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

    private fun setLive(initial: CatalogUiState = CatalogUiState()) {
        compose.setContent {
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
                        uiState = initial,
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
        compose.waitForIdle()
    }

    private fun focusAndAssert(tag: String) {
        compose.onNodeWithTag(tag).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag(tag).assertIsFocused()
    }

    private fun press(tag: String, key: Key) {
        compose.onNodeWithTag(tag).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun bounds(tag: String) =
        compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    // --- V2: the column's UP path and the header star -------------------------

    /** UP from the group filter stays in the column: the channel keys sit above it. */
    @Test
    fun upFromTheGroupFilterReachesTheChannelKey() {
        setLive()
        focusAndAssert("live_category_filter")

        press("live_category_filter", Key.DirectionUp)

        compose.onNodeWithTag("live_info_next").assertIsFocused()
    }

    /** The header star is still reachable with the D-pad, from the channel search field. */
    @Test
    fun upFromTheChannelSearchReachesTheHeaderStar() {
        setLive()
        focusAndAssert("live_search")

        press("live_search", Key.DirectionUp)

        compose.onNodeWithTag("live_info_favorite").assertIsFocused()
    }

    /**
     * UP from the header star comes back into the column instead of stopping in the corner: the
     * viewer is never left without a focused node and never stuck at the top-right edge.
     */
    @Test
    fun upFromTheHeaderStarComesBackIntoTheColumn() {
        setLive()
        focusAndAssert("live_info_favorite")

        press("live_info_favorite", Key.DirectionUp)

        compose.onNodeWithTag("live_search").assertIsFocused()
    }

    // --- V6: RIGHT off the filter, and LEFT back ------------------------------

    /** RIGHT from the group filter goes to the channel list, not to the "Hide info" button. */
    @Test
    fun rightFromTheGroupFilterReachesTheChannelList() {
        setLive()
        focusAndAssert("live_category_filter")

        press("live_category_filter", Key.DirectionRight)

        compose.onNodeWithTag("live_channel_xt_1").assertIsFocused()
    }

    /** The channel search field follows the same rule. */
    @Test
    fun rightFromTheChannelSearchReachesTheChannelList() {
        setLive()
        focusAndAssert("live_search")

        press("live_search", Key.DirectionRight)

        compose.onNodeWithTag("live_channel_xt_1").assertIsFocused()
    }

    /** LEFT from the first row goes back to the group column, not to the filter field. */
    @Test
    fun leftFromTheFirstChannelRowReturnsToTheGroupColumn() {
        setLive()
        focusAndAssert("live_channel_xt_1")

        press("live_channel_xt_1", Key.DirectionLeft)

        compose.onNodeWithTag("live_category_all").assertIsFocused()
    }

    /**
     * LEFT from a row further down the list takes the same way back: the group column is always
     * the left neighbour, never the filter field above it and never a button.
     */
    @Test
    fun leftFromALowerChannelRowAlsoReturnsToTheGroupColumn() {
        setLive()
        focusAndAssert("live_channel_xt_3")

        press("live_channel_xt_3", Key.DirectionLeft)

        compose.onNodeWithTag("live_category_all").assertIsFocused()
        val focused = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        assertTrue("fokus får inte försvinna", focused.width > 0f)
    }

    /** LEFT from the grid returns to the group that is selected, so the marked group is visible. */
    @Test
    fun leftFromTheGridReturnsToTheSelectedGroup() {
        setLive(CatalogUiState(category = "Grupp 01"))
        focusAndAssert("live_channel_xt_1")

        press("live_channel_xt_1", Key.DirectionLeft)

        compose.onNodeWithTag("live_category_Grupp 01").assertIsFocused()
    }

    /** RIGHT from Alla grupper goes into the channel list. */
    @Test
    fun rightFromAllGroupsReachesTheChannelList() {
        setLive()
        focusAndAssert("live_category_all")

        press("live_category_all", Key.DirectionRight)

        compose.onNodeWithTag("live_channel_xt_1").assertIsFocused()
    }

    /** RIGHT from a channel row still reaches its favourite star. */
    @Test
    fun rightFromAChannelRowReachesItsFavoriteStar() {
        setLive()
        focusAndAssert("live_channel_xt_2")

        press("live_channel_xt_2", Key.DirectionRight)

        compose.onNodeWithTag("live_fav_xt_2").assertIsFocused()
    }

    /** Sort: A–Z is still one DOWN away from the channel search field. */
    @Test
    fun sortIsStillReachableFromTheChannelSearch() {
        setLive()
        focusAndAssert("live_search")

        press("live_search", Key.DirectionDown)

        compose.onNodeWithTag("live_sort").assertIsFocused()
    }

    /** LEFT from the content comes back into the group column, and the focus is not lost. */
    @Test
    fun leftFromTheChannelListReturnsToTheGroupColumn() {
        setLive()
        focusAndAssert("live_channel_xt_1")

        press("live_channel_xt_1", Key.DirectionLeft)

        val row = bounds("live_channel_xt_1")
        val focused = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "LEFT ska lämna innehållet (${focused.left} >= ${row.left})",
            focused.left < row.left,
        )
        assertTrue("fokus får inte försvinna", focused.width > 0f)
    }

    /** DOWN from the group filter still walks into the group rail. */
    @Test
    fun downFromTheGroupFilterStillReachesAllGroups() {
        setLive()
        focusAndAssert("live_category_filter")

        press("live_category_filter", Key.DirectionDown)

        compose.onNodeWithTag("live_category_all").assertIsFocused()
    }
}
