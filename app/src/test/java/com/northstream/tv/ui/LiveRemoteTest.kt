package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.epg.GuideChannel
import com.northstream.tv.data.epg.GuideProgramme
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoriteKind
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The TV remote in Live: channel keys must walk the list on screen, and the favourite star must
 * be reachable and operable with the D-pad without starting the channel.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class LiveRemoteTest {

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

    private val now = System.currentTimeMillis()

    private val channels = listOf(
        channel("xt_1", "Sport ett", "Sport", 101),
        channel("xt_2", "Nyhet två", "Nyheter", 102),
        channel("xt_3", "Sport tre", "Sport", 103),
        channel("xt_4", "Film fyra", "Film", 104),
    )

    private fun channel(id: String, name: String, group: String, number: Int) = Channel(
        id = id,
        name = name,
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/$number.m3u8",
        groupTitle = group,
        sourceId = "xt",
        providerId = number.toString(),
        epgChannelId = "$id.se",
        number = number,
    )

    private val guide = GuideResult.Ready(
        channels = channels.map { channel ->
            GuideChannel(
                channel = channel,
                programmes = listOf(
                    GuideProgramme(
                        id = "p_${channel.id}_now",
                        channelId = channel.epgChannelId.orEmpty(),
                        title = "Pågår ${channel.name}",
                        description = "",
                        startMillis = now - 30 * 60 * 1000,
                        endMillis = now + 30 * 60 * 1000,
                    ),
                    GuideProgramme(
                        id = "p_${channel.id}_next",
                        channelId = channel.epgChannelId.orEmpty(),
                        title = "Nästa ${channel.name}",
                        description = "",
                        startMillis = now + 30 * 60 * 1000,
                        endMillis = now + 90 * 60 * 1000,
                    ),
                ),
            )
        },
        windowStartMillis = now - 3 * 60 * 60 * 1000,
        windowEndMillis = now + 3 * 60 * 60 * 1000,
    )

    private class FakeRepository(
        private val channels: List<Channel>,
        private val guide: GuideResult,
    ) : ContentRepository {
        override suspend fun live(source: PlaylistSource) = Playlist(
            sourceId = source.id,
            categories = channels.map { Category(it.groupTitle, it.groupTitle) }.distinct(),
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
        favoritesStore.toggle("xt", FavoriteKind.CHANNEL, "xt_2")
        favoritesStore.toggle("xt", FavoriteKind.CHANNEL, "xt_4")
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
        waitForText("Sport ett")
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun press(tag: String, key: Key) {
        compose.onNodeWithTag(tag).performKeyInput { pressKey(key) }
    }

    private fun playedIds(): List<String> = lastSession?.liveChannels?.map { it.id }.orEmpty()

    private fun playedId(): String? = lastSession?.let { it.liveChannels.getOrNull(it.liveIndex)?.id }

    @Test
    fun `channel keys walk the unfiltered list and wrap at the ends`() {
        openLive()
        compose.onNodeWithTag("live_channel_xt_1").requestFocus()

        press("live_channel_xt_1", Key.ChannelUp)
        assertEquals(listOf("xt_1", "xt_2", "xt_3", "xt_4"), playedIds())
        assertEquals("xt_4", playedId())

        press("live_channel_xt_1", Key.ChannelDown)
        assertEquals("xt_1", playedId())

        press("live_channel_xt_1", Key.ChannelDown)
        assertEquals("xt_2", playedId())
    }

    @Test
    fun `channel keys stay inside the active category filter`() {
        openLive()
        compose.onNodeWithTag("live_category_Sport").performTouchInput { click() }
        waitForTag("live_channel_xt_3")
        compose.onNodeWithTag("live_channel_xt_1").requestFocus()

        press("live_channel_xt_1", Key.ChannelDown)
        assertEquals(listOf("xt_1", "xt_3"), playedIds())
        assertEquals("xt_3", playedId())

        // The last visible channel wraps to the first visible one, not to a hidden channel.
        press("live_channel_xt_1", Key.ChannelDown)
        assertEquals("xt_1", playedId())

        press("live_channel_xt_1", Key.ChannelUp)
        assertEquals("xt_3", playedId())
    }

    @Test
    fun `channel keys stay inside the favourite filter`() {
        openLive()
        compose.onNodeWithTag("live_fav_filter").performTouchInput { click() }
        waitForTag("live_channel_xt_2")
        compose.onNodeWithTag("live_channel_xt_2").requestFocus()

        press("live_channel_xt_2", Key.ChannelDown)
        assertEquals(listOf("xt_2", "xt_4"), playedIds())
        assertEquals("xt_4", playedId())

        press("live_channel_xt_2", Key.ChannelDown)
        assertEquals("xt_2", playedId())
    }

    @Test
    fun `a filter change does not keep a stale zap position`() {
        openLive()
        // Watch a channel that the next filter hides (the last one in the catalog).
        compose.onNodeWithTag("live_channel_xt_4").performTouchInput { click() }
        compose.onNodeWithTag("live_category_Sport").performTouchInput { click() }
        waitForTag("live_channel_xt_3")
        compose.onNodeWithTag("live_channel_xt_1").requestFocus()

        press("live_channel_xt_1", Key.ChannelDown)
        assertEquals(listOf("xt_1", "xt_3"), playedIds())
        // The zap restarted from the first visible channel and stepped to the second. Counting on
        // from the hidden channel would have fallen back to the catalog's first channel instead.
        assertEquals("xt_3", playedId())
    }

    @Test
    fun `the channel row star is reachable with the D-pad and toggles without playing`() {
        openLive()

        compose.onNodeWithTag("live_channel_xt_1").requestFocus()
        press("live_channel_xt_1", Key.DirectionRight)
        compose.onNodeWithTag("live_fav_xt_1").assertIsFocused()

        press("live_fav_xt_1", Key.DirectionCenter)

        assertTrue(favoritesStore.isFavorite("xt", "live:xt_1"))
        assertNull(lastSession)
        compose.onNodeWithTag("live_fav_xt_1").assertIsFocused()
    }

    @Test
    fun `the info panel star toggles a favourite with OK`() {
        openLive()

        compose.onNodeWithTag("live_info_favorite").requestFocus()
        press("live_info_favorite", Key.DirectionCenter)

        assertTrue(favoritesStore.isFavorite("xt", "live:xt_1"))
        assertNull(lastSession)
        compose.onNodeWithTag("live_info_favorite").assertIsFocused()
    }

    @Test
    fun `un-starring in the favourite filter keeps the focus in the list`() {
        openLive()
        compose.onNodeWithTag("live_fav_filter").performTouchInput { click() }
        waitForTag("live_channel_xt_2")
        assertTrue(
            "the favourites filter hid the non-favourites",
            compose.onAllNodesWithTag("live_channel_xt_1").fetchSemanticsNodes().isEmpty(),
        )

        compose.onNodeWithTag("live_channel_xt_2").requestFocus()
        press("live_channel_xt_2", Key.DirectionRight)
        compose.onNodeWithTag("live_fav_xt_2").assertIsFocused()
        press("live_fav_xt_2", Key.DirectionCenter)

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag("live_fav_xt_2").fetchSemanticsNodes().isEmpty()
        }
        // The row disappeared with the star; the focus moved to the next visible channel.
        waitForTag("live_channel_xt_4")
        // The focus stayed on the favourites control that ran the filter, not on a disposed row.
        compose.onNodeWithTag("live_fav_filter").assertIsFocused()
    }

    // --- page keys and the search box (phase 10.7) ---------------------------

    @Test
    fun `PageUp does not change the channel while the search box is focused`() {
        openLive()
        compose.onNodeWithTag("live_channel_xt_1").requestFocus()
        press("live_channel_xt_1", Key.ChannelDown)
        assertEquals("xt_2", playedId())

        compose.onNodeWithTag("live_search").requestFocus()
        press("live_search", Key.PageUp)

        assertEquals("a page key in the search box must not change the channel", "xt_2", playedId())
    }

    @Test
    fun `PageDown does not change the channel while the search box is focused`() {
        openLive()
        compose.onNodeWithTag("live_channel_xt_1").requestFocus()
        press("live_channel_xt_1", Key.ChannelDown)
        assertEquals("xt_2", playedId())

        compose.onNodeWithTag("live_search").requestFocus()
        press("live_search", Key.PageDown)

        assertEquals("a page key in the search box must not change the channel", "xt_2", playedId())
    }

    @Test
    fun `page keys still change the channel when the channel list has the focus`() {
        openLive()
        compose.onNodeWithTag("live_channel_xt_1").requestFocus()

        press("live_channel_xt_1", Key.PageUp)
        assertEquals("page keys keep zapping in the list", "xt_4", playedId())

        press("live_channel_xt_1", Key.PageDown)
        assertEquals("xt_1", playedId())
    }

    @Test
    fun `channel keys still change the channel while the search box is focused`() {
        openLive()
        compose.onNodeWithTag("live_search").requestFocus()

        press("live_search", Key.ChannelDown)
        assertEquals("the dedicated channel keys are not text input", "xt_2", playedId())
    }

    @Test
    fun `typing in the search box still filters the list`() {
        openLive()
        compose.onNodeWithTag("live_search").requestFocus()

        compose.onNodeWithTag("live_search").performKeyInput {
            pressKey(Key.PageDown)
        }
        compose.onNodeWithTag("live_search").performTextInput("Film")

        waitForTag("live_channel_xt_4")
        assertTrue(
            "the filter keeps narrowing the list after a page key was pressed",
            compose.onAllNodesWithTag("live_channel_xt_1").fetchSemanticsNodes().isEmpty(),
        )
    }
}
