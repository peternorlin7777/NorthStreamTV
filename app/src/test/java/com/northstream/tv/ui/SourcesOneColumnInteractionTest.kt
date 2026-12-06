package com.northstream.tv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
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

/**
 * The start screen's four ways in, on the stacked (touch) arrangement.
 *
 * The two-column TV layout is covered by [SourcesScreenInteractionTest]; this class makes sure the
 * one-column arrangement the phone and the narrow tablet get is not a second-class screen: the two
 * add-source forms, the demo entry, opening a saved profile and deleting it all still work, and the
 * D-pad reaches from the actions down into the profile list.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h914dp")
class SourcesOneColumnInteractionTest {

    @get:Rule
    val compose = createComposeRule()

    private val saved = mutableListOf<PlaylistSource>()
    private var demoOpenCount = 0
    private var opened: String? = null
    private var deleted: String? = null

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
                var sources by remember { mutableStateOf(listOf(profile)) }
                SourcesScreen(
                    sources = sources,
                    connectionTester = tester,
                    onOpenSource = { source -> opened = source.id },
                    onOpenDemo = { demoOpenCount++ },
                    onSaveSource = { source ->
                        saved += source
                        sources = sources + source
                    },
                    onDeleteSource = { source ->
                        deleted = source.id
                        sources = sources.filterNot { it.id == source.id }
                    },
                )
            }
        }
    }

    private fun waitUntilFocused(tag: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            runCatching { compose.onNodeWithTag(tag).assertIsFocused() }.isSuccess
        }
    }

    @Test
    fun `the Xtream form opens in the stacked layout`() {
        setStartScreen()

        compose.onNodeWithTag("btn_add_xtream").performTouchInput { click() }

        compose.onNodeWithTag("field_xtream_server").assertExists()
        compose.onNodeWithTag("field_xtream_username").assertExists()
        compose.onNodeWithTag("btn_cancel").assertExists()
        compose.onNodeWithTag("btn_cancel").performTouchInput { click() }
        compose.onNodeWithTag("field_xtream_server").assertDoesNotExist()
    }

    @Test
    fun `the M3U form opens in the stacked layout`() {
        setStartScreen()

        compose.onNodeWithTag("btn_add_m3u").performTouchInput { click() }

        compose.onNodeWithTag("field_m3u_url").assertExists()
        compose.onNodeWithTag("field_name").assertExists()
        compose.onNodeWithTag("btn_save").assertExists()
        compose.runOnIdle { assertEquals(0, saved.size) }
    }

    @Test
    fun `the demo action works in the stacked layout`() {
        setStartScreen()

        compose.onNodeWithTag("btn_demo").performTouchInput { click() }

        compose.runOnIdle { assertEquals(1, demoOpenCount) }
    }

    @Test
    fun `a saved profile opens and can be deleted in the stacked layout`() {
        setStartScreen()

        compose.onNodeWithTag("source_profile-1").assertIsDisplayed()
        compose.onNodeWithTag("source_profile-1").performTouchInput { click() }
        compose.runOnIdle { assertEquals("profile-1", opened) }

        compose.onNodeWithTag("btn_delete_profile-1").assertIsDisplayed()
        compose.onNodeWithTag("btn_delete_profile-1").performTouchInput { click() }
        // Phase 9.9: the row asks before anything is removed.
        compose.onNodeWithTag("btn_confirm_delete").assertExists()
        compose.onNodeWithTag("btn_confirm_delete").performTouchInput { click() }
        compose.runOnIdle { assertEquals("profile-1", deleted) }
        compose.onNodeWithTag("source_profile-1").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "sv-w411dp-h560dp")
    fun `dpad walks from the actions down to the profile card`() {
        setStartScreen()
        compose.waitForIdle()

        // Which action the start screen focuses first depends on the row the FlowRow can build, so
        // the test puts focus on the M3U action itself and walks down from there. The actions and
        // the profiles are an explicit chain (phase 9.7d): down from M3U reaches the demo, and down
        // from the demo reaches the first profile.
        compose.onNodeWithTag("btn_add_m3u").requestFocus()
        compose.onNodeWithTag("btn_add_m3u").assertIsFocused()

        compose.onNodeWithTag("btn_add_m3u").performKeyInput { pressKey(Key.DirectionDown) }

        waitUntilFocused("btn_demo")
        compose.onNodeWithTag("btn_demo").performKeyInput { pressKey(Key.DirectionDown) }

        waitUntilFocused("source_profile-1")
        compose.onNodeWithTag("source_profile-1").assertIsDisplayed()
    }
}
