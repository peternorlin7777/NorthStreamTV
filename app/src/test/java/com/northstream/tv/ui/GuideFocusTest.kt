package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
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
import com.northstream.tv.ui.library.LibraryScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Focus in the TV guide: it must always land on a cell that exists, come back to the cell the
 * programme card was opened from, survive a filter that hides that cell, and never leave the
 * remote without a focus target when there is no programme data.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class GuideFocusTest {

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

    private val channels = (1..3).map { index ->
        Channel(
            id = "xt_g$index",
            name = "Guidekanal $index",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/${200 + index}.m3u8",
            groupTitle = "Grupp",
            sourceId = "xt",
            providerId = "${200 + index}",
            epgChannelId = "kanal$index.se",
            number = 200 + index,
        )
    }

    private fun programme(channel: Channel, suffix: String, startOffset: Long, endOffset: Long) =
        GuideProgramme(
            id = "p_${channel.id}_$suffix",
            channelId = channel.epgChannelId.orEmpty(),
            title = "Program $suffix",
            description = "",
            startMillis = now + startOffset,
            endMillis = now + endOffset,
        )

    private val guide = GuideResult.Ready(
        channels = channels.map { channel ->
            GuideChannel(
                channel = channel,
                programmes = listOf(
                    programme(channel, "a", -60 * 60_000L, 0L),
                    programme(channel, "b", 0L, 60 * 60_000L),
                    programme(channel, "c", 60 * 60_000L, 120 * 60_000L),
                ),
            )
        },
        windowStartMillis = now - 60 * 60_000L,
        windowEndMillis = now + 120 * 60_000L,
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

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        favoritesStore = FavoritesStore(context)
        favoritesStore.toggle("xt", FavoriteKind.CHANNEL, channels[0].id)
        favoritesStore.toggle("xt", FavoriteKind.CHANNEL, channels[2].id)
    }

    private fun setLibraryContent(guideResult: GuideResult = guide) {
        compose.setContent {
            NorthStreamTheme {
                LibraryScreen(
                    source = source,
                    repository = FakeRepository(channels, guideResult),
                    favoritesStore = favoritesStore,
                    continueWatchingStore = ContinueWatchingStore(
                        ApplicationProvider.getApplicationContext<Context>(),
                    ),
                    connectionTester = XtreamConnectionTester {
                        XtreamAccount(username = "testuser", status = "Active", isActive = true)
                    },
                    onBack = {},
                    onPlay = {},
                    onOpenDemo = {},
                    onProfileSaved = {},
                    onProfileDeleted = {},
                )
            }
        }
    }

    private fun openGuide(guideResult: GuideResult = guide) {
        setLibraryContent(guideResult)
        compose.onNodeWithTag("rail_guide").performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Guidekanal 1").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForFocus(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().singleOrNull()
                ?.config?.getOrNull(SemanticsProperties.Focused) == true
        }
    }

    private fun press(tag: String, key: Key) {
        compose.onNodeWithTag(tag).performKeyInput { pressKey(key) }
    }

    @Test
    fun `the guide opens with a focused programme cell`() {
        openGuide()
        waitForTag("guide_programme_p_xt_g1_b")

        waitForFocus("guide_programme_p_xt_g1_b")
    }

    @Test
    fun `the guide opened from the rail with the D-pad focuses a programme cell`() {
        setLibraryContent()

        // The remote is on the rail row, not on a touch target: this is the path a viewer takes
        // with the D-pad, where the guide used to open with the focus still on the rail.
        compose.onNodeWithTag("rail_guide").requestFocus()
        press("rail_guide", Key.DirectionCenter)
        waitForTag("guide_programme_p_xt_g1_b")
        waitForFocus("guide_programme_p_xt_g1_b")

        // OK on the focused cell opens the programme card.
        press("guide_programme_p_xt_g1_b", Key.DirectionCenter)
        waitForTag("guide_details")
    }

    @Test
    fun `closing the programme card returns the focus to the same cell`() {
        openGuide()
        waitForTag("guide_programme_p_xt_g1_b")
        waitForFocus("guide_programme_p_xt_g1_b")

        press("guide_programme_p_xt_g1_b", Key.DirectionCenter)
        waitForTag("guide_details")

        compose.onNodeWithTag("guide_details_close").performKeyInput { pressKey(Key.DirectionCenter) }

        waitForFocus("guide_programme_p_xt_g1_b")
    }

    @Test
    fun `the focus returns to the cell further down the grid, not to the first cell`() {
        openGuide()
        waitForTag("guide_programme_p_xt_g2_c")

        compose.onNodeWithTag("guide_programme_p_xt_g2_c").requestFocus()
        press("guide_programme_p_xt_g2_c", Key.DirectionCenter)
        waitForTag("guide_details")

        compose.onNodeWithTag("guide_details_close").performKeyInput { pressKey(Key.DirectionCenter) }

        waitForFocus("guide_programme_p_xt_g2_c")
    }

    @Test
    fun `a filter that hides the focused row moves the focus to a visible cell`() {
        openGuide()
        waitForTag("guide_programme_p_xt_g2_b")

        compose.onNodeWithTag("guide_programme_p_xt_g2_b").requestFocus()
        compose.onNodeWithTag("guide_filter_favorites").performTouchInput { click() }

        // The second channel is not a favourite: its row, and the focused cell with it, are gone.
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag("guide_programme_p_xt_g2_b").fetchSemanticsNodes().isEmpty()
        }
        waitForFocus("guide_programme_p_xt_g1_b")
    }

    @Test
    fun `a guide without programme data keeps the remote on a header control`() {
        val programmeLess = GuideResult.Ready(
            channels = channels.map { GuideChannel(channel = it, programmes = emptyList()) },
            windowStartMillis = now - 60 * 60_000L,
            windowEndMillis = now + 120 * 60_000L,
            channelsWithoutEpg = channels.size,
        )
        openGuide(programmeLess)

        waitForFocus("guide_filter_favorites")
        press("guide_filter_favorites", Key.DirectionRight)
        assertTrue(compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `an empty guide still leaves a focus target for the D-pad`() {
        openGuide(GuideResult.Empty(UserMessage(R.string.guide_status_unavailable)))

        waitForTag("guide_pane")
        compose.waitForIdle()
        assertTrue(compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty())
    }
}
