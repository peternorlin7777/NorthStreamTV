package com.northstream.tv.ui.components

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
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
import android.content.Context
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.PlaylistRepository
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.PlaybackSession
import com.northstream.tv.ui.browse.BrowseScreen
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import com.northstream.tv.ui.mytv.MytvRoot
import com.northstream.tv.ui.theme.NorthStreamTheme
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The failed logo on the two places a viewer meets a channel: the TV's browse card still uses
 * [ChannelLogo] and must show the initial inside its own box while the card stays clickable. The
 * new MYTV phone shell draws no logos in its live list (by design), so its live row shows the
 * channel name only and must stay clickable.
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
    fun `the phone live row shows the channel name without a logo and stays clickable`() {
        var played: PlaybackSession? = null
        val context = ApplicationProvider.getApplicationContext<Context>()
        listOf(
            "northstream_sources",
            "northstream_favorites",
            "northstream_playback",
            "northstream_catalogs",
            "northstream_mytv_sources",
            "northstream_mytv_search",
        ).forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        val cipher = object : CredentialCipher {
            override fun encrypt(plain: String): String = plain

            override fun decrypt(stored: String): String = stored
        }
        val container = AppContainer(context, cipher)
        compose.setContent {
            CompositionLocalProvider(LocalImageLoader provides failingLoader(context)) {
                NorthStreamMobileTheme {
                    MytvRoot(
                        source = source,
                        repository = SingleChannelContentRepository(channel),
                        container = container,
                        sources = listOf(source),
                        onBack = {},
                        onPlay = { played = it },
                        onOpenDemo = {},
                        onProfileSaved = {},
                        onProfileDeleted = {},
                        onDeleteSource = {},
                        onSwitchProfile = {},
                        onReloadSources = {},
                    )
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("mytv_tab_live").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("SPORTKANALEN").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("SPORTKANALEN").assertExists()
        assertTrue(
            "the new live row draws no logo",
            compose.onAllNodesWithTag(TAG_INITIAL, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithTag(TAG_IMAGE, useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty(),
        )

        compose.onNodeWithText("SPORTKANALEN").performClick()
        compose.waitForIdle()
        assertEquals("live:${channel.id}", played?.request?.contentKey)
        assertEquals(channel.id, played?.liveChannels?.singleOrNull()?.id)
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
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            CompositionLocalProvider(LocalImageLoader provides failingLoader(context)) {
                NorthStreamTheme { content() }
            }
        }
    }

    private fun failingLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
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

    private class SingleChannelRepository(private val channel: Channel) : PlaylistRepository {
        override suspend fun loadPlaylist(source: PlaylistSource): Playlist = Playlist(
            sourceId = source.id,
            categories = listOf(Category(id = "Sport", name = channel.groupTitle)),
            channels = listOf(channel),
        )
    }

    private class SingleChannelContentRepository(private val channel: Channel) : ContentRepository {
        override suspend fun live(source: PlaylistSource): Playlist = Playlist(
            sourceId = source.id,
            categories = listOf(Category(id = "Sport", name = channel.groupTitle)),
            channels = listOf(channel),
        )

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> =
            Catalog(categories = emptyList(), items = emptyList())

        override suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> =
            Catalog(categories = emptyList(), items = emptyList())

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = SeriesDetail(id = seriesId, name = fallbackName)

        override suspend fun epg(
            source: PlaylistSource,
            channel: Channel,
            limit: Int,
        ): List<EpgEntry> = emptyList()

        override suspend fun account(source: PlaylistSource): XtreamAccount =
            XtreamAccount(username = "testuser", status = "Active", isActive = true)
    }

    private companion object {
        const val FAILING_URL = "https://panel.example/logos/gone.png"
        const val WORKING_URL = "https://panel.example/logos/never-used.png"
    }
}
