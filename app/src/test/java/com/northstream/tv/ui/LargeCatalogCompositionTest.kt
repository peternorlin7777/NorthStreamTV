package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * How much of a large catalog is actually composed.
 *
 * A TV list must only build what is on screen: the measurement prints the number of composed
 * channel rows and programme blocks so the same numbers can be read off before and after a
 * change, and the assertions keep the lazy behaviour from regressing.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class LargeCatalogCompositionTest {

    @get:Rule
    val compose = createComposeRule()

    private val source = PlaylistSource(
        id = "xt",
        name = "Storpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val now = System.currentTimeMillis()

    private val channels = (1..80).map { index ->
        Channel(
            id = "xt_$index",
            name = "Kanal $index",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/$index.m3u8",
            groupTitle = "Grupp ${index % 4}",
            sourceId = "xt",
            providerId = index.toString(),
            epgChannelId = "kanal$index.se",
            number = 100 + index,
        )
    }

    private val windowStart = now - 6 * 60 * 60 * 1000L
    private val windowEnd = windowStart + 24 * 60 * 60 * 1000L

    private val guide = GuideResult.Ready(
        channels = channels.map { channel ->
            GuideChannel(
                channel = channel,
                programmes = (0 until 48).map { slot ->
                    GuideProgramme(
                        id = "p_${channel.id}_$slot",
                        channelId = channel.epgChannelId.orEmpty(),
                        title = "Program ${slot + 1}",
                        description = "",
                        startMillis = windowStart + slot * 30 * 60 * 1000L,
                        endMillis = windowStart + (slot + 1) * 30 * 60 * 1000L,
                    )
                },
            )
        },
        windowStartMillis = windowStart,
        windowEndMillis = windowEnd,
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
    }

    private fun countNodes(tagPrefix: String): Int = compose.onAllNodes(
        SemanticsMatcher("test tag starts with $tagPrefix") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(tagPrefix) == true
        },
    ).fetchSemanticsNodes().size

    private fun open() {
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
                    onPlay = {},
                    onOpenDemo = {},
                    onProfileSaved = {},
                    onProfileDeleted = {},
                )
            }
        }
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(timeoutMillis = 15_000) {
            countNodes(tag) > 0
        }
    }

    @Test
    fun `a large guide and a large channel list only compose what is on screen`() {
        open()

        compose.onNodeWithTag("rail_guide").performTouchInput { click() }
        waitForTag("guide_programme_")
        val guideProgrammes = countNodes("guide_programme_")

        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitForTag("live_channel_")
        val liveChannels = countNodes("live_channel_")
        val liveProgrammes = countNodes("live_programme_")

        println(
            "MEASURE guide programmes=$guideProgrammes of ${channels.size * 48} possible; " +
                "live rows=$liveChannels of ${channels.size}, live programmes=$liveProgrammes",
        )

        // The measured values are ~80 guide blocks (of 3840) and ~126 live blocks (of 432
        // before the change): only the visible part of each row is built.
        assertTrue("a full day of programmes composed for every guide row", guideProgrammes < 200)
        assertTrue("all 80 channel rows composed in the live list", liveChannels < channels.size)
        assertTrue("a full day of programmes composed for every live row", liveProgrammes < 200)
    }
}
