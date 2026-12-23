package com.northstream.tv.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.northstream.tv.R
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.sources.XtreamLoginDialog
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Fas 12.9.2: the Xtream form at enlarged system text, in a window as short as the keyboard leaves
 * it.
 *
 * A Compose `Dialog` gets a zero-sized window under Robolectric, so nothing here says anything
 * about where the keyboard sits or whether the buttons happen to be inside the visible area on a
 * device - those checks were done on the emulator and are recorded in `artifacts/phase-12.9.2/`.
 * What these tests *do* prove is real: the nodes exist and stay clickable at 1.5x and 2x text, the
 * short window keeps the action row in the layout, the fields keep exactly the text that was typed
 * into them, and a validation error is reported as its own message without being confused with a
 * connection that threw.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class XtreamDialogImeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val account = XtreamAccount(
        username = "tvtest",
        status = "Active",
        isActive = true,
        maxConnections = 1,
        activeConnections = 0,
        allowedOutputFormats = listOf("m3u8", "ts"),
    )

    private fun setDialog(
        fontScale: Float = 1f,
        tester: XtreamConnectionTester = XtreamConnectionTester { account },
        onSave: (PlaylistSource) -> Unit = {},
    ) {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = base.density, fontScale = fontScale),
            ) {
                NorthStreamTheme {
                    XtreamLoginDialog(
                        connectionTester = tester,
                        onDismiss = {},
                        onSave = onSave,
                    )
                }
            }
        }
    }

    private fun fillServerAndUser() {
        composeRule.onNodeWithTag("field_xtream_server")
            .performTextReplacement("http://10.0.2.2:8089")
        composeRule.onNodeWithTag("field_xtream_username").performTextReplacement("tvtest")
        composeRule.onNodeWithTag("field_xtream_password").performTextReplacement("tvtest")
    }

    private fun assertName(value: String) {
        composeRule.onNodeWithTag("field_xtream_name").assertTextEquals(value)
    }

    private fun assertServer(value: String) {
        composeRule.onNodeWithTag("field_xtream_server").performScrollTo().assertTextEquals(value)
    }

    private fun assertUsername(value: String) {
        composeRule.onNodeWithTag("field_xtream_username").performScrollTo().assertTextEquals(value)
    }

    /**
     * The password field is masked by `PasswordVisualTransformation`, so its semantics text is the
     * mask itself. The length is what proves the characters are still there.
     */
    private fun assertPasswordMasked(length: Int) {
        composeRule.onNodeWithTag("field_xtream_password")
            .performScrollTo()
            .assertTextEquals("\u2022".repeat(length))
    }

    private fun title() = composeRule.activity.getString(R.string.login_add_title)

    private fun serverRequired() =
        composeRule.activity.getString(R.string.validation_server_required)

    private fun connectFailed() =
        composeRule.activity.getString(R.string.login_connect_failed)

    @Test
    fun titleAndActionsStayReachableAtOneAndAHalfText() {
        setDialog(fontScale = 1.5f)

        composeRule.onNodeWithText(title()).assertExists()
        composeRule.onNodeWithTag("btn_cancel").assertExists().assertHasClickAction()
        composeRule.onNodeWithTag("btn_save").assertExists().assertHasClickAction()
        composeRule.onNodeWithTag("btn_connect").assertExists().assertHasClickAction()
    }

    @Test
    fun titleAndActionsStayReachableAtDoubleText() {
        setDialog(fontScale = 2f)

        composeRule.onNodeWithText(title()).assertExists()
        composeRule.onNodeWithTag("btn_cancel").assertExists().assertHasClickAction()
        composeRule.onNodeWithTag("btn_save").assertExists().assertHasClickAction()
        composeRule.onNodeWithTag("btn_connect").assertExists().assertHasClickAction()
    }

    /**
     * A shorter window (what the keyboard leaves behind) must leave the action row in the tree, not
     * push it out of the composition: the fields scroll, the buttons do not.
     */
    @Test
    @Config(qualifiers = "sv-w411dp-h420dp")
    fun actionsStayInTheLayoutInAShortWindowAtDoubleText() {
        setDialog(fontScale = 2f)

        composeRule.onNodeWithText(title()).assertExists()
        composeRule.onNodeWithTag("btn_save").assertExists().assertHasClickAction()
        composeRule.onNodeWithTag("btn_cancel").assertExists().assertHasClickAction()
        composeRule.onNodeWithTag("field_xtream_password").performScrollTo()
    }

    /** Every field keeps exactly the characters that were typed into it. */
    @Test
    fun fieldsKeepTheTypedTextAtDoubleText() {
        setDialog(fontScale = 2f)

        composeRule.onNodeWithTag("field_xtream_name").performTextReplacement("Min profil")
        composeRule.onNodeWithTag("field_xtream_password").performScrollTo()
        composeRule.onNodeWithTag("field_xtream_password").performTextInput("hemligt")
        composeRule.onNodeWithTag("field_xtream_password")
            .assertTextEquals("\u2022".repeat("hemligt".length))
        assertName("Min profil")

        fillServerAndUser()
        assertServer("http://10.0.2.2:8089")
        assertUsername("tvtest")
        assertPasswordMasked("tvtest".length)
    }

    /**
     * A validation error is its own message on the field, not a connection failure: the checker was
     * never called, and the banner that reports a thrown check must stay absent.
     */
    @Test
    fun validationErrorShowsItsOwnTextAndKeepsEveryValue() {
        var checks = 0
        setDialog(
            tester = XtreamConnectionTester {
                checks++
                account
            },
        )

        composeRule.onNodeWithTag("field_xtream_name").performTextReplacement("Min profil")
        composeRule.onNodeWithTag("field_xtream_username").performTextReplacement("tvtest")
        composeRule.onNodeWithTag("field_xtream_password").performTextReplacement("tvtest")
        // The server field is left empty on purpose.
        composeRule.onNodeWithTag("btn_save").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(serverRequired()).assertExists()
        assertEquals("valideringen ska stoppa anropet innan det görs", 0, checks)
        assertEquals(
            "ett valideringsfel får inte se ut som ett anslutningsfel",
            0,
            composeRule.onAllNodesWithText(connectFailed()).fetchSemanticsNodes().size,
        )
        assertName("Min profil")
        assertUsername("tvtest")
        assertPasswordMasked("tvtest".length)
        assertServer("")
    }

    /** A checker that throws is reported as a connection failure, and no value is lost. */
    @Test
    fun throwingCheckShowsTheConnectErrorAndKeepsEveryValue() {
        setDialog(
            fontScale = 2f,
            tester = XtreamConnectionTester { throw IllegalStateException("mock: no route") },
        )

        composeRule.onNodeWithTag("field_xtream_name").performTextReplacement("Min profil")
        fillServerAndUser()

        composeRule.onNodeWithTag("btn_connect").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(connectFailed()).assertExists()
        assertEquals(
            "ett kastat anrop är inte ett valideringsfel",
            0,
            composeRule.onAllNodesWithText(serverRequired()).fetchSemanticsNodes().size,
        )
        assertName("Min profil")
        assertServer("http://10.0.2.2:8089")
        assertUsername("tvtest")
        assertPasswordMasked("tvtest".length)
        composeRule.onNodeWithTag("btn_save").assertExists().assertHasClickAction()
    }

    @Test
    fun saveKeepsTheTypedValuesInTheStoredProfile() {
        var saved: PlaylistSource? = null
        setDialog(onSave = { saved = it })

        composeRule.onNodeWithTag("field_xtream_name").performTextReplacement("Min profil")
        fillServerAndUser()
        composeRule.onNodeWithTag("btn_save").performClick()
        composeRule.waitForIdle()

        val stored = requireNotNull(saved) { "Spara ska lämna en profil" }
        assertEquals("Min profil", stored.name)
        assertEquals("http://10.0.2.2:8089", stored.url)
        assertEquals("tvtest", stored.username)
        assertEquals("tvtest", stored.password)
    }
}
