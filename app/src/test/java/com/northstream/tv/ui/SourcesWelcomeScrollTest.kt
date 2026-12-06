package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.XtreamConnectionTester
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
 * The start screen must never lose its third way in.
 *
 * The three actions live in a `FlowRow`, and a `FlowRow` clips (and therefore drops) the items that
 * do not fit the height it is offered. A short window used to make "Open demo channels" disappear
 * from the composition entirely: no node, no focus target, no way to reach it. The welcome column
 * scrolls now, so all three actions stay in the tree and the last one can be scrolled to, while the
 * trust note keeps its place at the bottom, outside the scrolling area.
 *
 * Native graphics matter here: with the legacy JVM fonts every button measures a fraction of its
 * receiver size, the three actions then fit on a single line and the clipping this class guards
 * against cannot happen at all. See [SourcesWelcomeDpadTest] for the focus-driven coverage.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SourcesWelcomeScrollTest {

    @get:Rule
    val compose = createComposeRule()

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
                    sources = emptyList(),
                    connectionTester = tester,
                    onOpenSource = {},
                    onOpenDemo = {},
                    onSaveSource = {},
                    onDeleteSource = {},
                )
            }
        }
    }

    private fun action(tag: String): SemanticsNodeInteraction = compose.onNodeWithTag(tag)

    /** A real size: the clipping bug was about nodes that were dropped, not merely moved. */
    private fun assertHasSize(name: String, node: SemanticsNodeInteraction) {
        val bounds = node.getUnclippedBoundsInRoot()
        assertTrue("$name has no width: $bounds", bounds.right - bounds.left > 0.dp)
        assertTrue("$name has no height: $bounds", bounds.bottom - bounds.top > 0.dp)
    }

    private fun assertInsideWindow(
        name: String,
        node: SemanticsNodeInteraction,
        widthDp: Float,
        heightDp: Float,
    ) {
        val bounds = node.getUnclippedBoundsInRoot()
        assertTrue("$name starts left of the window: $bounds", bounds.left >= -SLACK)
        assertTrue("$name starts above the window: $bounds", bounds.top >= -SLACK)
        assertTrue(
            "$name ends right of the ${widthDp}dp window: $bounds",
            bounds.right <= widthDp.dp + SLACK,
        )
        assertTrue(
            "$name ends below the ${heightDp}dp window: $bounds",
            bounds.bottom <= heightDp.dp + SLACK,
        )
    }

    /** The trust note keeps its old spot: the bottom of the content column, below the actions. */
    private fun assertTrustNoteAtTheBottom(widthDp: Float, heightDp: Float) {
        val trust = compose.onNodeWithText(TRUST_NOTE)
        assertHasSize("the trust note", trust)
        assertInsideWindow("the trust note", trust, widthDp = widthDp, heightDp = heightDp)

        val bounds = trust.getUnclippedBoundsInRoot()
        assertTrue(
            "the trust note is not at the bottom of a ${heightDp}dp window: $bounds",
            bounds.bottom >= heightDp.dp - BOTTOM_PADDING - SLACK,
        )

        val demo = action("btn_demo").getUnclippedBoundsInRoot()
        assertTrue(
            "the trust note overlaps the demo action: trust=$bounds demo=$demo",
            bounds.top >= demo.bottom - SLACK,
        )
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h540dp")
    fun `all three actions are on screen without scrolling at 960 by 540`() {
        setStartScreen()

        listOf("btn_add_xtream", "btn_add_m3u", "btn_demo").forEach { tag ->
            assertHasSize(tag, action(tag))
            // Displayed, not just present: at this height no scrolling may be needed.
            action(tag).assertIsDisplayed()
            assertInsideWindow(tag, action(tag), widthDp = 960f, heightDp = 540f)
        }
        compose.onNodeWithText(TRUST_NOTE).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h375dp")
    fun `the demo action is in the tree and scrolls into view at 375 dp`() {
        setStartScreen()

        assertHasSize("the demo action", action("btn_demo"))
        action("btn_demo").performScrollTo().assertIsDisplayed()
        assertInsideWindow("the demo action", action("btn_demo"), widthDp = 960f, heightDp = 375f)
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h350dp")
    fun `the demo action is in the tree and scrolls into view at 350 dp`() {
        setStartScreen()

        listOf("btn_add_xtream", "btn_add_m3u", "btn_demo").forEach { tag ->
            assertHasSize(tag, action(tag))
        }
        action("btn_demo").performScrollTo().assertIsDisplayed()
        assertInsideWindow("the demo action", action("btn_demo"), widthDp = 960f, heightDp = 350f)
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h540dp")
    fun `the trust note stays at the bottom of a tall window`() {
        setStartScreen()

        assertTrustNoteAtTheBottom(widthDp = 960f, heightDp = 540f)
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h350dp")
    fun `the trust note stays below the actions in a short window`() {
        setStartScreen()

        action("btn_demo").performScrollTo()
        assertTrustNoteAtTheBottom(widthDp = 960f, heightDp = 350f)
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h375dp")
    fun `the demo action opens the bundled channels and back returns to a complete start screen`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AppContainer(context)

        compose.setContent {
            NorthStreamTheme { NorthStreamApp(container) }
        }

        action("btn_demo").performScrollTo().performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Big Buck Bunny", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("Big Buck Bunny", substring = true).assertExists()

        compose.onNodeWithTag("btn_back").performTouchInput { click() }

        listOf("btn_add_xtream", "btn_add_m3u", "btn_demo").forEach { tag ->
            action(tag).assertExists()
        }
        action("btn_demo").performScrollTo().assertIsDisplayed()
    }

    private companion object {
        const val TRUST_NOTE = "Säkerhet"

        /** The screen's outer padding (`Space.xxxl`), which sits below the trust note. */
        val BOTTOM_PADDING = 48.dp

        val SLACK = 1.dp
    }
}
