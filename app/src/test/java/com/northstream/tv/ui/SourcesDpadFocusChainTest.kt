package com.northstream.tv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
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
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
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
 * The start screen's D-pad order, walked with real key presses.
 *
 * Phase 9.7c measured that Compose's own focus search does not move focus upward inside this screen:
 * the actions and the saved profiles all sit in one scrolling column, and UP found no destination
 * while DOWN did. The screen therefore spells the order out with focus requesters (see
 * `SourcesScreen`). These tests press the keys and check which control really holds focus afterwards
 * — and, where it is cheap, press OK to confirm that the focused control is the one that reacts.
 *
 * Both arrangements are covered: 274 x 400 dp (one column, the page scrolls, the rows do not) and
 * 960 x 540 dp (two columns, the profile list is a lazy list of its own).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SourcesDpadFocusChainTest {

    @get:Rule
    val compose = createComposeRule()

    private var demoOpenCount = 0
    private var opened: String? = null
    private var deleted: String? = null

    private fun profile(id: String) = PlaylistSource(
        id = id,
        name = "QA $id",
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

    private fun setStartScreen(initial: List<PlaylistSource>) {
        demoOpenCount = 0
        opened = null
        deleted = null
        compose.setContent {
            NorthStreamTheme {
                var sources by remember { mutableStateOf(initial) }
                SourcesScreen(
                    sources = sources,
                    connectionTester = tester,
                    onOpenSource = { source -> opened = source.id },
                    onOpenDemo = { demoOpenCount++ },
                    onSaveSource = { source -> sources = sources + source },
                    onDeleteSource = { source ->
                        deleted = source.id
                        sources = sources.filterNot { it.id == source.id }
                    },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun press(tag: String, key: Key) {
        compose.onNodeWithTag(tag).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun focusedAmong(vararg tags: String): List<String> = tags.filter { tag ->
        runCatching { compose.onNodeWithTag(tag).assertIsFocused() }.isSuccess
    }

    // ---------------------------------------------------------------- three ways in

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `up and down walk the three actions in the one-column layout`() {
        setStartScreen(emptyList())

        compose.onNodeWithTag("btn_add_xtream").requestFocus().assertIsFocused()

        press("btn_add_xtream", Key.DirectionDown)
        compose.onNodeWithTag("btn_add_m3u").assertIsFocused()

        press("btn_add_m3u", Key.DirectionDown)
        compose.onNodeWithTag("btn_demo").assertIsFocused()

        press("btn_demo", Key.DirectionUp)
        compose.onNodeWithTag("btn_add_m3u").assertIsFocused()

        press("btn_add_m3u", Key.DirectionUp)
        compose.onNodeWithTag("btn_add_xtream").assertIsFocused()

        // OK on what UP landed on proves the move: the Xtream form is the one that opens.
        press("btn_add_xtream", Key.DirectionCenter)
        compose.onNodeWithTag("field_xtream_server").assertExists()
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h540dp")
    fun `up and down walk the three actions in the two-column layout`() {
        setStartScreen(listOf(profile("profile-1")))

        compose.onNodeWithTag("btn_add_xtream").requestFocus().assertIsFocused()

        press("btn_add_xtream", Key.DirectionDown)
        compose.onNodeWithTag("btn_add_m3u").assertIsFocused()

        press("btn_add_m3u", Key.DirectionDown)
        compose.onNodeWithTag("btn_demo").assertIsFocused()

        press("btn_demo", Key.DirectionUp)
        compose.onNodeWithTag("btn_add_m3u").assertIsFocused()

        press("btn_add_m3u", Key.DirectionUp)
        compose.onNodeWithTag("btn_add_xtream").assertIsFocused()

        // The demo is activated by OK, which is what makes it the action at the bottom of the chain.
        press("btn_add_xtream", Key.DirectionDown)
        press("btn_add_m3u", Key.DirectionDown)
        press("btn_demo", Key.DirectionCenter)
        compose.runOnIdle { assertEquals(1, demoOpenCount) }
    }

    // ---------------------------------------------------------------- actions into the profiles

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `the demo continues into the first profile and back in the one-column layout`() {
        setStartScreen(listOf(profile("profile-1")))

        compose.onNodeWithTag("btn_demo").requestFocus().assertIsFocused()
        val demo = compose.onNodeWithTag("btn_demo").getUnclippedBoundsInRoot()
        val card = compose.onNodeWithTag("source_profile-1").getUnclippedBoundsInRoot()
        assertTrue("the profile did not sit below the welcome column", card.top >= demo.bottom - SLACK)

        press("btn_demo", Key.DirectionDown)
        compose.onNodeWithTag("source_profile-1").assertIsFocused()

        // OK on the card opens that profile: focus really is on the card, not merely reported so.
        press("source_profile-1", Key.DirectionCenter)
        compose.runOnIdle { assertEquals("profile-1", opened) }

        compose.onNodeWithTag("source_profile-1").requestFocus().assertIsFocused()
        press("source_profile-1", Key.DirectionUp)
        compose.onNodeWithTag("btn_demo").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h540dp")
    fun `the demo continues into the first profile and back in the two-column layout`() {
        setStartScreen(listOf(profile("profile-1")))

        val demo = compose.onNodeWithTag("btn_demo").getUnclippedBoundsInRoot()
        val card = compose.onNodeWithTag("source_profile-1").getUnclippedBoundsInRoot()
        assertTrue("the profiles did not sit beside the welcome column", card.top < demo.bottom)

        compose.onNodeWithTag("btn_demo").requestFocus().assertIsFocused()
        press("btn_demo", Key.DirectionDown)
        compose.onNodeWithTag("source_profile-1").assertIsFocused()
        compose.onNodeWithTag("source_profile-1").assertIsDisplayed()

        press("source_profile-1", Key.DirectionCenter)
        compose.runOnIdle { assertEquals("profile-1", opened) }

        compose.onNodeWithTag("source_profile-1").requestFocus().assertIsFocused()
        press("source_profile-1", Key.DirectionUp)
        compose.onNodeWithTag("btn_demo").assertIsFocused()
    }

    // ---------------------------------------------------------------- inside the profile list

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `the second profile goes back to the first and its delete control in the one-column layout`() {
        setStartScreen(listOf(profile("profile-1"), profile("profile-2")))

        compose.onNodeWithTag("source_profile-2").requestFocus().assertIsFocused()

        press("source_profile-2", Key.DirectionUp)
        compose.onNodeWithTag("source_profile-1").assertIsFocused()

        press("source_profile-1", Key.DirectionRight)
        compose.onNodeWithTag("btn_delete_profile-1").assertIsFocused()

        press("btn_delete_profile-1", Key.DirectionUp)
        compose.onNodeWithTag("source_profile-1").assertIsFocused()

        // And OK on what UP landed on opens that very profile.
        press("source_profile-1", Key.DirectionCenter)
        compose.runOnIdle { assertEquals("profile-1", opened) }
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h540dp")
    fun `the second profile goes back to the first and its delete control in the two-column layout`() {
        setStartScreen(listOf(profile("profile-1"), profile("profile-2")))

        compose.onNodeWithTag("source_profile-2").requestFocus().assertIsFocused()

        press("source_profile-2", Key.DirectionUp)
        compose.onNodeWithTag("source_profile-1").assertIsFocused()

        press("source_profile-1", Key.DirectionRight)
        compose.onNodeWithTag("btn_delete_profile-1").assertIsFocused()

        press("btn_delete_profile-1", Key.DirectionUp)
        compose.onNodeWithTag("source_profile-1").assertIsFocused()
    }

    // ---------------------------------------------------------------- no profiles, and after deleting

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `an empty list leaves the demo where it is in the one-column layout`() {
        setStartScreen(emptyList())

        compose.onNodeWithTag("btn_demo").requestFocus().assertIsFocused()

        // Nothing below the demo to point at: the chain must not name a requester that does not
        // exist, so the key does nothing and focus stays put.
        press("btn_demo", Key.DirectionDown)
        compose.onNodeWithTag("btn_demo").assertIsFocused()

        press("btn_demo", Key.DirectionCenter)
        compose.runOnIdle { assertEquals(1, demoOpenCount) }
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h540dp")
    fun `an empty list leaves the demo where it is in the two-column layout`() {
        setStartScreen(emptyList())

        compose.onNodeWithTag("btn_demo").requestFocus().assertIsFocused()
        press("btn_demo", Key.DirectionDown)
        compose.onNodeWithTag("btn_demo").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `deleting the focused profile leaves focus on a live control in the one-column layout`() {
        setStartScreen(listOf(profile("profile-1"), profile("profile-2")))

        compose.onNodeWithTag("btn_delete_profile-1").requestFocus().assertIsFocused()
        press("btn_delete_profile-1", Key.DirectionCenter)

        // Phase 9.9: the row asks first; the safe answer holds the focus.
        compose.waitUntil(timeoutMillis = 5_000) {
            runCatching { compose.onNodeWithTag("btn_cancel_delete").assertIsFocused() }.isSuccess
        }
        press("btn_cancel_delete", Key.DirectionRight)
        compose.onNodeWithTag("btn_confirm_delete").assertIsFocused()
        press("btn_confirm_delete", Key.DirectionCenter)

        compose.runOnIdle { assertEquals("profile-1", deleted) }
        compose.onNodeWithTag("source_profile-1").assertDoesNotExist()

        val focused = focusedAmong(
            "btn_add_xtream",
            "btn_add_m3u",
            "btn_demo",
            "source_profile-2",
            "btn_delete_profile-2",
        )
        assertEquals("focus did not land on a live control: $focused", 1, focused.size)
        compose.onNodeWithTag(focused.single()).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h540dp")
    fun `deleting the focused profile leaves focus on a live control in the two-column layout`() {
        setStartScreen(listOf(profile("profile-1"), profile("profile-2")))

        compose.onNodeWithTag("btn_delete_profile-1").requestFocus().assertIsFocused()
        press("btn_delete_profile-1", Key.DirectionCenter)

        // Phase 9.9: the row asks first; the safe answer holds the focus.
        compose.waitUntil(timeoutMillis = 5_000) {
            runCatching { compose.onNodeWithTag("btn_cancel_delete").assertIsFocused() }.isSuccess
        }
        press("btn_cancel_delete", Key.DirectionRight)
        compose.onNodeWithTag("btn_confirm_delete").assertIsFocused()
        press("btn_confirm_delete", Key.DirectionCenter)

        compose.runOnIdle { assertEquals("profile-1", deleted) }
        compose.onNodeWithTag("source_profile-1").assertDoesNotExist()

        val focused = focusedAmong(
            "btn_add_xtream",
            "btn_add_m3u",
            "btn_demo",
            "source_profile-2",
            "btn_delete_profile-2",
        )
        assertEquals("focus did not land on a live control: $focused", 1, focused.size)
        compose.onNodeWithTag(focused.single()).assertIsDisplayed()
    }

    private companion object {
        val SLACK = 1.dp
    }
}
