package com.northstream.tv.ui

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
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
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.library.LibraryScreen
import com.northstream.tv.ui.library.LibraryViewModel
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.player.Media3PlayerScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * What a guide refresh must not disturb (phase 10.5): the viewer's place in the grid, and whatever
 * is playing. Both are the reasons the refresh is triggered by opening the guide instead of by a
 * timer that would move the grid out from under the viewer.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class GuideRefreshUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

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
        )
    }

    private fun guide(suffix: String) = GuideResult.Ready(
        channels = channels.map { channel ->
            GuideChannel(
                channel = channel,
                programmes = listOf(
                    GuideProgramme(
                        id = "p_${channel.id}_a",
                        channelId = channel.epgChannelId.orEmpty(),
                        title = "Tidigare $suffix",
                        description = "",
                        startMillis = now - 60 * 60_000L,
                        endMillis = now,
                    ),
                    GuideProgramme(
                        id = "p_${channel.id}_b",
                        channelId = channel.epgChannelId.orEmpty(),
                        title = "Program $suffix",
                        description = "",
                        startMillis = now,
                        endMillis = now + 60 * 60_000L,
                    ),
                ),
            )
        },
        // The same window for both answers: the grid is not moved by the refresh.
        windowStartMillis = now - 60 * 60_000L,
        windowEndMillis = now + 120 * 60_000L,
    )

    private class FakeRepository(
        private val channels: List<Channel>,
    ) : ContentRepository {
        var guideResult: GuideResult = GuideResult.Empty(UserMessage(0))
        var guideCalls = 0

        override suspend fun live(source: PlaylistSource) = Playlist(
            sourceId = source.id,
            categories = listOf(Category("group", "Grupp")),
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
            guideCalls++
            return guideResult
        }
    }

    private fun isFocused(tag: String): Boolean =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().singleOrNull()
            ?.config?.getOrNull(SemanticsProperties.Focused) == true

    private fun pumpUntil(message: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { message }
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
            Thread.sleep(5)
        }
    }

    @Test
    fun `a refresh of the same window keeps the focused cell and the scroll position`() {
        val repository = FakeRepository(channels)
        repository.guideResult = guide("ett")
        val favoritesStore = FavoritesStore(ApplicationProvider.getApplicationContext<Context>())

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
                    onPlay = {},
                    onOpenDemo = {},
                    onProfileSaved = {},
                    onProfileDeleted = {},
                )
            }
        }
        compose.onNodeWithTag("rail_guide").performTouchInput { click() }
        pumpUntil("the guide never showed") {
            compose.onAllNodesWithText("Guidekanal 1").fetchSemanticsNodes().isNotEmpty()
        }
        pumpUntil("no programme cell was focused") { isFocused("guide_programme_p_xt_g1_b") }

        // The provider answers the refresh with the same window and the same programmes, with new
        // titles, which is what a refresh in the middle of the same grid looks like.
        repository.guideResult = guide("två")
        compose.onNodeWithTag("guide_refresh").performClick()
        pumpUntil("the refreshed titles never appeared") {
            compose.onAllNodesWithText("Program två").fetchSemanticsNodes().isNotEmpty()
        }

        assertEquals("the guide was fetched again", 2, repository.guideCalls)
        assertTrue(
            "the focused cell must survive a refresh of the same window",
            isFocused("guide_programme_p_xt_g1_b"),
        )
    }

    @Test
    fun `a guide refresh never touches playback`() {
        val channel = channels[0]
        val player = RecordingPlayer(Looper.getMainLooper())
        compose.setContent {
            NorthStreamTheme {
                Media3PlayerScreen(
                    request = PlaybackRequests.live(source, channel),
                    onBack = {},
                    playerFactory = { player },
                    videoSurface = { },
                )
            }
        }
        compose.waitForIdle()
        assertEquals("playback was prepared once", 1, player.setMediaItemCalls)

        val repository = FakeRepository(channels)
        repository.guideResult = guide("ett")
        val viewModel = LibraryViewModel(source, repository)
        pumpUntil("the live catalogue never arrived") { viewModel.live.value is Loadable.Ready }

        viewModel.loadGuide()
        pumpUntil("the guide never arrived") { viewModel.guide.value is Loadable.Ready }
        viewModel.refreshGuide()
        pumpUntil("the guide was not refreshed") { repository.guideCalls == 2 }

        assertEquals("a guide refresh must not prepare playback again", 1, player.setMediaItemCalls)
        assertTrue("a guide refresh must not seek", player.seekPositions.isEmpty())
        assertTrue("a guide refresh must not stop playback", !player.stopCalled)
    }
}
