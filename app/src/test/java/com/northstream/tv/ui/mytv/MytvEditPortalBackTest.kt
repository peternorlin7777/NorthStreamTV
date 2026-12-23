package com.northstream.tv.ui.mytv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.mobile.NorthStreamMobileApp
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * System Back in "Redigera portal" must close the form, not the app - both inside the workspace
 * and in the edit overlay on the profile list. A saved edit says "uppdaterades", not "lades till".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class MytvEditPortalBackTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private val source = PlaylistSource(
        id = "xt_edit",
        name = "Vardagsrummet",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private lateinit var scenario: ActivityScenario<ComponentActivity>

    @Before
    fun setUp() {
        listOf("northstream_sources", "northstream_mytv_sources").forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
    }

    @After
    fun tearDown() {
        scenario.close()
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForNoTag(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun startProfileList() {
        val container = AppContainer(context, cipher)
        container.sourceStore.save(source)
        scenario.onActivity { activity ->
            activity.setContent {
                NorthStreamMobileTheme {
                    NorthStreamMobileApp(container, autoOpenSingleProfile = false)
                }
            }
        }
        compose.waitForIdle()
        waitForTag("mytv_sources")
        waitForTag("source_menu_${source.id}")
    }

    private fun openEditOverlay() {
        compose.onNodeWithTag("source_menu_${source.id}").performClick()
        waitForTag("btn_edit_profile")
        compose.onNodeWithTag("btn_edit_profile").performClick()
        waitForTag("mytv_edit_portal")
    }

    @Test
    fun `system Back closes the edit portal form through its own handler`() {
        var backed = false
        scenario.onActivity { activity ->
            activity.setContent {
                NorthStreamMobileTheme {
                    MytvEditPortalScreen(
                        source = source,
                        onSave = {},
                        onBack = { backed = true },
                    )
                }
            }
        }
        compose.waitForIdle()
        waitForTag("mytv_edit_portal")

        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertTrue("the form handled Back itself", backed)
        scenario.onActivity { assertFalse("the activity was not finished by Back", it.isFinishing) }
    }

    @Test
    fun `system Back in the start screen edit overlay returns to the profile list`() {
        startProfileList()
        openEditOverlay()

        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitForNoTag("mytv_edit_portal")

        compose.onNodeWithTag("mytv_sources").assertExists()
        compose.onNodeWithTag("source_${source.id}").assertExists()
        scenario.onActivity { assertFalse("the app is still open", it.isFinishing) }
    }

    @Test
    fun `saving an edited portal says it was updated, not added`() {
        startProfileList()
        openEditOverlay()

        compose.onNodeWithTag("mytv_edit_save").performClick()
        waitForNoTag("mytv_edit_portal")
        waitForTag("profile_added_note")

        compose.onNodeWithTag("profile_added_note")
            .assertTextEquals(context.getString(R.string.mytv_profile_updated, source.name))
        assertEquals(1, AppContainer(context, cipher).sourceStore.load().size)
    }
}
