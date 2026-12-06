package com.northstream.tv.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.sources.SourcesScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Which arrangement the start screen picks, and how that arrangement fits a narrow or a short
 * window.
 *
 * Phase 9.6 measured the old two-column rule crushing the welcome column to 32–226 dp between 720
 * and 914 dp (a wordmark reduced to `•••`, actions clipped to slivers) and clipping the profile row
 * in the stacked layout on short windows. The screen now decides from the window Compose is given:
 * a touch window stacks until the EXPANDED class at 840 dp, and the two-column split gives the
 * profile column 40 % of the window (floored at 320 dp) instead of all 560 dp it could claim.
 *
 * Native graphics matter here: with the legacy JVM fonts every label measures a fraction of its
 * receiver size, so a window that overflows on a device would look roomy in the test.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SourcesResponsiveLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    private val profile = PlaylistSource(
        id = "profile-1",
        name = "QA-panel",
        type = SourceType.XTREAM,
        url = "http://10.0.2.2:8089",
        username = "qa",
    )

    private val tester = XtreamConnectionTester {
        XtreamAccount(
            username = "testuser",
            status = "Active",
            isActive = true,
            maxConnections = 2,
            activeConnections = 1,
            allowedOutputFormats = listOf("m3u8", "ts"),
        )
    }

    private fun setStartScreen() {
        compose.setContent {
            NorthStreamTheme {
                SourcesScreen(
                    sources = listOf(profile),
                    connectionTester = tester,
                    onOpenSource = {},
                    onOpenDemo = {},
                    onSaveSource = {},
                    onDeleteSource = {},
                )
            }
        }
    }

    private fun node(tag: String): SemanticsNodeInteraction = compose.onNodeWithTag(tag)

    private fun assertStacked() {
        val header = compose.onNodeWithText("Dina profiler").getUnclippedBoundsInRoot()
        val demo = node("btn_demo").getUnclippedBoundsInRoot()
        assertTrue(
            "the profiles are not stacked below the actions: header=$header demo=$demo",
            header.top >= demo.bottom,
        )
        assertTrue("the stacked header is inset from the left edge: $header", header.left < 60.dp)
    }

    private fun assertTwoColumns() {
        val header = compose.onNodeWithText("Dina profiler").getUnclippedBoundsInRoot()
        val title = compose.onNodeWithText("NorthStream TV").getUnclippedBoundsInRoot()
        assertTrue(
            "the profiles are not beside the welcome copy: header=$header title=$title",
            header.left > title.left + 100.dp,
        )
        assertTrue("the profiles column is not on the top row: $header", header.top < 120.dp)
    }

    @Test
    @Config(qualifiers = "sv-w720dp-h1600dp")
    fun `a 720 dp touch window stacks instead of squeezing two columns`() {
        setStartScreen()

        assertStacked()
        // The failure this replaces: a 32 dp welcome column and actions clipped to slivers.
        val title = compose.onNodeWithText("NorthStream TV").getUnclippedBoundsInRoot()
        assertTrue("the wordmark has no room: $title", title.right - title.left > 200.dp)
        listOf("btn_add_xtream", "btn_add_m3u", "btn_demo").forEach { tag ->
            node(tag).assertIsDisplayed()
            val bounds = node(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag is clipped: $bounds", bounds.right - bounds.left > 60.dp)
        }
    }

    @Test
    @Config(qualifiers = "sv-w864dp-h1920dp")
    fun `an 864 dp touch window has room for both columns`() {
        setStartScreen()

        assertTwoColumns()
        val title = compose.onNodeWithText("NorthStream TV").getUnclippedBoundsInRoot()
        // 864 − 128 chrome − 345.6 profile column leaves the welcome column ~390 dp.
        assertTrue("the wordmark is squeezed: $title", title.right - title.left > 300.dp)
        listOf("btn_add_xtream", "btn_add_m3u", "btn_demo").forEach { tag ->
            node(tag).assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "sv-w914dp-h411dp")
    fun `a 914 by 411 window keeps both columns and still reaches the demo action`() {
        setStartScreen()

        assertTwoColumns()
        // A landscape phone is wide but short: the third action lives below the fold and must be
        // reachable by scrolling, not dropped from the composition.
        node("btn_demo").assertExists()
        node("btn_demo").performScrollTo().assertIsDisplayed()
        val demo = node("btn_demo").getUnclippedBoundsInRoot()
        assertTrue("the demo action ends below the window: $demo", demo.bottom <= 411.dp + 1.dp)
    }

    @Test
    @Config(qualifiers = "sv-w274dp-h488dp")
    fun `a small phone keeps the profile card and its delete control usable`() {
        setStartScreen()

        assertStacked()
        node("source_profile-1").assertExists()
        node("btn_delete_profile-1").assertIsDisplayed()
        val delete = node("btn_delete_profile-1").getUnclippedBoundsInRoot()
        assertTrue(
            "the delete control is squeezed to ${delete.bottom - delete.top}: $delete",
            delete.bottom - delete.top >= 46.dp,
        )
        listOf("btn_add_xtream", "btn_add_m3u", "btn_demo").forEach { tag ->
            node(tag).assertExists()
        }
    }

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `a short phone reaches the profile card by scrolling`() {
        setStartScreen()

        // 274 × 400 dp: the actions fill the window, the profiles are below it — reachable, not lost.
        node("btn_delete_profile-1").performScrollTo().assertIsDisplayed()
        node("source_profile-1").performScrollTo().assertIsDisplayed()
        val card = node("source_profile-1").getUnclippedBoundsInRoot()
        assertTrue("the profile card ends below the window: $card", card.bottom <= 400.dp + 1.dp)
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h540dp")
    fun `a 960 dp window keeps the two column receiver arrangement`() {
        setStartScreen()

        assertTwoColumns()
        node("btn_demo").assertIsDisplayed()
    }
}
