package com.northstream.tv.ui.mytv

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.MytvSourceStateStore
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import com.northstream.tv.ui.mobile.autoOpenMytvProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * "Inaktivera" must really close a source: no "Öppna" in its menu, no opening from the shells,
 * and a disabled single profile is not opened by itself on a cold start.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class MytvSourcesDisabledTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val source = PlaylistSource(
        id = "xt_off",
        name = "Avstängd panel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val second = source.copy(id = "xt_on", name = "Aktiv panel")

    @Before
    fun setUp() {
        context.getSharedPreferences("northstream_mytv_sources", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private fun showSources(
        disabled: Set<String>,
        onOpenSource: (PlaylistSource) -> Unit = {},
        onToggleDisabled: (PlaylistSource) -> Unit = {},
    ) {
        compose.setContent {
            NorthStreamMobileTheme {
                MytvSourcesScreen(
                    sources = listOf(source),
                    connectionTester = XtreamConnectionTester { error("not used") },
                    disabledSourceIds = disabled,
                    activeSourceId = null,
                    accountExpiresAtMillis = null,
                    lastFetchedAt = { null },
                    updatingAll = false,
                    addedNote = null,
                    onDismissAddedNote = {},
                    onOpenSource = onOpenSource,
                    onOpenDemo = {},
                    onSaveSource = {},
                    onDeleteSource = {},
                    onUpdateAll = {},
                    onUpdateSource = {},
                    onUpdateEpg = {},
                    onClearEpg = {},
                    onToggleDisabled = onToggleDisabled,
                    onEditSource = {},
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `a disabled source has no Open in its menu and offers Enable`() {
        val opened = mutableListOf<PlaylistSource>()
        val toggled = mutableListOf<PlaylistSource>()
        showSources(
            disabled = setOf(source.id),
            onOpenSource = { opened += it },
            onToggleDisabled = { toggled += it },
        )

        // Tapping the disabled card opens the action sheet instead of the source.
        compose.onNodeWithTag("source_${source.id}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("mytv_source_sheet").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithTag("source_action_open").assertDoesNotExist()
        compose.onNodeWithTag("source_action_toggle").assertExists()
        compose.onNodeWithText(context.getString(R.string.mytv_action_enable)).assertExists()
        assertTrue("nothing was opened", opened.isEmpty())

        compose.onNodeWithTag("source_action_toggle").performClick()
        compose.waitForIdle()
        assertEquals(listOf(source), toggled)
    }

    @Test
    fun `an enabled source keeps Open in its menu`() {
        val opened = mutableListOf<PlaylistSource>()
        showSources(disabled = emptySet(), onOpenSource = { opened += it })

        compose.onNodeWithTag("source_menu_${source.id}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("mytv_source_sheet").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("source_action_open").assertExists()
        compose.onNodeWithTag("source_action_open").performClick()
        compose.waitForIdle()

        assertEquals(listOf(source), opened)
    }

    @Test
    fun `a disabled single profile is not opened by itself on a cold start`() {
        val disabled = MytvSourceStateStore(context).setDisabled(source.id, true)
        assertTrue(disabled.contains(source.id))

        assertNull(
            "a switched-off single profile must leave the app on the profile list",
            autoOpenMytvProfile(listOf(source), autoOpenSingleProfile = true, disabledSourceIds = disabled),
        )
        assertSame(
            source,
            autoOpenMytvProfile(listOf(source), autoOpenSingleProfile = true, disabledSourceIds = emptySet()),
        )
        assertNull(
            autoOpenMytvProfile(listOf(source, second), autoOpenSingleProfile = true, disabledSourceIds = emptySet()),
        )
        assertNull(
            autoOpenMytvProfile(listOf(source), autoOpenSingleProfile = false, disabledSourceIds = emptySet()),
        )
    }

    @Test
    fun `a disabled other profile cannot be opened but the active profile may return to itself`() {
        assertFalse(canOpenMytvSource(source.id, activeId = second.id, disabledSourceIds = setOf(source.id)))
        assertTrue(canOpenMytvSource(source.id, activeId = second.id, disabledSourceIds = emptySet()))
        assertTrue(
            "the open profile may still return from its own sources manager",
            canOpenMytvSource(source.id, activeId = source.id, disabledSourceIds = setOf(source.id)),
        )
    }
}
