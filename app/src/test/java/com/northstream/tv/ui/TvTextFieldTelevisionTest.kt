package com.northstream.tv.ui

import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.sources.M3uSourceDialog
import com.northstream.tv.ui.sources.XtreamLoginDialog
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Counts the explicit keyboard requests, so a test can tell typing from focus. */
private class CountingKeyboard : SoftwareKeyboardController {
    var shows = 0
    var hides = 0

    override fun show() {
        shows++
    }

    override fun hide() {
        hides++
    }
}

/**
 * Fas 12.9.3A: a television text field takes the focus without opening the keyboard.
 *
 * The field is read-only until OK/Enter, so the focus can walk past it; OK turns typing on and
 * opens the keyboard. A phone keeps the old behaviour, which the second class checks.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class TvTextFieldTelevisionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val keyboard = CountingKeyboard()
    private var editing = false

    @Before
    fun makeItATelevision() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
    }

    private fun field(
        up: FocusRequester? = null,
        down: FocusRequester? = null,
        tag: String = "field",
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                NorthStreamTheme {
                    TvTextField(
                        value = "",
                        onValueChange = {},
                        label = "Filter groups",
                        upFocus = up,
                        downFocus = down,
                        onEditingChange = { editing = it },
                        modifier = Modifier.testTag(tag),
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `a television field takes the focus without asking for the keyboard`() {
        field()

        compose.onNodeWithTag("field").requestFocus()
        compose.waitForIdle()

        compose.onNodeWithTag("field").assertIsFocused()
        assertEquals("focus alone must not open the keyboard", 0, keyboard.shows)
        assertFalse("the field must not be in typing mode yet", editing)
    }

    @Test
    fun `OK opens the keyboard on a television field`() {
        field()
        compose.onNodeWithTag("field").requestFocus()
        compose.waitForIdle()

        compose.onNodeWithTag("field").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()

        assertEquals("OK must ask for the keyboard", 1, keyboard.shows)
        assertTrue("OK must turn typing on", editing)
    }

    @Test
    fun `Enter opens the keyboard too`() {
        field()
        compose.onNodeWithTag("field").requestFocus()
        compose.waitForIdle()

        compose.onNodeWithTag("field").performKeyInput { pressKey(Key.Enter) }
        compose.waitForIdle()

        assertEquals(1, keyboard.shows)
        assertTrue(editing)
    }

    @Test
    fun `leaving the field ends typing`() {
        compose.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                NorthStreamTheme {
                    Column {
                        TvTextField(
                            value = "",
                            onValueChange = {},
                            label = "Filter groups",
                            onEditingChange = { editing = it },
                            modifier = Modifier.testTag("field"),
                        )
                        TvButton(
                            label = "All groups",
                            onClick = {},
                            modifier = Modifier.testTag("below"),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("field").requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag("field").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertTrue(editing)

        // The next visit must start read-only again: the keyboard may not come back by itself.
        compose.onNodeWithTag("below").requestFocus()
        compose.waitForIdle()

        assertFalse("a field that lost the focus must not stay in typing mode", editing)
        assertEquals("leaving the field must not ask for the keyboard", 1, keyboard.shows)
    }

    @Test
    fun `UP and DOWN leave the field for the named neighbours`() {
        val upFocus = FocusRequester()
        val downFocus = FocusRequester()
        compose.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                NorthStreamTheme {
                    Column {
                        TvButton(
                            label = "Channel down",
                            onClick = {},
                            modifier = Modifier.focusRequester(upFocus).testTag("up"),
                        )
                        TvTextField(
                            value = "",
                            onValueChange = {},
                            label = "Filter groups",
                            upFocus = upFocus,
                            downFocus = downFocus,
                            modifier = Modifier.testTag("field"),
                        )
                        TvButton(
                            label = "All groups",
                            onClick = {},
                            modifier = Modifier.focusRequester(downFocus).testTag("down"),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("field").requestFocus()
        compose.waitForIdle()

        compose.onNodeWithTag("field").performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNodeWithTag("up").assertIsFocused()

        compose.onNodeWithTag("field").requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag("field").performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithTag("down").assertIsFocused()

        assertEquals("walking past the field must not open the keyboard", 0, keyboard.shows)
    }

    @Test
    fun `the M3U form does not open the keyboard on focus`() {
        compose.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                NorthStreamTheme {
                    M3uSourceDialog(onDismiss = {}, onSave = {})
                }
            }
        }
        compose.waitForIdle()

        // A read-only field is what keeps the keyboard away: the form opens with the field
        // focused, and the field cannot type until OK turns it on.
        compose.onNodeWithTag("field_m3u_url")
            .assertIsFocused()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.IsEditable, false))
    }

    @Test
    fun `the Xtream form does not open the keyboard on focus`() {
        val account = XtreamAccount(
            username = "tvtest",
            status = "Active",
            isActive = true,
            maxConnections = 1,
            activeConnections = 0,
            allowedOutputFormats = listOf("m3u8"),
        )
        compose.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                NorthStreamTheme {
                    XtreamLoginDialog(
                        connectionTester = XtreamConnectionTester { account },
                        onDismiss = {},
                        onSave = {},
                    )
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("field_xtream_server")
            .assertIsFocused()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.IsEditable, false))
    }
}

/** The phone keeps the behaviour phase 12.9.2 approved: focus opens the keyboard at once. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class TvTextFieldPhoneTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val keyboard = CountingKeyboard()

    @Test
    fun `a phone field still opens the keyboard on focus`() {
        compose.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                NorthStreamTheme {
                    TvTextField(
                        value = "",
                        onValueChange = {},
                        label = "Server address",
                        modifier = Modifier.testTag("field"),
                    )
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("field").requestFocus()
        compose.waitForIdle()

        compose.onNodeWithTag("field").assertIsFocused()
        assertEquals("the phone keeps opening the keyboard on focus", 1, keyboard.shows)
    }

    @Test
    fun `the phone Xtream form still opens the keyboard on focus`() {
        val account = XtreamAccount(
            username = "tvtest",
            status = "Active",
            isActive = true,
            maxConnections = 1,
            activeConnections = 0,
            allowedOutputFormats = listOf("m3u8"),
        )
        compose.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                NorthStreamTheme {
                    XtreamLoginDialog(
                        connectionTester = XtreamConnectionTester { account },
                        onDismiss = {},
                        onSave = {},
                    )
                }
            }
        }
        compose.waitForIdle()

        // The phone form keeps the field editable from the first frame, which is what opens the
        // keyboard there; phase 12.9.2 approved that behaviour.
        compose.onNodeWithTag("field_xtream_server")
            .assertIsFocused()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.IsEditable, true))
    }
}
