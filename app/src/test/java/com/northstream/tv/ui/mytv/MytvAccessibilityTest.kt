package com.northstream.tv.ui.mytv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TalkBack and large-text review of the MYTV shell:
 * - icon buttons have a spoken label, a button role and a 48 dp target,
 * - switches expose on/off, tabs expose selected, text fields expose their label,
 * - the edit, backup and settings screens stay inside a 320 dp phone at 200 % text.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class MytvAccessibilityTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val source = PlaylistSource(
        id = "xt_a11y",
        name = "Vardagsrummet",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private fun assertAtLeast(node: SemanticsNodeInteraction, size: Dp, what: String) {
        val bounds = node.getUnclippedBoundsInRoot()
        assertTrue(
            "$what is too small: ${bounds.right - bounds.left} x ${bounds.bottom - bounds.top}",
            bounds.right - bounds.left >= size && bounds.bottom - bounds.top >= size,
        )
    }

    private fun assertInside(node: SemanticsNodeInteraction, window: SemanticsNodeInteraction, what: String) {
        val bounds = node.getUnclippedBoundsInRoot()
        val root = window.getUnclippedBoundsInRoot()
        assertTrue("$what has no width: $bounds", bounds.right - bounds.left > 0.dp)
        assertTrue("$what has no height: $bounds", bounds.bottom - bounds.top > 0.dp)
        assertTrue("$what starts left of the window: $bounds", bounds.left >= root.left - 1.dp)
        assertTrue("$what ends right of the window: $bounds (window $root)", bounds.right <= root.right + 1.dp)
        assertTrue("$what starts above the window: $bounds", bounds.top >= root.top - 1.dp)
        assertTrue("$what ends below the window: $bounds (window $root)", bounds.bottom <= root.bottom + 1.dp)
    }

    private fun assertFitsWidth(node: SemanticsNodeInteraction, window: SemanticsNodeInteraction, what: String) {
        val bounds = node.getUnclippedBoundsInRoot()
        val root = window.getUnclippedBoundsInRoot()
        assertTrue("$what has no width: $bounds", bounds.right - bounds.left > 0.dp)
        assertTrue("$what has no height: $bounds", bounds.bottom - bounds.top > 0.dp)
        assertTrue("$what starts left of the window: $bounds", bounds.left >= root.left - 1.dp)
        assertTrue("$what ends right of the window: $bounds (window $root)", bounds.right <= root.right + 1.dp)
    }

    @Test
    fun iconButtonHasLabelButtonRoleAnd48dpTarget() {
        var clicks = 0
        compose.setContent {
            NorthStreamMobileTheme {
                MytvIconButton(
                    icon = MytvIcons.Back,
                    description = "Tillbaka",
                    onClick = { clicks++ },
                )
            }
        }
        compose.waitForIdle()
        val node = compose.onNodeWithContentDescription("Tillbaka")
        node.assertExists()
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        assertAtLeast(node, 48.dp, "icon button")
        node.performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun switchesExposeOnOffRoleLabelAnd48dpTarget() {
        var main by mutableStateOf(false)
        var mini by mutableStateOf(true)
        compose.setContent {
            NorthStreamMobileTheme {
                Column {
                    MytvSwitch(
                        checked = main,
                        onCheckedChange = { main = it },
                        modifier = Modifier.testTag("switch_main"),
                        description = "Krävs inloggning?",
                    )
                    MytvMiniSwitch(
                        checked = mini,
                        onCheckedChange = { mini = it },
                        modifier = Modifier.testTag("switch_mini"),
                        description = "TMDB",
                    )
                }
            }
        }
        compose.waitForIdle()

        val mainSwitch = compose.onNodeWithTag("switch_main")
        mainSwitch.assertIsOff()
        mainSwitch.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        mainSwitch.assertContentDescriptionEquals("Krävs inloggning?")
        assertAtLeast(mainSwitch, 48.dp, "main switch")
        mainSwitch.performClick()
        compose.waitForIdle()
        mainSwitch.assertIsOn()
        assertTrue(main)

        val miniSwitch = compose.onNodeWithTag("switch_mini")
        miniSwitch.assertIsOn()
        miniSwitch.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        miniSwitch.assertContentDescriptionEquals("TMDB")
        assertAtLeast(miniSwitch, 48.dp, "mini switch")
        miniSwitch.performClick()
        compose.waitForIdle()
        miniSwitch.assertIsOff()
        assertFalse(mini)
    }

    @Test
    fun tabsExposeSelectedStateAndTabRole() {
        var selectedTab by mutableStateOf(MytvTab.HOME)
        var clicks = 0
        compose.setContent {
            NorthStreamMobileTheme {
                Column {
                    MytvTextTab(
                        label = "Live",
                        selected = true,
                        onClick = { clicks++ },
                        modifier = Modifier.testTag("text_tab_selected"),
                    )
                    MytvTextTab(
                        label = "VOD",
                        selected = false,
                        onClick = { clicks++ },
                        modifier = Modifier.testTag("text_tab_other"),
                    )
                    MytvBottomBar(tab = selectedTab, onSelect = { selectedTab = it })
                }
            }
        }
        compose.waitForIdle()

        val selected = compose.onNodeWithTag("text_tab_selected")
        selected.assertIsSelected()
        selected.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        assertAtLeast(selected, 48.dp, "text tab")
        compose.onNodeWithTag("text_tab_other").assertIsNotSelected()

        val home = compose.onNodeWithTag("mytv_tab_home")
        home.assertIsSelected()
        home.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        assertAtLeast(home, 48.dp, "bottom tab")
        compose.onNodeWithTag("mytv_tab_live").performClick()
        compose.waitForIdle()
        assertEquals(MytvTab.LIVE, selectedTab)
        compose.onNodeWithTag("mytv_tab_live").assertIsSelected()
        compose.onNodeWithTag("mytv_tab_home").assertIsNotSelected()
    }

    @Test
    fun textFieldsExposeTheirLabelsToTalkBack() {
        compose.setContent {
            NorthStreamMobileTheme {
                Column {
                    MytvSearchField(
                        value = "",
                        onValueChange = {},
                        placeholder = "Sök film eller kanal",
                        fieldModifier = Modifier.testTag("search_field"),
                    )
                    MytvLabeledField(
                        label = "Användarnamn",
                        value = "",
                        onValueChange = {},
                        fieldTestTag = "username_field",
                    )
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("search_field").assertContentDescriptionEquals("Sök film eller kanal")
        compose.onNodeWithTag("username_field").assertContentDescriptionEquals("Användarnamn")
    }

    @Test
    fun editPortalFitsSmallScreenAt200PercentText() {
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

        compose.onNodeWithTag("field_edit_name").assertIsDisplayed()
        assertInside(compose.onNodeWithTag("field_edit_name"), window, "name field")
        assertInside(compose.onNodeWithTag("mytv_edit_login_switch"), window, "login switch")
        assertAtLeast(compose.onNodeWithTag("mytv_edit_login_switch"), 48.dp, "login switch")
        assertFitsWidth(compose.onNodeWithTag("mytv_edit_advanced"), window, "advanced row")
        assertAtLeast(compose.onNodeWithTag("mytv_edit_advanced"), 48.dp, "advanced row")
        assertInside(compose.onNodeWithTag("mytv_edit_close"), window, "close button")
        assertInside(compose.onNodeWithTag("mytv_edit_save"), window, "save button")
        assertAtLeast(compose.onNodeWithTag("mytv_edit_save"), 50.dp, "save button")
    }

    @Test
    fun backupScreenFitsSmallScreenAt200PercentText() {
        val cipher = object : com.northstream.tv.data.local.CredentialCipher {
            override fun encrypt(plain: String): String = plain
            override fun decrypt(stored: String): String = stored
        }
        val sourceStore = com.northstream.tv.data.local.SourceStore(context, cipher)
        val favoritesStore = com.northstream.tv.data.local.FavoritesStore(context)
        val continueStore = com.northstream.tv.data.local.ContinueWatchingStore(context)
        val catalogSettings = com.northstream.tv.data.local.CatalogSettings(context)
        compose.setContent {
            val current = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(current.density, fontScale = 2f)) {
                NorthStreamMobileTheme {
                    Box(modifier = Modifier.size(320.dp, 568.dp).background(Color.Black).testTag("window")) {
                        MytvBackupScreen(
                            sources = listOf(source),
                            sourceStore = sourceStore,
                            favoritesStore = favoritesStore,
                            continueWatchingStore = continueStore,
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
        assertInside(compose.onNodeWithTag("mytv_backup_back"), window, "back button")
        assertAtLeast(compose.onNodeWithTag("mytv_backup_back"), 48.dp, "back button")
        assertInside(compose.onNodeWithTag("mytv_backup_create"), window, "backup button")
        assertInside(compose.onNodeWithTag("mytv_restore_run"), window, "restore button")
        assertAtLeast(compose.onNodeWithTag("mytv_backup_create"), 50.dp, "backup button")
    }

    @Test
    fun settingsRowsFitSmallScreenAt200PercentText() {
        compose.setContent {
            val current = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(current.density, fontScale = 2f)) {
                NorthStreamMobileTheme {
                    Box(modifier = Modifier.size(320.dp, 568.dp).background(Color.Black).testTag("window")) {
                        MytvSettingsScreen(
                            versionName = "2.3.0",
                            onBack = {},
                            onOpenSources = {},
                            onOpenGroups = {},
                            onOpenEpg = {},
                            onClearHistory = {},
                            onOpenAudio = {},
                            onOpenPlayback = {},
                            onOpenParental = {},
                            onOpenBackup = {},
                            onOpenPrefs = {},
                            onOpenHelp = {},
                            onLogout = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val window = compose.onNodeWithTag("window")
        assertInside(compose.onNodeWithTag("mytv_settings_back"), window, "settings back")
        assertAtLeast(compose.onNodeWithTag("mytv_settings_back"), 48.dp, "settings back")
        assertInside(compose.onNodeWithTag("mytv_settings_sources"), window, "sources row")
        assertAtLeast(compose.onNodeWithTag("mytv_settings_sources"), 48.dp, "sources row")
    }
}
