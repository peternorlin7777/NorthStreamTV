package com.northstream.tv.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.mobile.NorthStreamMobileApp
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 12.5 A: where the app starts, with profiles on the device.
 *
 * The real shells are driven with a real [AppContainer]: zero profiles show the welcome screen, one
 * profile opens straight away on a cold start (to the destination its card would give), two or more
 * show the list, and the list is always reachable and stays reachable afterwards.
 *
 * The `autoOpenSingleProfile` flag is what `MainActivity` computes (`savedInstanceState == null`),
 * and the tests pass it explicitly: it is the shell's decision that is under test. That one line in
 * the activity is not drivable from here - see docs/phase-12.5-report.md.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class SingleProfileStartTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** The real cipher never runs in a test, and no keystore is needed. */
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

    private val second = profile.copy(id = "p_two", name = "Sovrummet")

    private val m3uProfile = PlaylistSource(
        id = "p_list",
        name = "Testlista",
        type = SourceType.M3U,
        url = "http://panel.example:8080/list.m3u",
    )

    @Before
    fun setUp() {
        // "No profiles yet" must mean exactly that, whatever the previous test wrote.
        context.getSharedPreferences("northstream_sources", Context.MODE_PRIVATE)
            .edit().clear().commit()
        container = AppContainer(context, cipher)
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
    }

    @After
    fun tearDown() {
        scenario.close()
    }

    private fun startTelevision(autoOpenSingleProfile: Boolean = true) {
        scenario.onActivity { activity ->
            activity.setContent {
                NorthStreamTheme {
                    NorthStreamApp(container, autoOpenSingleProfile = autoOpenSingleProfile)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun startPhone(autoOpenSingleProfile: Boolean = true) {
        scenario.onActivity { activity ->
            activity.setContent {
                NorthStreamMobileTheme {
                    NorthStreamMobileApp(container, autoOpenSingleProfile = autoOpenSingleProfile)
                }
            }
        }
        compose.waitForIdle()
    }

    /** What the app shows when it does *not* open a profile: the welcome screen and the list. */
    private fun assertProfileList() {
        compose.onNodeWithTag("btn_add_xtream").assertExists()
        compose.onNodeWithTag("btn_add_m3u").assertExists()
    }

    private fun assertNoProfileList() {
        compose.onNodeWithTag("btn_add_xtream").assertDoesNotExist()
        compose.onNodeWithTag("btn_add_m3u").assertDoesNotExist()
    }

    private fun assertTelevisionLibrary() {
        assertNoProfileList()
        compose.onNodeWithTag("rail_live").assertExists()
        // The rail's way back to the profile list.
        compose.onNodeWithTag("btn_back").assertExists()
    }

    private fun assertPhoneLibrary() {
        assertNoProfileList()
        compose.onNodeWithTag("mobile_open_settings").assertExists()
    }

    // --- zero profiles ---------------------------------------------------------

    @Test
    fun `an empty install starts on the welcome screen`() {
        startTelevision()

        assertProfileList()
        assertTrue(
            "the empty list explains how to add a profile",
            compose.onAllNodesWithText(context.getString(R.string.sources_empty))
                .fetchSemanticsNodes().isNotEmpty(),
        )
        compose.onNodeWithTag("rail_live").assertDoesNotExist()
    }

    @Test
    fun `the first start after installation shows the setup, never a profile`() {
        assertEquals("the install is empty", 0, container.sourceStore.load().size)

        startTelevision()

        assertProfileList()
        assertEquals("nothing was created by the start", 0, container.sourceStore.load().size)
    }

    // --- exactly one profile ---------------------------------------------------

    @Test
    fun `one xtream profile opens straight into the library`() {
        container.sourceStore.save(profile)

        startTelevision()

        assertTelevisionLibrary()
        compose.onNodeWithTag("source_${profile.id}").assertDoesNotExist()
    }

    @Test
    fun `one m3u profile opens the browser it would have been clicked into`() {
        container.sourceStore.save(m3uProfile)

        startTelevision()

        assertNoProfileList()
        compose.onNodeWithTag("btn_browse_favorites").assertExists()
        compose.onNodeWithTag("rail_live").assertDoesNotExist()
    }

    @Test
    fun `a cold restart opens the only profile again`() {
        container.sourceStore.save(profile)

        startTelevision()
        assertTelevisionLibrary()

        // A new cold start: the activity is recreated and the shell decides again.
        scenario.recreate()
        startTelevision()
        assertTelevisionLibrary()
    }

    @Test
    fun `a recreation is not a cold start and shows the profile list`() {
        container.sourceStore.save(profile)

        startTelevision()
        assertTelevisionLibrary()

        // What MainActivity does when the activity is restored: no saved state → no auto-open.
        scenario.recreate()
        startTelevision(autoOpenSingleProfile = false)

        assertProfileList()
        compose.onNodeWithTag("source_${profile.id}").assertExists()
    }

    @Test
    fun `back from the auto-opened profile shows the list and stays there`() {
        container.sourceStore.save(profile)
        startTelevision()
        assertTelevisionLibrary()

        compose.onNodeWithTag("btn_back").performTouchInput { click() }
        compose.waitForIdle()

        assertProfileList()
        compose.onNodeWithTag("source_${profile.id}").assertExists()
        // The list is a destination, not a stop on the way back into the profile.
        compose.onNodeWithTag("rail_live").assertDoesNotExist()
    }

    // --- two or more profiles --------------------------------------------------

    @Test
    fun `two profiles start on the list and both cards are offered`() {
        container.sourceStore.save(profile)
        container.sourceStore.save(second)

        startTelevision()

        assertProfileList()
        compose.onNodeWithTag("source_${profile.id}").assertExists()
        compose.onNodeWithTag("source_${second.id}").assertExists()
        compose.onNodeWithTag("rail_live").assertDoesNotExist()
    }

    // --- a profile leaving -----------------------------------------------------

    @Test
    fun `deleting the only profile returns to the welcome screen and its data is gone`() {
        container.sourceStore.save(profile)
        startTelevision()
        assertTelevisionLibrary()

        compose.onNodeWithTag("rail_settings").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_delete_profile").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_confirm_delete").performTouchInput { click() }
        compose.waitForIdle()

        assertProfileList()
        assertTrue("the profile is gone", container.sourceStore.load().isEmpty())
        compose.onNodeWithTag("rail_live").assertDoesNotExist()
    }

    @Test
    fun `deleting one of two profiles lands on the list instead of the remaining one`() {
        container.sourceStore.save(profile)
        container.sourceStore.save(second)
        startTelevision(autoOpenSingleProfile = false)

        compose.onNodeWithTag("source_${profile.id}").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag("rail_settings").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_delete_profile").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag("btn_confirm_delete").performTouchInput { click() }
        compose.waitForIdle()

        // The remaining profile must not be opened by itself: the list is the safe landing place.
        assertProfileList()
        compose.onNodeWithTag("source_${second.id}").assertExists()
        compose.onNodeWithTag("rail_live").assertDoesNotExist()
        assertEquals(listOf(second.id), container.sourceStore.load().map { it.id })
    }

    // --- the phone -------------------------------------------------------------

    @Test
    @Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
    fun `one profile opens straight into the phone library`() {
        container.sourceStore.save(profile)

        startPhone()

        assertPhoneLibrary()
    }

    @Test
    @Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
    fun `two profiles keep the phone on the profile list`() {
        container.sourceStore.save(profile)
        container.sourceStore.save(second)

        startPhone()

        assertProfileList()
        compose.onNodeWithTag("source_${profile.id}").assertExists()
        compose.onNodeWithTag("source_${second.id}").assertExists()
    }

    @Test
    @Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
    fun `system back from the auto-opened phone profile shows the list`() {
        container.sourceStore.save(profile)
        startPhone()
        assertPhoneLibrary()

        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertProfileList()
        compose.onNodeWithTag("source_${profile.id}").assertExists()
        compose.onNodeWithTag("mobile_open_settings").assertDoesNotExist()
    }
}
