package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.epg.GuideChannel
import com.northstream.tv.data.epg.GuideProgramme
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoritesStore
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
import com.northstream.tv.ui.library.LibraryScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Live-TV as its own receiver screen: channel numbers, mini EPG, info toggle and zapping.
 * All data comes from an in-memory repository; nothing is played.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class LiveTelevisionTest {

    @get:Rule
    val compose = createComposeRule()

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val channels = listOf(
        Channel(
            id = "xt_101",
            name = "Sportkanalen",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
            groupTitle = "Sport",
            sourceId = "xt",
            providerId = "101",
            epgChannelId = "sport1.se",
            number = 101,
        ),
        Channel(
            id = "xt_102",
            name = "Nyhetskanalen",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/102.m3u8",
            groupTitle = "Nyheter",
            sourceId = "xt",
            providerId = "102",
            epgChannelId = "nyheter.se",
            number = 102,
        ),
    )

    private val now = System.currentTimeMillis()

    private val guide = GuideResult.Ready(
        channels = listOf(
            GuideChannel(
                channel = channels[0],
                programmes = listOf(
                    GuideProgramme(
                        id = "p_sport_now",
                        channelId = "sport1.se",
                        title = "Pågående sport",
                        description = "Live från arenan.",
                        startMillis = now - 30 * 60 * 1000,
                        endMillis = now + 30 * 60 * 1000,
                    ),
                    GuideProgramme(
                        id = "p_sport_next",
                        channelId = "sport1.se",
                        title = "Nästa sport",
                        description = "",
                        startMillis = now + 30 * 60 * 1000,
                        endMillis = now + 90 * 60 * 1000,
                    ),
                ),
            ),
            GuideChannel(
                channel = channels[1],
                programmes = listOf(
                    GuideProgramme(
                        id = "p_news_now",
                        channelId = "nyheter.se",
                        title = "Nyheter nu",
                        description = "",
                        startMillis = now - 30 * 60 * 1000,
                        endMillis = now + 30 * 60 * 1000,
                    ),
                ),
            ),
        ),
        windowStartMillis = now - 6 * 60 * 60 * 1000,
        windowEndMillis = now + 18 * 60 * 60 * 1000,
    )

    private class FakeRepository(
        private val channels: List<Channel>,
        private val guide: GuideResult,
    ) : ContentRepository {
        override suspend fun live(source: PlaylistSource) = Playlist(
            sourceId = source.id,
            categories = channels.map { Category(it.groupTitle, it.groupTitle) },
            channels = channels,
        )

        override suspend fun movies(source: PlaylistSource) = Catalog(emptyList(), emptyList<Movie>())

        override suspend fun series(source: PlaylistSource) =
            Catalog(emptyList(), emptyList<SeriesSummary>())

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = SeriesDetail(id = seriesId, name = fallbackName)

        override suspend fun epg(source: PlaylistSource, channel: Channel, limit: Int): List<EpgEntry> =
            emptyList()

        override suspend fun account(source: PlaylistSource) =
            XtreamAccount(username = "testuser", status = "Active", isActive = true)

        override suspend fun guide(
            source: PlaylistSource,
            channels: List<Channel>,
            windowStartMillis: Long,
            windowEndMillis: Long,
            force: Boolean,
        ): GuideResult = guide
    }

    private lateinit var favoritesStore: FavoritesStore
    private var lastSession: PlaybackSession? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        favoritesStore = FavoritesStore(context)
        lastSession = null
    }

    private fun openLive() {
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = FakeRepository(channels, guide),
                    favoritesStore = favoritesStore,
                    continueWatchingStore = ContinueWatchingStore(
                        ApplicationProvider.getApplicationContext<Context>(),
                    ),
                    connectionTester = XtreamConnectionTester {
                        XtreamAccount(username = "testuser", status = "Active", isActive = true)
                    },
                    onBack = {},
                    onPlay = { lastSession = it },
                    onOpenDemo = {},
                    onProfileSaved = {},
                    onProfileDeleted = {},
                )
            }
        }
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text, substring = substring)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun `channel numbers and the mini epg are shown in the channel list`() {
        openLive()

        waitForText("Sportkanalen")
        compose.onNodeWithTag("live_pane").assertExists()
        // Provider channel numbers, not list positions.
        assertTrue(
            compose.onAllNodesWithText("101").fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            compose.onAllNodesWithText("102").fetchSemanticsNodes().isNotEmpty(),
        )
        waitForText("Pågående sport", substring = true)
        waitForText("Nästa sport", substring = true)
    }

    @Test
    fun `info panel shows the current programme and its description`() {
        openLive()
        waitForText("Sportkanalen")

        compose.onNodeWithTag("live_info").assertExists()
        waitForText("Live från arenan.")
        assertTrue(
            compose.onAllNodesWithText("HÄRNÄST", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
    }

    @Test
    fun `info can be hidden and shown again`() {
        openLive()
        waitForText("Sportkanalen")
        compose.onNodeWithTag("live_info").assertExists()

        compose.onNodeWithTag("live_toggle_info").performTouchInput { click() }

        compose.onNodeWithTag("live_info").assertDoesNotExist()
        // The mini EPG is part of the channel information, so it goes away with the panel.
        assertTrue(
            compose.onAllNodesWithText("Nästa sport", substring = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )

        compose.onNodeWithTag("live_toggle_info").performTouchInput { click() }
        compose.onNodeWithTag("live_info").assertExists()
    }

    @Test
    fun `favourite can be toggled from the channel row and the info panel`() {
        openLive()
        waitForText("Sportkanalen")

        compose.onNodeWithTag("live_fav_xt_101").performTouchInput { click() }
        compose.waitForIdle()
        assertTrue(
            "row star should store the favourite, was ${favoritesStore.load("xt")}",
            favoritesStore.load("xt").contains("live:xt_101"),
        )

        compose.onNodeWithTag("live_info_favorite").performClick()
        compose.waitForIdle()
        assertTrue(
            "info star should remove the favourite, was ${favoritesStore.load("xt")}",
            favoritesStore.load("xt").isEmpty(),
        )
    }

    @Test
    fun `channel up and down zap through the provider order`() {
        openLive()
        waitForText("Sportkanalen")

        // The first channel is selected; "ner" moves to the second one.
        compose.onNodeWithTag("live_info_next").performTouchInput { click() }
        compose.waitForIdle()
        assertEquals("Nyhetskanalen", lastSession?.request?.title)
        assertEquals(1, lastSession?.liveIndex)

        compose.onNodeWithTag("live_info_prev").performTouchInput { click() }
        compose.waitForIdle()
        assertEquals("Sportkanalen", lastSession?.request?.title)
        assertEquals(0, lastSession?.liveIndex)
    }

    @Test
    fun `zapping wraps around at the ends of the list`() {
        openLive()
        waitForText("Sportkanalen")

        compose.onNodeWithTag("live_info_prev").performTouchInput { click() }

        compose.waitForIdle()
        assertEquals("Nyhetskanalen", lastSession?.request?.title)
    }

    @Test
    fun `playing a channel hands the whole channel list to the player`() {
        openLive()
        waitForText("Sportkanalen")

        compose.onNodeWithTag("live_channel_xt_102").performTouchInput { click() }

        compose.waitForIdle()
        val session = checkNotNull(lastSession)
        assertEquals("Nyhetskanalen", session.request.title)
        assertTrue("live playback should be zappable", session.canZap)
        assertEquals(2, session.liveChannels.size)
        assertEquals(1, session.liveIndex)
    }

    @Test
    fun `the guide shortcut opens the full tv guide`() {
        openLive()
        waitForText("Sportkanalen")

        compose.onNodeWithTag("live_open_guide").performTouchInput { click() }

        compose.onNodeWithTag("guide_pane").assertExists()
    }

    @Test
    fun `a channel without guide data still shows its group without invented programmes`() {
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = FakeRepository(
                        channels = listOf(channels[1].copy(epgChannelId = null)),
                        guide = GuideResult.Empty(UserMessage(R.string.guide_empty_no_programmes)),
                    ),
                    favoritesStore = favoritesStore,
                    continueWatchingStore = ContinueWatchingStore(
                        ApplicationProvider.getApplicationContext<Context>(),
                    ),
                    connectionTester = XtreamConnectionTester {
                        XtreamAccount(username = "testuser", status = "Active", isActive = true)
                    },
                    onBack = {},
                    onPlay = { lastSession = it },
                    onOpenDemo = {},
                    onProfileSaved = {},
                    onProfileDeleted = {},
                )
            }
        }
        compose.onNodeWithTag("rail_live").performTouchInput { click() }

        waitForText("Nyhetskanalen")
        compose.onNodeWithTag("live_info_no_epg").assertExists()
        compose.onNodeWithText("Leverantören skickar ingen programinformation för den här kanalen.")
            .assertExists()
    }
}
