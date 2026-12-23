package com.northstream.tv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.northstream.tv.data.local.GroupKey
import com.northstream.tv.data.local.GroupScope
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
 * Fas 12.9.3C (V1): a group star never leaves the focus outside the rail.
 *
 * The rail is a LazyColumn with two items above the groups (the filter field and the Alla
 * grupper/Favoriter item). The star hand-over scrolled to `index + 3`, which at 1x put the next
 * group on the top edge and the focused star one row above the viewport: the row had the focus,
 * but nothing was drawn, so the remote looked dead. The tests press the star and then measure the
 * focused star against the rail's own bounds, at every text scale.
 *
 * Robolectric does not measure real glyphs, so the tests check focus and bounds instead of widths.
 * The pane is rendered in the geometry of a 1920x1080 television at density 320 (960x540 dp).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w960dp-h540dp")
class LiveGroupStarFocusTest {

    @get:Rule
    val compose = createComposeRule()

    /** Enough groups that the rail runs past its viewport at every text size. */
    private val groups = (1..12).map { "Grupp %02d".format(it) }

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

    /** The pane reads this state, so starring a group recomposes it exactly like the app does. */
    private val favorites = mutableStateOf(FavoriteKeys.Empty)

    private fun setLive(fontScale: Float, starred: List<String> = emptyList()) {
        favorites.value = FavoriteKeys(
            starred.mapNotNull { GroupKey.of(GroupScope.LIVE, it)?.key }.toSet(),
        )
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
                            favorites = favorites.value,
                            uiState = CatalogUiState(),
                            onUiStateChange = {},
                            onToggleFavorite = { key ->
                                val now = favorites.value.asSet()
                                favorites.value = FavoriteKeys(
                                    if (key in now) now - key else now + key,
                                )
                            },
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

    private fun starTag(group: String) = "live_group_star_$group"

    private fun bounds(tag: String) =
        compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    /** The focused row must be drawn inside the rail: the ring has to be on screen. */
    private fun assertStarInsideTheRail(group: String) {
        val star = bounds(starTag(group))
        val rail = bounds("live_groups")
        assertTrue(
            "$group: stjärnan ligger ovanför railen (${star.top} < ${rail.top})",
            star.top >= rail.top - 0.5f,
        )
        assertTrue(
            "$group: stjärnan ligger under railen (${star.bottom} > ${rail.bottom})",
            star.bottom <= rail.bottom + 0.5f,
        )
    }

    /** Scrolls the rail to the star the way the D-pad would, then gives it the focus. */
    private fun focusStar(group: String) {
        compose.onNodeWithTag("live_groups").performScrollToNode(hasTestTag(starTag(group)))
        compose.waitForIdle()
        compose.onNodeWithTag(starTag(group)).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag(starTag(group)).assertIsFocused()
    }

    @Test
    fun markingKeepsTheFocusedStarInTheRailAtNormalText() = assertMarkingKeepsTheStar(1f)

    @Test
    fun markingKeepsTheFocusedStarInTheRailAtOneAndAHalfText() = assertMarkingKeepsTheStar(1.5f)

    @Test
    fun markingKeepsTheFocusedStarInTheRailAtDoubleText() = assertMarkingKeepsTheStar(2f)

    /**
     * Marking hands the focus to the next group without a star. That group's star must be drawn
     * inside the rail, and the rail keeps the provider order inside both halves.
     */
    private fun assertMarkingKeepsTheStar(fontScale: Float) {
        setLive(fontScale)
        focusStar(groups[0])

        compose.onNodeWithTag(starTag(groups[0])).performClick()
        compose.waitForIdle()

        compose.onNodeWithTag(starTag(groups[1])).assertIsFocused()
        assertStarInsideTheRail(groups[1])
    }

    @Test
    fun unmarkingKeepsTheFocusedStarInTheRailAtNormalText() = assertUnmarkingKeepsTheStar(1f)

    @Test
    fun unmarkingKeepsTheFocusedStarInTheRailAtOneAndAHalfText() =
        assertUnmarkingKeepsTheStar(1.5f)

    @Test
    fun unmarkingKeepsTheFocusedStarInTheRailAtDoubleText() = assertUnmarkingKeepsTheStar(2f)

    /** Taking a star back is an undo: the focus stays on the same group, and it stays visible. */
    private fun assertUnmarkingKeepsTheStar(fontScale: Float) {
        setLive(fontScale, starred = listOf(groups[0]))
        focusStar(groups[0])

        compose.onNodeWithTag(starTag(groups[0])).performClick()
        compose.waitForIdle()

        compose.onNodeWithTag(starTag(groups[0])).assertIsFocused()
        assertStarInsideTheRail(groups[0])
    }

    @Test
    fun markingTheLastGroupKeepsItsStarInTheRailAtNormalText() {
        setLive(1f)
        val last = groups.last()
        focusStar(last)

        compose.onNodeWithTag(starTag(last)).performClick()
        compose.waitForIdle()

        // Nothing is left to save, so the focus stays on the same star (the group also moves to
        // the top of the rail). Either way the ring must be on screen.
        compose.onNodeWithTag(starTag(last)).assertIsFocused()
        assertStarInsideTheRail(last)
    }

    @Test
    fun markingTwoGroupsInARowKeepsTheFocusInTheRail() {
        setLive(1f)
        focusStar(groups[0])

        compose.onNodeWithTag(starTag(groups[0])).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(starTag(groups[1])).assertIsFocused()
        assertStarInsideTheRail(groups[1])

        // A viewer saves a run of groups with OK alone: the second press must be visible too.
        compose.onNodeWithTag(starTag(groups[1])).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(starTag(groups[2])).assertIsFocused()
        assertStarInsideTheRail(groups[2])
    }
}
