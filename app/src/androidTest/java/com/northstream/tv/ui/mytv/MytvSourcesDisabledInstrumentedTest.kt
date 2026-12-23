package com.northstream.tv.ui.mytv

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.northstream.tv.R
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A disabled source on a real device: tapping it opens the action sheet, the sheet has no "Öppna"
 * and offers "Aktivera" instead. Nothing is opened by a tap or by the sheet.
 */
@RunWith(AndroidJUnit4::class)
class MytvSourcesDisabledInstrumentedTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val source = PlaylistSource(
        id = "xt_off_device",
        name = "Avstängd panel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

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
    fun aDisabledSourceHasNoOpenInItsMenuAndOffersEnable() {
        val opened = mutableListOf<PlaylistSource>()
        val toggled = mutableListOf<PlaylistSource>()
        showSources(
            disabled = setOf(source.id),
            onOpenSource = { opened += it },
            onToggleDisabled = { toggled += it },
        )

        compose.onNodeWithTag("source_${source.id}").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag("mytv_source_sheet").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithTag("source_action_open").assertDoesNotExist()
        compose.onNodeWithTag("source_action_toggle").assertExists()
        compose.onNodeWithText(context.getString(R.string.mytv_action_enable)).assertExists()
        assertTrue("nothing was opened", opened.isEmpty())

        compose.onNodeWithTag("source_action_toggle").performClick()
        compose.waitForIdle()
        assertEquals(listOf(source), toggled)
        assertTrue("toggling must not open the source", opened.isEmpty())
    }

    @Test
    fun anEnabledSourceKeepsOpenInItsMenu() {
        val opened = mutableListOf<PlaylistSource>()
        showSources(disabled = emptySet(), onOpenSource = { opened += it })

        compose.onNodeWithTag("source_menu_${source.id}").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag("mytv_source_sheet").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("source_action_open").assertExists()
        compose.onNodeWithTag("source_action_open").performClick()
        compose.waitForIdle()

        assertEquals(listOf(source), opened)
    }
}
