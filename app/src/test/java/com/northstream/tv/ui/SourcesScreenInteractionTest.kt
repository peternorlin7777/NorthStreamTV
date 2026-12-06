package com.northstream.tv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Drives the start screen through real input injection: pointer taps (phone/tablet/TV with touch
 * remote) and D-pad center key events (Android TV remote).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class SourcesScreenInteractionTest {

    @get:Rule
    val compose = createComposeRule()

    private val saved = mutableListOf<PlaylistSource>()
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
        compose.setContent {
            NorthStreamTheme {
                var sources by remember { mutableStateOf(emptyList<PlaylistSource>()) }
                SourcesScreen(
                    sources = sources,
                    connectionTester = tester,
                    onOpenSource = {},
                    onOpenDemo = { demoOpenCount++ },
                    onSaveSource = { source ->
                        saved += source
                        sources = sources + source
                    },
                    onDeleteSource = { source ->
                        sources = sources.filterNot { it.id == source.id }
                    },
                )
            }
        }
    }

    @Test
    fun `touch tap on the M3U button opens the M3U form`() {
        setStartScreen()

        compose.onNodeWithTag("btn_add_m3u").performTouchInput { click() }

        compose.onNodeWithTag("field_m3u_url").assertExists()
        compose.onNodeWithTag("field_name").assertExists()
        compose.onNodeWithTag("btn_save").assertExists()
    }

    @Test
    fun `dpad center on the M3U button opens the M3U form`() {
        setStartScreen()

        compose.onNodeWithTag("btn_add_m3u").requestFocus()
        compose.onNodeWithTag("btn_add_m3u").performKeyInput { pressKey(Key.DirectionCenter) }

        compose.onNodeWithTag("field_m3u_url").assertExists()
    }

    @Test
    fun `touch tap on the Xtream button opens the Xtream form with all fields and actions`() {
        setStartScreen()

        compose.onNodeWithTag("btn_add_xtream").performTouchInput { click() }

        compose.onNodeWithTag("field_xtream_server").assertExists()
        compose.onNodeWithTag("field_xtream_username").assertExists()
        compose.onNodeWithTag("field_xtream_password").assertExists()
        compose.onNodeWithTag("field_xtream_name").assertExists()
        // Regression guard: the action row must stay on screen on a 720p TV layout.
        compose.onNodeWithTag("btn_connect").assertIsDisplayed()
        compose.onNodeWithTag("btn_save").assertIsDisplayed()
        compose.onNodeWithTag("btn_cancel").assertIsDisplayed()
    }

    @Test
    fun `dpad center on the Xtream button opens the Xtream form`() {
        setStartScreen()

        compose.onNodeWithTag("btn_add_xtream").requestFocus()
        compose.onNodeWithTag("btn_add_xtream").performKeyInput { pressKey(Key.DirectionCenter) }

        compose.onNodeWithTag("field_xtream_server").assertExists()
    }

    @Test
    fun `touch tap on the demo button opens the channel view`() {
        setStartScreen()

        compose.onNodeWithTag("btn_demo").performTouchInput { click() }

        compose.runOnIdle { assertEquals(1, demoOpenCount) }
    }

    @Test
    fun `saving the M3U form stores the source and closes the form`() {
        setStartScreen()

        compose.onNodeWithTag("btn_add_m3u").performTouchInput { click() }
        compose.onNodeWithTag("field_m3u_url").requestFocus()
        compose.onNodeWithTag("field_m3u_url").performTextInput("https://example.com/list.m3u")
        compose.onNodeWithTag("btn_save").performTouchInput { click() }

        compose.runOnIdle {
            assertEquals(1, saved.size)
            assertEquals("https://example.com/list.m3u", saved.single().url)
            assertEquals(SourceType.M3U, saved.single().type)
        }
        compose.onNodeWithTag("btn_save").assertDoesNotExist()
        compose.onNodeWithText("M3U-spellista").assertExists()
    }

    @Test
    fun `saving without a URL shows a validation error and saves nothing`() {
        setStartScreen()

        compose.onNodeWithTag("btn_add_m3u").performTouchInput { click() }
        compose.onNodeWithTag("btn_save").performTouchInput { click() }

        compose.onNodeWithText("Ange en URL.").assertExists()
        compose.runOnIdle { assertTrue(saved.isEmpty()) }
    }

    @Test
    fun `an M3U address that is not a URL is refused with a concrete hint`() {
        setStartScreen()

        compose.onNodeWithTag("btn_add_m3u").performTouchInput { click() }
        compose.onNodeWithTag("field_m3u_url").requestFocus()
        compose.onNodeWithTag("field_m3u_url").performTextInput("hej")
        compose.onNodeWithTag("btn_save").performTouchInput { click() }

        compose.onNodeWithText("Ange en giltig adress", substring = true).assertExists()
        compose.onNodeWithTag("field_m3u_url").assertExists()
        compose.runOnIdle { assertTrue(saved.isEmpty()) }
    }

    @Test
    fun `an M3U address with a non http scheme is refused`() {
        setStartScreen()

        compose.onNodeWithTag("btn_add_m3u").performTouchInput { click() }
        compose.onNodeWithTag("field_m3u_url").requestFocus()
        compose.onNodeWithTag("field_m3u_url").performTextInput("ftp://example.com/list.m3u")
        compose.onNodeWithTag("btn_save").performTouchInput { click() }

        compose.onNodeWithText("Ange en giltig adress", substring = true).assertExists()
        compose.runOnIdle { assertTrue(saved.isEmpty()) }
    }

    @Test
    fun `an M3U https address with a port, path and query parameters is saved unchanged`() {
        val address =
            "https://panel.example:8080/get.php?username=qa&password=secret&type=m3u_plus&output=ts"
        setStartScreen()

        compose.onNodeWithTag("btn_add_m3u").performTouchInput { click() }
        compose.onNodeWithTag("field_m3u_url").requestFocus()
        compose.onNodeWithTag("field_m3u_url").performTextInput(address)
        compose.onNodeWithTag("btn_save").performTouchInput { click() }

        compose.runOnIdle {
            assertEquals(1, saved.size)
            assertEquals(address, saved.single().url)
        }
        compose.onNodeWithTag("btn_save").assertDoesNotExist()
    }

    @Test
    fun `cancel closes the Xtream form without saving`() {
        setStartScreen()

        compose.onNodeWithTag("btn_add_xtream").performTouchInput { click() }
        compose.onNodeWithTag("btn_cancel").performTouchInput { click() }

        compose.onNodeWithTag("field_xtream_server").assertDoesNotExist()
        compose.runOnIdle { assertTrue(saved.isEmpty()) }
    }
}
