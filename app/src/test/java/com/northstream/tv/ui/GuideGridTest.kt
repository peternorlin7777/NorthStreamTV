package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.ui.PlaybackSession
import com.northstream.tv.ui.library.LibraryScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class GuideGridTest {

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

    private val sportChannel = Channel(
        id = "xt_101",
        name = "Sportkanalen",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
        groupTitle = "Sport",
        sourceId = "xt",
        providerId = "101",
        epgChannelId = "sport1.se",
    )

    private val newsChannel = Channel(
        id = "xt_102",
        name = "Nyhetskanalen",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/102.m3u8",
        groupTitle = "Nyheter",
        sourceId = "xt",
        providerId = "102",
        epgChannelId = "nyheter.se",
    )

    private val now = System.currentTimeMillis()
    private val windowStart = now - 60 * 60 * 1000
    private val windowEnd = now + 11 * 60 * 60 * 1000

    private val currentStart = now - 30 * 60 * 1000
    private val currentEnd = now + 30 * 60 * 1000

    private val guideResult = GuideResult.Ready(
        channels = listOf(
            GuideChannel(
                channel = sportChannel,
                programmes = listOf(
                    GuideProgramme(
                        id = "xmltv:sport1.se:$currentStart",
                        channelId = "sport1.se",
                        title = "Pågående program",
                        description = "Sport med kommentator.",
                        startMillis = currentStart,
                        endMillis = currentEnd,
                    ),
                    GuideProgramme(
                        id = "xmltv:sport1.se:${currentEnd}",
                        channelId = "sport1.se",
                        title = "Nästa program",
                        description = "",
                        startMillis = currentEnd,
                        endMillis = currentEnd + 60 * 60 * 1000,
                    ),
                ),
            ),
            GuideChannel(
                channel = newsChannel,
                programmes = listOf(
                    GuideProgramme(
                        id = "xmltv:nyheter.se:$currentStart",
                        channelId = "nyheter.se",
                        title = "Nyheter nu",
                        description = "",
                        startMillis = currentStart,
                        endMillis = currentEnd,
                    ),
                ),
            ),
        ),
        windowStartMillis = windowStart,
        windowEndMillis = windowEnd,
        channelsWithoutEpg = 1,
    )

    private class FakeRepository(
        var guide: GuideResult,
        var channels: List<Channel> = emptyList(),
    ) : ContentRepository {
        val guideRequests = mutableListOf<Boolean>()
        var lastWindow: Pair<Long, Long>? = null

        override suspend fun live(source: PlaylistSource) = Playlist(
            sourceId = source.id,
            categories = listOf(Category("c1", "Sport")),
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
        ): GuideResult {
            guideRequests += force
            lastWindow = windowStartMillis to windowEndMillis
            return guide
        }
    }

    private lateinit var favoritesStore: FavoritesStore
    private var lastRequest: PlaybackRequest? = null
    private var lastSession: PlaybackSession? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        favoritesStore = FavoritesStore(context)
        lastRequest = null
    }

    private fun gridChannels() = listOf(sportChannel, newsChannel)

    private fun setGuide(repository: ContentRepository) {
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = repository,
                    favoritesStore = favoritesStore,
                    continueWatchingStore = ContinueWatchingStore(
                        ApplicationProvider.getApplicationContext<Context>(),
                    ),
                    connectionTester = XtreamConnectionTester {
                        XtreamAccount(username = "testuser", status = "Active", isActive = true)
                    },
                    onBack = {},
                    onPlay = {
                        lastSession = it
                        lastRequest = it.request
                    },
                    onOpenDemo = {},
                    onProfileSaved = {},
                    onProfileDeleted = {},
                )
            }
        }
        compose.onNodeWithTag("rail_guide").performTouchInput { click() }
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `grid shows channels and programmes on a timeline`() {
        setGuide(FakeRepository(guideResult, gridChannels()))

        waitForText("Pågående program")
        compose.onNodeWithTag("guide_pane").assertExists()
        compose.onNodeWithTag("guide_programme_xmltv:sport1.se:$currentStart").assertExists()
        compose.onNodeWithTag("guide_programme_xmltv:nyheter.se:$currentStart").assertExists()
        // Channels without programme data are counted instead of being invented.
        waitForText("saknar programinformation", substring = true)
    }

    @Test
    fun `the programme that is on air is marked as running`() {
        setGuide(FakeRepository(guideResult, gridChannels()))

        waitForText("Pågående program")
        assertTrue(
            compose.onAllNodesWithText("PÅGÅR", substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun `programme details show description channel and times and can start playback`() {
        setGuide(FakeRepository(guideResult, gridChannels()))
        waitForText("Pågående program")

        compose.onNodeWithTag("guide_programme_xmltv:sport1.se:$currentStart")
            .performTouchInput { click() }

        compose.onNodeWithTag("guide_details").assertExists()
        compose.onNodeWithText("Sport med kommentator.").assertExists()
        // Details show the channel and the programme's time span.
        assertTrue(
            compose.onAllNodesWithText("Sportkanalen", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
        assertTrue(
            compose.onAllNodesWithText("PÅGÅR NU", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )

        compose.onNodeWithTag("guide_details_play").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals("Sportkanalen", lastRequest?.title)
            assertTrue(lastRequest?.sources?.first()?.url?.endsWith("/101.m3u8") == true)
        }
    }

    @Test
    fun `favourite filter keeps only favourite channels in the grid`() {
        favoritesStore.toggle("xt", FavoriteKind.CHANNEL, "xt_101")
        setGuide(FakeRepository(guideResult, gridChannels()))
        waitForText("Pågående program")

        compose.onNodeWithTag("guide_filter_favorites").performTouchInput { click() }

        compose.onNodeWithTag("guide_programme_xmltv:sport1.se:$currentStart").assertExists()
        compose.onNodeWithTag("guide_programme_xmltv:nyheter.se:$currentStart").assertDoesNotExist()
    }

    @Test
    fun `refresh forces a new guide request`() {
        val repository = FakeRepository(guideResult, gridChannels())
        setGuide(repository)
        waitForText("Pågående program")

        compose.onNodeWithTag("guide_refresh").performTouchInput { click() }

        compose.waitUntil(timeoutMillis = 10_000) { repository.guideRequests.contains(true) }
        assertFalse(repository.guideRequests.isEmpty())
    }

    @Test
    fun `the guide fetches a full day so panning never needs a reload`() {
        val repository = FakeRepository(guideResult, gridChannels())
        setGuide(repository)
        waitForText("Pågående program")

        compose.waitUntil(timeoutMillis = 10_000) { repository.lastWindow != null }
        val (start, end) = checkNotNull(repository.lastWindow)
        assertEquals(24 * 60 * 60 * 1000L, end - start)

        val requestsBefore = repository.guideRequests.size
        compose.onNodeWithTag("guide_pan_forward").performTouchInput { click() }
        compose.onNodeWithTag("guide_visible_span").assertExists()
        compose.onNodeWithTag("guide_pan_back").performTouchInput { click() }
        compose.onNodeWithTag("guide_pan_now").performTouchInput { click() }

        // Panning is local state, not another XMLTV download.
        assertEquals(requestsBefore, repository.guideRequests.size)
    }

    @Test
    fun `missing guide falls back to per-channel listings`() {
        setGuide(
            FakeRepository(
                guide = GuideResult.Empty(UserMessage(R.string.guide_empty_no_programmes)),
                channels = gridChannels(),
            ),
        )

        waitForText("Välj en kanal för att se programtablån från leverantören.", substring = true)
        compose.onNodeWithTag("guide_pane").assertExists()
    }

    @Test
    fun `failed guide shows an error with retry`() {
        setGuide(
            FakeRepository(
                guide = GuideResult.Failed(UserMessage(R.string.guide_error_timeout)),
                channels = gridChannels(),
            ),
        )

        waitForText("Kunde inte hämta TV-guiden", substring = true)
        compose.onNodeWithText("TV-guiden svarade inte i tid. Kontrollera nätverket och försök igen.").assertExists()
        compose.onNodeWithTag("btn_guide_retry").assertExists()
        // The header must report the failure too, not keep saying that it is still loading.
        compose.onNodeWithText("Programtablån kunde inte hämtas").assertExists()
        assertTrue(compose.onAllNodesWithText("Hämtar programtablå…").fetchSemanticsNodes().isEmpty())
    }
}
