package com.northstream.tv.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.sources.SourcesScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * The confirmation that stands between a remote press and a deleted profile.
 *
 * Deleting a saved profile also drops its favorites, its watch history and its cached catalogs, so
 * the start screen asks first (phase 9.9). These tests check the dialog itself, the data effects
 * behind it (the parent's delete callback, which is where the stores are cleared) and the focus the
 * remote is left on afterwards — in the one-column and the two-column arrangement.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SourcesDeleteConfirmTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** The list the screen renders; the test can also change it to play "the profile vanished". */
    private val profiles = mutableStateListOf<PlaylistSource>()

    private var deleteCalls = 0
    private var favoritesCleared = 0
    private var historyCleared = 0
    private var cacheCleared = 0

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

    private fun profile(id: String) = PlaylistSource(
        id = id,
        name = "QA $id",
        type = SourceType.XTREAM,
        url = "http://10.0.2.2:8089",
        username = "qa",
    )

    private fun setStartScreen(vararg initial: PlaylistSource) {
        profiles.clear()
        profiles += initial
        deleteCalls = 0
        favoritesCleared = 0
        historyCleared = 0
        cacheCleared = 0
        compose.setContent {
            NorthStreamTheme {
                SourcesScreen(
                    sources = profiles.toList(),
                    connectionTester = tester,
                    onOpenSource = {},
                    onOpenDemo = {},
                    onSaveSource = { source -> profiles += source },
                    // Mirrors NorthStreamApp: the profile's data goes first, then the profile.
                    onDeleteSource = { source ->
                        deleteCalls++
                        favoritesCleared++
                        historyCleared++
                        cacheCleared++
                        profiles.removeAll { it.id == source.id }
                    },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun waitUntilFocused(tag: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            runCatching { compose.onNodeWithTag(tag).assertIsFocused() }.isSuccess
        }
    }

    /** The platform back press that a remote sends, routed to the dialog window if one is open. */
    private fun pressBack() {
        compose.runOnUiThread {
            val dialog = ShadowDialog.getLatestDialog()
            if (dialog != null) {
                dialog.onBackPressed()
            } else {
                compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            }
        }
        compose.waitForIdle()
    }

    private fun openDialog() {
        compose.onNodeWithTag("btn_delete_profile-1").performTouchInput { click() }
        compose.waitForIdle()
    }

    // ---------------------------------------------------------------- the dialog exists

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `choosing delete asks first and names the profile`() {
        setStartScreen(profile("profile-1"))

        openDialog()

        compose.onNodeWithTag("btn_confirm_delete").assertExists()
        compose.onNodeWithTag("btn_cancel_delete").assertExists()
        // The dialog says which profile it is about: the name is on the card behind it and in the
        // dialog body, so two nodes carry it while the dialog is open.
        compose.onAllNodesWithText("QA profile-1", substring = true).assertCountEquals(2)
        // Nothing has happened yet.
        compose.runOnIdle { assertEquals(0, deleteCalls) }
        compose.onNodeWithTag("source_profile-1").assertExists()
    }

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `cancel keeps the profile and its data`() {
        setStartScreen(profile("profile-1"))
        openDialog()

        compose.onNodeWithTag("btn_cancel_delete").performTouchInput { click() }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_confirm_delete").assertDoesNotExist()
        compose.onNodeWithTag("source_profile-1").assertExists()
        compose.runOnIdle {
            assertEquals(0, deleteCalls)
            assertEquals(0, favoritesCleared)
            assertEquals(0, historyCleared)
            assertEquals(0, cacheCleared)
        }
    }

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `back keeps the profile`() {
        setStartScreen(profile("profile-1"))
        openDialog()

        pressBack()

        compose.onNodeWithTag("btn_confirm_delete").assertDoesNotExist()
        compose.onNodeWithTag("source_profile-1").assertExists()
        compose.runOnIdle { assertEquals(0, deleteCalls) }
    }

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `confirming removes the profile and clears its data once`() {
        setStartScreen(profile("profile-1"))
        openDialog()

        compose.onNodeWithTag("btn_confirm_delete").performTouchInput { click() }
        compose.waitForIdle()

        compose.onNodeWithTag("source_profile-1").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, deleteCalls)
            assertEquals(1, favoritesCleared)
            assertEquals(1, historyCleared)
            assertEquals(1, cacheCleared)
        }
    }

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `a doubled OK on the confirmation deletes once`() {
        setStartScreen(profile("profile-1"))
        openDialog()
        waitUntilFocused("btn_cancel_delete")
        compose.onNodeWithTag("btn_cancel_delete").performKeyInput { pressKey(Key.DirectionRight) }
        waitUntilFocused("btn_confirm_delete")

        // Two OK presses in a row: the second one must find nothing left to confirm.
        compose.onNodeWithTag("btn_confirm_delete").performKeyInput { pressKey(Key.DirectionCenter) }
        runCatching {
            compose.onNodeWithTag("btn_confirm_delete").performKeyInput { pressKey(Key.DirectionCenter) }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("source_profile-1").assertDoesNotExist()
        compose.runOnIdle { assertEquals("the deletion ran more than once", 1, deleteCalls) }
    }

    // ---------------------------------------------------------------- focus

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `cancel has the initial focus and LEFT and RIGHT move between the answers`() {
        setStartScreen(profile("profile-1"))

        compose.onNodeWithTag("btn_delete_profile-1").requestFocus().assertIsFocused()
        compose.onNodeWithTag("btn_delete_profile-1").performKeyInput { pressKey(Key.DirectionCenter) }
        waitUntilFocused("btn_cancel_delete")

        compose.onNodeWithTag("btn_cancel_delete").performKeyInput { pressKey(Key.DirectionRight) }
        waitUntilFocused("btn_confirm_delete")

        compose.onNodeWithTag("btn_confirm_delete").performKeyInput { pressKey(Key.DirectionLeft) }
        waitUntilFocused("btn_cancel_delete")
    }

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `cancelling with the remote puts focus back on the same delete control`() {
        setStartScreen(profile("profile-1"))

        compose.onNodeWithTag("btn_delete_profile-1").requestFocus().assertIsFocused()
        compose.onNodeWithTag("btn_delete_profile-1").performKeyInput { pressKey(Key.DirectionCenter) }
        waitUntilFocused("btn_cancel_delete")

        compose.onNodeWithTag("btn_cancel_delete").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_confirm_delete").assertDoesNotExist()
        waitUntilFocused("btn_delete_profile-1")
        compose.runOnIdle { assertEquals(0, deleteCalls) }
    }

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `after a confirmed deletion focus is on a live control in the one-column layout`() {
        setStartScreen(profile("profile-1"), profile("profile-2"))
        openDialog()

        compose.onNodeWithTag("btn_confirm_delete").performTouchInput { click() }
        compose.waitForIdle()

        compose.onNodeWithTag("source_profile-1").assertDoesNotExist()
        val focused = listOf(
            "btn_add_xtream",
            "btn_add_m3u",
            "btn_demo",
            "source_profile-2",
            "btn_delete_profile-2",
        ).filter { tag -> runCatching { compose.onNodeWithTag(tag).assertIsFocused() }.isSuccess }
        assertEquals("focus did not land on a live control: $focused", 1, focused.size)
        compose.onNodeWithTag(focused.single()).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h540dp")
    fun `the confirmation works in the two-column layout`() {
        setStartScreen(profile("profile-1"))

        compose.onNodeWithTag("btn_delete_profile-1").requestFocus().assertIsFocused()
        compose.onNodeWithTag("btn_delete_profile-1").performKeyInput { pressKey(Key.DirectionCenter) }
        waitUntilFocused("btn_cancel_delete")

        compose.onNodeWithTag("btn_confirm_delete").assertExists()
        compose.onNodeWithTag("btn_cancel_delete").performKeyInput { pressKey(Key.DirectionRight) }
        waitUntilFocused("btn_confirm_delete")
        compose.onNodeWithTag("btn_confirm_delete").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()

        compose.onNodeWithTag("source_profile-1").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, deleteCalls) }
    }

    @Test
    @Config(qualifiers = "sv-w960dp-h540dp")
    fun `cancelling in the two-column layout keeps the profile`() {
        setStartScreen(profile("profile-1"))
        openDialog()

        pressBack()

        compose.onNodeWithTag("source_profile-1").assertExists()
        compose.runOnIdle { assertEquals(0, deleteCalls) }
    }

    // ---------------------------------------------------------------- edge cases

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `a profile that disappears while the dialog is open closes it without deleting`() {
        setStartScreen(profile("profile-1"), profile("profile-2"))
        openDialog()

        // Another pane removes it; the dialog must not be left pointing at a row that is gone.
        compose.runOnIdle { profiles.removeAll { it.id == "profile-1" } }
        compose.waitForIdle()

        compose.onNodeWithTag("btn_confirm_delete").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals("the stale dialog deleted something", 0, deleteCalls)
            assertEquals(1, profiles.size)
        }
        compose.onNodeWithTag("source_profile-2").assertExists()
    }

    @Test
    @Config(qualifiers = "sv-w274dp-h400dp")
    fun `an empty profile list has nothing to confirm`() {
        setStartScreen()

        compose.onNodeWithTag("btn_demo").assertExists()
        compose.onNodeWithTag("btn_confirm_delete").assertDoesNotExist()
        compose.onNodeWithTag("btn_cancel_delete").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, deleteCalls) }
    }
}
