package com.northstream.tv.ui.mobile

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Episode
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.Season
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.StreamKind
import com.northstream.tv.data.model.XtreamAccount
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The card, hit or rail entry that opened a view takes the focus back when the view closes, so a
 * viewer who left the grid with the D-pad continues where they were instead of starting over.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h800dp")
class MobileFocusRestoreTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val source = PlaylistSource(
        id = "xt_focus",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val channels = listOf(
        Channel(
            id = "xt_101",
            name = "Testkanal Ett",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
            groupTitle = "Sport",
            sourceId = "xt_focus",
        ),
    )

    private val movies = listOf(
        Movie(
            id = "vod_501",
            name = "Testfilm Ett",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
            groupTitle = "Action",
            plot = "En film med handling.",
        ),
    )

    private val series = listOf(
        SeriesSummary(
            id = "series_900",
            providerId = "900",
            name = "Testserie",
            groupTitle = "Drama",
        ),
    )

    private val detail = SeriesDetail(
        id = "series_900",
        name = "Testserie",
        seasons = listOf(
            Season(
                number = 1,
                name = "Säsong 1",
                episodes = listOf(
                    Episode(
                        id = "ep_1",
                        title = "Första avsnittet",
                        season = 1,
                        number = 1,
                        streamUrl = "http://panel.example:8080/series/testuser/synthetic-pass/7001.mp4",
                        duration = "00:45:00",
                    ),
                ),
            ),
        ),
    )

    private class FakeRepository(
        private val channels: List<Channel>,
        private val movies: List<Movie>,
        private val series: List<SeriesSummary>,
        private val detail: SeriesDetail,
    ) : ContentRepository {

        override suspend fun live(source: PlaylistSource) = Playlist(
            sourceId = source.id,
            categories = listOf(Category("c1", "Sport")),
            channels = channels,
        )

        override suspend fun movies(source: PlaylistSource) = Catalog(
            listOf(Category("m1", "Action", StreamKind.MOVIE)),
            movies,
        )

        override suspend fun series(source: PlaylistSource) = Catalog(
            listOf(Category("s1", "Drama", StreamKind.SERIES)),
            series,
        )

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = detail

        override suspend fun epg(
            source: PlaylistSource,
            channel: Channel,
            limit: Int,
        ): List<EpgEntry> = emptyList()

        override suspend fun account(source: PlaylistSource) = XtreamAccount(
            username = "testuser",
            status = "Active",
            isActive = true,
            maxConnections = 2,
            activeConnections = 0,
            allowedOutputFormats = listOf("m3u8"),
        )
    }

    @Before
    fun setUp() {
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_catalogs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private fun setTablet() {
        compose.setContent {
            NorthStreamMobileTheme {
                MobileLibraryScreen(
                    source = source,
                    repository = FakeRepository(channels, movies, series, detail),
                    favoritesStore = FavoritesStore(context),
                    continueWatchingStore = ContinueWatchingStore(context),
                    connectionTester = XtreamConnectionTester {
                        error("The connection tester is not used in this test")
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

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** The clickable card or row that carries [title], i.e. the node the D-pad would land on. */
    private fun card(title: String) = compose.onAllNodes(
        hasClickAction() and hasText(title, substring = true),
    )[0]

    private fun closeOpenView() {
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `catalog card takes focus back when the movie detail closes`() {
        setTablet()

        compose.onNodeWithTag("mobile_rail_movies").performClick()
        waitForText("Testfilm Ett")

        card("Testfilm Ett").performSemanticsAction(SemanticsActions.RequestFocus)
        card("Testfilm Ett").performClick()
        waitForText("En film med handling.")

        closeOpenView()

        card("Testfilm Ett").assertIsFocused()
    }

    @Test
    fun `search hit takes focus back when the movie detail closes`() {
        setTablet()

        compose.onNodeWithTag("mobile_rail_search").performClick()
        compose.onNodeWithTag("mobile_search_field").performTextInput("Testfilm")
        waitForText("Testfilm Ett")

        card("Testfilm Ett").performSemanticsAction(SemanticsActions.RequestFocus)
        card("Testfilm Ett").performClick()
        waitForText("En film med handling.")

        closeOpenView()

        card("Testfilm Ett").assertIsFocused()
    }

    @Test
    fun `rail settings takes focus back when settings close`() {
        setTablet()

        compose.onNodeWithTag("mobile_rail_settings")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        compose.onNodeWithTag("mobile_rail_settings").performClick()
        waitForText("Profil")

        closeOpenView()

        compose.onNodeWithTag("mobile_rail_settings").assertIsFocused()
    }
}
