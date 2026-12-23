package com.northstream.tv.ui.mytv

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The system Back button in "Redigera portal" must close the form through its BackHandler and
 * leave the activity open, not finish the app.
 */
@RunWith(AndroidJUnit4::class)
class MytvEditPortalBackInstrumentedTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val source = PlaylistSource(
        id = "xt_edit_device",
        name = "Vardagsrummet",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    @Test
    fun systemBackClosesTheEditPortalAndKeepsTheActivityOpen() {
        var backed = 0
        compose.setContent {
            NorthStreamMobileTheme {
                MytvEditPortalScreen(
                    source = source,
                    onSave = {},
                    onBack = { backed++ },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("mytv_edit_portal").assertExists()

        Espresso.pressBack()
        compose.waitForIdle()

        assertEquals("the form handled Back itself", 1, backed)
        assertFalse("Back must not finish the activity", compose.activity.isFinishing)
    }
}
