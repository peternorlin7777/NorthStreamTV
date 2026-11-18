package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.DemoPlaylist
import com.northstream.tv.data.PlaylistRepository
import com.northstream.tv.data.http.HttpStatusException
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.ui.browse.BrowseScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import java.io.IOException
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** End-to-end navigation of the real app root plus the browse error state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class NavigationInteractionTest {

    @get:Rule
    val compose = createComposeRule()

    @Before
    fun clearFavourites() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun `m3u channels can be favourited and filtered with the same key format`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AppContainer(context)

        compose.setContent {
            NorthStreamTheme { NorthStreamApp(container) }
        }

        compose.onNodeWithTag("btn_demo").performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Big Buck Bunny", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        compose.onAllNodesWithContentDescription("Lägg till favoritkanal")[0]
            .performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 10_000) {
            container.favoritesStore.count("demo") == 1
        }
        val favouriteKey = container.favoritesStore.load("demo").single()
        assertTrue(favouriteKey.startsWith("live:demo_"))

        compose.onNodeWithTag("btn_browse_favorites").performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Apple BipBop", substring = true)
                .fetchSemanticsNodes()
                .isEmpty()
        }
        compose.onNodeWithText("Big Buck Bunny", substring = true).assertExists()
    }

    @Test
    fun `tapping demo channels opens the browse screen with the bundled test channels`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AppContainer(context)

        compose.setContent {
            NorthStreamTheme { NorthStreamApp(container) }
        }

        compose.onNodeWithTag("btn_demo").performTouchInput { click() }

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Big Buck Bunny", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("Big Buck Bunny", substring = true).assertExists()
    }

    @Test
    fun `back button returns from the demo channel view to the start screen`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AppContainer(context)

        compose.setContent {
            NorthStreamTheme { NorthStreamApp(container) }
        }

        compose.onNodeWithTag("btn_demo").performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Big Buck Bunny", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        compose.onNodeWithTag("btn_back").performTouchInput { click() }

        compose.onNodeWithTag("btn_add_m3u").assertExists()
        compose.onNodeWithTag("btn_demo").assertExists()
    }

    @Test
    fun `browse screen shows a clear error and a retry button when loading fails`() {
        val failingRepository = object : PlaylistRepository {
            override suspend fun loadPlaylist(source: PlaylistSource): Playlist =
                throw HttpStatusException(500)
        }

        compose.setContent {
            NorthStreamTheme {
                BrowseScreen(
                    source = DemoPlaylist.source,
                    repository = failingRepository,
                    onBack = {},
                    onChannelClick = {},
                )
            }
        }

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Kunde inte ladda kanalerna")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("Servern svarade HTTP 500.").assertExists()
        compose.onNodeWithText("Kontrollera nätverket och källans adress.", substring = true)
            .assertExists()
        compose.onNodeWithTag("btn_retry").assertExists()
        compose.onNodeWithTag("btn_error_back").assertExists()
    }
}
