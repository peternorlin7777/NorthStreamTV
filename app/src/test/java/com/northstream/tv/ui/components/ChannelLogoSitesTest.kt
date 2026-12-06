package com.northstream.tv.ui.components

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import coil.ImageLoader
import coil.compose.LocalImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.ErrorResult
import coil.request.ImageResult
import coil.request.SuccessResult
import com.northstream.tv.data.PlaylistRepository
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.browse.BrowseScreen
import com.northstream.tv.ui.mobile.MobileChannelRow
import com.northstream.tv.ui.theme.NorthStreamTheme
import java.io.IOException
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The same failed logo in the two places a viewer actually meets a channel: the TV's browse card
 * and the phone's live row. Both use [ChannelLogo], and both must show the initial inside their own
 * box while the card stays clickable.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class ChannelLogoSitesTest {

    @get:Rule
    val compose = createComposeRule()

    private val channel = Channel(
        id = "xt_101",
        name = "Sportkanalen",
        streamUrl = "http://panel.example:8080/live/testuser/pass/101.m3u8",
        groupTitle = "Sport",
        sourceId = "xt",
        providerId = "101",
        logoUrl = FAILING_URL,
        number = 101,
    )

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    @Test
    fun `the tv browse card shows the initial when the logo fails`() {
        var opened: Channel? = null
        renderWithFailingLogos {
            BrowseScreen(
                source = source,
                repository = SingleChannelRepository(channel),
                onBack = {},
                onChannelClick = { opened = it },
            )
        }

        awaitInitial()

        compose.onNodeWithTag("channel_${channel.id}").assertExists()
        compose.onNodeWithText("Sportkanalen").assertExists()
        compose.onNodeWithTag("channel_${channel.id}").performClick()
        assertNotNull("the card must stay clickable", opened)
    }

    @Test
    fun `the phone channel row shows the initial when the logo fails`() {
        var opened: Channel? = null
        renderWithFailingLogos {
            MobileChannelRow(
                channel = channel,
                favourite = false,
                currentProgrammeTitle = null,
                currentProgrammeTime = null,
                progress = null,
                onClick = { opened = channel },
                onToggleFavorite = {},
            )
        }

        awaitInitial()

        compose.onNodeWithText("Sportkanalen").assertExists()
        compose.onNodeWithText("Sportkanalen").performClick()
        assertNotNull("the row must stay clickable", opened)
    }

    private fun awaitInitial() {
        // The card and the row merge their descendants, so the logo's own tag is only visible in
        // the unmerged tree – the same place a screenshot would show the initial.
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(TAG_INITIAL, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithTag(TAG_INITIAL, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(TAG_IMAGE, useUnmergedTree = true).assertDoesNotExist()
        assertTrue(true)
    }

    /**
     * Coil's network observer reports the device as offline under Robolectric, so the transport is
     * replaced at Coil's interceptor seam; everything from the request to the composition is real.
     */
    private fun renderWithFailingLogos(content: @androidx.compose.runtime.Composable () -> Unit) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val loader = ImageLoader.Builder(context)
            .networkObserverEnabled(false)
            .components {
                add(
                    object : Interceptor {
                        override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                            val request = chain.request
                            return if (request.data.toString() == WORKING_URL) {
                                SuccessResult(
                                    drawable = ColorDrawable(Color.RED),
                                    request = request,
                                    isSampled = false,
                                    dataSource = DataSource.MEMORY,
                                )
                            } else {
                                ErrorResult(
                                    drawable = null,
                                    request = request,
                                    throwable = IOException("404 from the provider"),
                                )
                            }
                        }
                    },
                )
            }
            .build()
        compose.setContent {
            CompositionLocalProvider(LocalImageLoader provides loader) {
                NorthStreamTheme { content() }
            }
        }
    }

    private class SingleChannelRepository(private val channel: Channel) : PlaylistRepository {
        override suspend fun loadPlaylist(source: PlaylistSource): Playlist = Playlist(
            sourceId = source.id,
            categories = listOf(Category(id = "Sport", name = channel.groupTitle)),
            channels = listOf(channel),
        )
    }

    private companion object {
        const val FAILING_URL = "https://panel.example/logos/gone.png"
        const val WORKING_URL = "https://panel.example/logos/never-used.png"
    }
}
