package com.northstream.tv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.data.xtream.XtreamException
import com.northstream.tv.ui.sources.SourcesScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Login form behaviour: validation, hidden password, connect verification and saving.
 * The connection tester is a fake; no network and no real credentials are involved.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class XtreamLoginDialogTest {

    @get:Rule
    val compose = createComposeRule()

    private val saved = mutableListOf<PlaylistSource>()
    private var connectCalls = 0

    private val account = XtreamAccount(
        username = "testuser",
        status = "Active",
        isActive = true,
        maxConnections = 2,
        activeConnections = 1,
        allowedOutputFormats = listOf("m3u8", "ts"),
        expiresAtMillis = 1790000000L * 1000,
    )

    private fun host(tester: XtreamConnectionTester) {
        compose.setContent {
            NorthStreamTheme {
                var sources by remember { mutableStateOf(emptyList<PlaylistSource>()) }
                SourcesScreen(
                    sources = sources,
                    connectionTester = tester,
                    onOpenSource = {},
                    onOpenDemo = {},
                    onSaveSource = { source ->
                        saved += source
                        sources = sources + source
                    },
                    onDeleteSource = {},
                )
            }
        }
    }

    private fun openDialog() {
        compose.onNodeWithTag("btn_add_xtream").performTouchInput { click() }
    }

    private fun fillForm(
        server: String = "panel.example:8080",
        username: String = "testuser",
        password: String = "synthetic-pass",
    ) {
        compose.onNodeWithTag("field_xtream_server").requestFocus()
        compose.onNodeWithTag("field_xtream_server").performTextInput(server)
        compose.onNodeWithTag("field_xtream_username").requestFocus()
        compose.onNodeWithTag("field_xtream_username").performTextInput(username)
        compose.onNodeWithTag("field_xtream_password").requestFocus()
        compose.onNodeWithTag("field_xtream_password").performTextInput(password)
    }

    @Test
    fun `password is masked by default and can be revealed`() {
        host(XtreamConnectionTester { account })
        openDialog()
        fillForm()

        assertTrue(
            "password must not be rendered in clear text by default",
            compose.onAllNodesWithText("synthetic-pass").fetchSemanticsNodes().isEmpty(),
        )

        compose.onNodeWithTag("btn_toggle_password").performTouchInput { click() }

        assertFalse(
            "the explicit reveal toggle should show the password",
            compose.onAllNodesWithText("synthetic-pass").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun `empty form shows field errors and connects to nothing`() {
        host(XtreamConnectionTester { account })
        openDialog()

        compose.onNodeWithTag("btn_connect").performTouchInput { click() }

        compose.onNodeWithText("Ange serveradress, t.ex. http://panel.example:8080.").assertExists()
        compose.onNodeWithText("Ange användarnamn.").assertExists()
        compose.onNodeWithText("Ange lösenord.").assertExists()
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `invalid server address is rejected with a clear message`() {
        host(XtreamConnectionTester { account })
        openDialog()
        fillForm(server = "ftp://panel.example")

        compose.onNodeWithTag("btn_connect").performTouchInput { click() }

        compose.onNodeWithText("Ogiltig serveradress", substring = true).assertExists()
    }

    @Test
    fun `connect verifies the account and shows its status`() {
        host(XtreamConnectionTester {
            connectCalls++
            account
        })
        openDialog()
        fillForm(server = "http://panel.example:8080/")

        compose.onNodeWithTag("btn_connect").performTouchInput { click() }

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Ansluten", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("Ansluten", substring = true).assertExists()
        compose.onNodeWithText("format: m3u8, ts", substring = true).assertExists()
        compose.onNodeWithText("1/2", substring = true).assertExists()
        assertEquals(1, connectCalls)
        assertTrue("connect must not save the profile", saved.isEmpty())
    }

    @Test
    fun `connect with a D-pad press works as well as a touch`() {
        host(XtreamConnectionTester { account })
        openDialog()
        fillForm()

        compose.onNodeWithTag("btn_connect").requestFocus()
        compose.onNodeWithTag("btn_connect").performKeyInput { pressKey(Key.DirectionCenter) }

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Ansluten", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun `failed connection shows the server's reason`() {
        host(XtreamConnectionTester {
            throw XtreamException(UserMessage(R.string.error_login_failed))
        })
        openDialog()
        fillForm()

        compose.onNodeWithTag("btn_connect").performTouchInput { click() }

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Inloggningen misslyckades", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("Inloggningen misslyckades", substring = true).assertExists()
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `saving stores a normalised profile with the typed credentials`() {
        host(XtreamConnectionTester { account })
        openDialog()
        fillForm(server = "panel.example:8080/")

        compose.onNodeWithTag("btn_save").performTouchInput { click() }

        compose.runOnIdle {
            assertEquals(1, saved.size)
            val source = saved.single()
            assertEquals(SourceType.XTREAM, source.type)
            assertEquals("http://panel.example:8080", source.url)
            assertEquals("testuser", source.username)
            assertEquals("synthetic-pass", source.password)
            assertEquals("Xtream · testuser", source.name)
        }
        compose.onNodeWithTag("btn_save").assertDoesNotExist()
        compose.onNodeWithText("Xtream · testuser").assertExists()
    }

    @Test
    fun `connected formats are stored on the saved profile`() {
        host(XtreamConnectionTester { account })
        openDialog()
        fillForm()

        compose.onNodeWithTag("btn_connect").performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Ansluten", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithTag("btn_save").performTouchInput { click() }

        compose.runOnIdle {
            assertEquals(listOf("m3u8", "ts"), saved.single().outputFormats)
        }
    }
}
