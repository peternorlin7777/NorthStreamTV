package com.northstream.tv.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.sources.SourcesScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D-pad coverage for a stacked start screen.
 *
 * A remote user reaches the demo channels by pressing down from the M3U action once the actions have
 * wrapped onto separate lines. The window here is 228 dp wide on purpose: Robolectric measures text
 * with stub fonts, so each action is only ~62 dp wide and three of them share a line in any realistic
 * window — 228 dp is the width at which they stack, which is the geometry the D-pad has to walk. The
 * receiver's two-column arrangement at 960 dp is covered by [SourcesWelcomeScrollTest] (scrolling)
 * and verified on a TV emulator (focus and activation).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SourcesWelcomeDpadTest {

    @get:Rule
    val compose = createComposeRule()

    private var demoOpenCount = 0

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
        demoOpenCount = 0
        compose.setContent {
            NorthStreamTheme {
                SourcesScreen(
                    sources = emptyList(),
                    connectionTester = tester,
                    onOpenSource = {},
                    onOpenDemo = { demoOpenCount++ },
                    onSaveSource = {},
                    onDeleteSource = {},
                )
            }
        }
    }

    private fun action(tag: String): SemanticsNodeInteraction = compose.onNodeWithTag(tag)

    @Test
    @Config(qualifiers = "sv-w228dp-h420dp")
    fun `dpad down from the M3U action reaches the stacked demo action`() {
        setStartScreen()
        compose.waitForIdle()

        action("btn_add_m3u").requestFocus().assertIsFocused()
        val demoBefore = action("btn_demo").getUnclippedBoundsInRoot()
        assertTrue(
            "the actions did not stack: demo at y ${demoBefore.top}",
            demoBefore.top > action("btn_add_m3u").getUnclippedBoundsInRoot().bottom,
        )

        action("btn_add_m3u").performKeyInput { pressKey(Key.DirectionDown) }

        action("btn_demo").assertIsFocused()
        action("btn_demo").assertIsDisplayed()
        val demo = action("btn_demo").getUnclippedBoundsInRoot()
        assertTrue("the demo action starts above the window: $demo", demo.top >= -SLACK)
        assertTrue("the demo action ends below the window: $demo", demo.bottom <= 420.dp + SLACK)
        compose.runOnIdle { assertEquals(0, demoOpenCount) }
    }

    @Test
    @Config(qualifiers = "sv-w228dp-h420dp")
    fun `OK on the demo action opens the demo flow`() {
        setStartScreen()
        compose.waitForIdle()

        action("btn_add_m3u").requestFocus().assertIsFocused()
        action("btn_add_m3u").performKeyInput { pressKey(Key.DirectionDown) }
        action("btn_demo").assertIsFocused()

        action("btn_demo").performKeyInput { pressKey(Key.DirectionCenter) }

        compose.runOnIdle { assertEquals(1, demoOpenCount) }
    }

    private companion object {
        val SLACK = 1.dp
    }
}
