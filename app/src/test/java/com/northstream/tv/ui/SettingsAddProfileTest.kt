package com.northstream.tv.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.mobile.NorthStreamMobileApp
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 12.5 B: a second profile is added from settings, on the television and on the phone.
 *
 * The forms are the start screen's own (`XtreamLoginDialog`, `M3uSourceDialog`), so this drives the
 * real validation and the real save: the profile lands in `SourceStore`, the viewer stays in
 * settings, and nothing is opened by itself. Both platforms are covered because the two settings
 * screens are separate composables.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class SettingsAddProfileTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private lateinit var container: AppContainer
    private lateinit var scenario: ActivityScenario<ComponentActivity>

    private val profile = PlaylistSource(
        id = "p_one",
        name = "Vardagsrummet",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    @Before
    fun setUp() {
        context.getSharedPreferences("northstream_sources", Context.MODE_PRIVATE)
            .edit().clear().commit()
        container = AppContainer(context, cipher)
        container.sourceStore.save(profile)
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
    }

    @After
    fun tearDown() {
        scenario.close()
    }

    /** The app starts in the library (one profile) and opens settings from there. */
    private fun startTelevisionInSettings() {
        scenario.onActivity { activity ->
            activity.setContent {
                NorthStreamTheme { NorthStreamApp(container, autoOpenSingleProfile = true) }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("rail_settings").performTouchInput { click() }
        compose.waitForIdle()
    }

    private fun startPhoneInSettings() {
        scenario.onActivity { activity ->
            activity.setContent {
                NorthStreamMobileTheme {
                    NorthStreamMobileApp(container, autoOpenSingleProfile = true)
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("mobile_open_settings").performTouchInput { click() }
        compose.waitForIdle()
    }

    private fun type(tag: String, text: String) {
        compose.onNodeWithTag(tag).requestFocus()
        compose.onNodeWithTag(tag).performTextInput(text)
    }

    private fun storedProfiles(): List<PlaylistSource> = container.sourceStore.load()

    // --- television ------------------------------------------------------------

    @Test
    fun `settings offers both add forms on the television`() {
        startTelevisionInSettings()

        compose.onNodeWithTag("btn_add_profile_xtream").assertExists()
        compose.onNodeWithTag("btn_add_profile_m3u").assertExists()
        // The existing way out of a profile is still there, untouched.
        compose.onNodeWithTag("btn_delete_profile").assertExists()
        compose.onNodeWithTag("btn_edit_profile").assertExists()
    }

    @Test
    fun `adding an m3u profile from the television settings stays in settings`() {
        startTelevisionInSettings()

        compose.onNodeWithTag("btn_add_profile_m3u").performTouchInput { click() }
        compose.waitForIdle()
        type("field_m3u_url", "http://panel.example:8080/list.m3u")
        compose.onNodeWithTag("btn_save").performTouchInput { click() }
        compose.waitForIdle()

        val stored = storedProfiles()
        assertEquals("the profile was stored", 2, stored.size)
        assertEquals(
            "the M3U form stores an M3U profile",
            SourceType.M3U,
            stored.first { it.id != profile.id }.type,
        )
        // Still in settings, with the confirmation, and the open profile is still the one opened.
        compose.onNodeWithTag("btn_add_profile_m3u").assertExists()
        compose.onNodeWithTag("profile_added_note").assertExists()
        compose.onNodeWithTag("rail_live").assertExists()

        // Going back shows both cards, and the new one is not opened by itself.
        compose.onNodeWithTag("btn_back").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_add_xtream").assertExists()
        compose.onNodeWithTag("source_${profile.id}").assertExists()
        compose.onNodeWithTag("rail_live").assertDoesNotExist()
        assertEquals("two cards are offered", 2, storedProfiles().size)
    }

    @Test
    fun `adding an xtream profile from the television settings does not open it`() {
        startTelevisionInSettings()

        compose.onNodeWithTag("btn_add_profile_xtream").performTouchInput { click() }
        compose.waitForIdle()
        type("field_xtream_server", "panel.example:8080")
        type("field_xtream_username", "seconduser")
        type("field_xtream_password", "synthetic-pass")
        compose.onNodeWithTag("btn_save").performTouchInput { click() }
        compose.waitForIdle()

        val stored = storedProfiles()
        assertEquals(2, stored.size)
        val added = stored.first { it.id != profile.id }
        assertEquals(SourceType.XTREAM, added.type)
        assertEquals("seconduser", added.username)

        // The viewer stays in settings: the workspace on screen is still the first profile's.
        compose.onNodeWithTag("profile_added_note").assertExists()
        compose.onNodeWithTag("rail_live").assertExists()
        compose.onNodeWithTag("btn_add_xtream").assertDoesNotExist()
    }

    // --- phone -----------------------------------------------------------------

    /** MYTV-layout: settings -> Innehållskällor -> plus menu. */
    private fun openPhoneSourceManager() {
        compose.onNodeWithTag("mobile_settings").assertExists()
        compose.onNodeWithTag("mytv_settings_sources").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag("mytv_sources").assertExists()
        compose.onNodeWithTag("mytv_sources_add").performTouchInput { click() }
        compose.waitForIdle()
    }

    @Test
    @Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
    fun `adding an m3u profile from the phone settings stays in settings`() {
        startPhoneInSettings()
        openPhoneSourceManager()

        // The plus menu is a merged popup: its items are found in the unmerged tree.
        compose.onNodeWithTag("btn_add_profile_m3u", useUnmergedTree = true)
            .performTouchInput { click() }
        compose.waitForIdle()
        type("field_m3u_url", "http://panel.example:8080/list.m3u")
        compose.onNodeWithTag("btn_save").performTouchInput { click() }
        compose.waitForIdle()

        assertEquals(2, storedProfiles().size)
        // Still in the source manager under settings, with the confirmation.
        compose.onNodeWithTag("profile_added_note").assertExists()
        compose.onNodeWithTag("mytv_sources").assertExists()
        compose.onNodeWithTag("source_${profile.id}").assertExists()
    }

    @Test
    @Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
    fun `adding an xtream profile from the phone settings does not open it`() {
        startPhoneInSettings()
        openPhoneSourceManager()

        compose.onNodeWithTag("btn_add_profile_xtream", useUnmergedTree = true)
            .performTouchInput { click() }
        compose.waitForIdle()
        type("field_xtream_server", "panel.example:8080")
        type("field_xtream_username", "seconduser")
        type("field_xtream_password", "synthetic-pass")
        compose.onNodeWithTag("btn_save").performTouchInput { click() }
        compose.waitForIdle()

        assertEquals(2, storedProfiles().size)
        compose.onNodeWithTag("profile_added_note").assertExists()
        compose.onNodeWithTag("mytv_sources").assertExists()
        // The added profile was not opened: the add form closed and the manager is still shown.
        compose.onNodeWithTag("field_xtream_server").assertDoesNotExist()
    }
}
