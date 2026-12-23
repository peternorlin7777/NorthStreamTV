package com.northstream.tv.ui.mytv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.northstream.tv.R
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.local.SourceStore
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real-font check of 200 % text on a 320 dp phone: no key button label may be clipped, and the
 * buttons must stay inside the screen.
 */
@RunWith(AndroidJUnit4::class)
class MytvAccessibilityInstrumentedTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val source = PlaylistSource(
        id = "xt_a11y_device",
        name = "Vardagsrummet",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private fun assertTextNotClipped(text: String) {
        val node = compose.onNodeWithText(text, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        val config = node.fetchSemanticsNode().config
        val action = if (config.contains(SemanticsActions.GetTextLayoutResult)) {
            config[SemanticsActions.GetTextLayoutResult].action
        } else {
            null
        }
        assertTrue("no text layout for '$text'", action != null)
        action!!.invoke(results)
        val layout = results.firstOrNull()
        assertTrue("no layout result for '$text'", layout != null)
        layout!!
        val ellipsized = (0 until layout.lineCount).any { layout.isLineEllipsized(it) }
        val maxWidth = layout.layoutInput.constraints.maxWidth
        val lineOutOfBounds = maxWidth < Int.MAX_VALUE &&
            (0 until layout.lineCount).any {
                layout.getLineLeft(it) < -1f || layout.getLineRight(it) > maxWidth + 1f
            }
        val clipped = ellipsized || layout.didOverflowHeight || lineOutOfBounds
        assertFalse(
            "'$text' is clipped at 200 % text: lines=${layout.lineCount}, " +
                "ellipsized=$ellipsized, overflowH=${layout.didOverflowHeight}, " +
                "lineOutOfBounds=$lineOutOfBounds, maxWidth=$maxWidth, " +
                "lineRight=${layout.getLineRight(layout.lineCount - 1)}",
            clipped,
        )
    }

    private fun assertInside(node: SemanticsNodeInteraction, window: SemanticsNodeInteraction) {
        val bounds = node.getUnclippedBoundsInRoot()
        val root = window.getUnclippedBoundsInRoot()
        assertTrue("node has no width: $bounds", bounds.right - bounds.left > 0.dp)
        assertTrue("node has no height: $bounds", bounds.bottom - bounds.top > 0.dp)
        assertTrue("node starts left of the window: $bounds", bounds.left >= root.left - 1.dp)
        assertTrue("node ends right of the window: $bounds", bounds.right <= root.right + 1.dp)
        assertTrue("node starts above the window: $bounds", bounds.top >= root.top - 1.dp)
        assertTrue("node ends below the window: $bounds", bounds.bottom <= root.bottom + 1.dp)
    }

    @Test
    fun backupButtonsAreNotClippedAt200PercentOn320dp() {
        val cipher = object : CredentialCipher {
            override fun encrypt(plain: String): String = plain
            override fun decrypt(stored: String): String = stored
        }
        val sourceStore = SourceStore(context, cipher)
        val favoritesStore = FavoritesStore(context)
        val continueWatchingStore = ContinueWatchingStore(context)
        val catalogSettings = CatalogSettings(context)
        compose.setContent {
            val current = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(current.density, fontScale = 2f)) {
                NorthStreamMobileTheme {
                    Box(modifier = Modifier.size(320.dp, 568.dp).background(Color.Black).testTag("window")) {
                        MytvBackupScreen(
                            sources = listOf(source),
                            sourceStore = sourceStore,
                            favoritesStore = favoritesStore,
                            continueWatchingStore = continueWatchingStore,
                            catalogSettings = catalogSettings,
                            disabledSourceIds = emptySet(),
                            onRestored = {},
                            onBack = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val window = compose.onNodeWithTag("window")
        compose.onNodeWithTag("mytv_backup_create").performScrollTo()
        assertInside(compose.onNodeWithTag("mytv_backup_create"), window)
        compose.onNodeWithTag("mytv_restore_run").performScrollTo()
        assertInside(compose.onNodeWithTag("mytv_restore_run"), window)
        assertTextNotClipped(context.getString(R.string.mytv_backup_button))
        assertTextNotClipped(context.getString(R.string.mytv_restore_button))
    }

    @Test
    fun userPrefsIntervalButtonsAreNotClippedAt200PercentOn320dp() {
        compose.setContent {
            val current = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(current.density, fontScale = 2f)) {
                NorthStreamMobileTheme {
                    Box(modifier = Modifier.size(320.dp, 568.dp).background(Color.Black).testTag("window")) {
                        MytvUserPrefsScreen(
                            favoritesCount = 0,
                            continueCount = 0,
                            showContinue = false,
                            onShowContinueChange = {},
                            refreshIntervalHours = CatalogSettings.OPTIONS.last(),
                            onRefreshIntervalChange = {},
                            catalogsLoading = false,
                            onClearFavorites = {},
                            onClearContinue = {},
                            onOpenDemo = {},
                            onBack = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val window = compose.onNodeWithTag("window")
        CatalogSettings.OPTIONS.forEach { hours ->
            val button = compose.onNodeWithTag("btn_refresh_interval_$hours")
            button.performScrollTo()
            assertInside(button, window)
        }
        assertTextNotClipped(context.getString(R.string.interval_week))
    }

    @Test
    fun editPortalButtonsAreNotClippedAt200PercentOn320dp() {
        compose.setContent {
            val current = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(current.density, fontScale = 2f)) {
                NorthStreamMobileTheme {
                    Box(modifier = Modifier.size(320.dp, 568.dp).background(Color.Black).testTag("window")) {
                        MytvEditPortalScreen(source = source, onSave = {}, onBack = {})
                    }
                }
            }
        }
        compose.waitForIdle()
        val window = compose.onNodeWithTag("window")
        assertInside(compose.onNodeWithTag("mytv_edit_close"), window)
        assertInside(compose.onNodeWithTag("mytv_edit_save"), window)
        assertTextNotClipped(context.getString(R.string.mytv_close))
        assertTextNotClipped(context.getString(R.string.mytv_update))
    }
}
