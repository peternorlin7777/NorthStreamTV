package com.northstream.tv.ui.mytv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.local.CredentialCipher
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
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Navigation after a view closes in the MYTV phone shell.
 *
 * The new shell keeps the tab content composed under a movie detail overlay, so closing the
 * detail returns to the same catalog group. A search hit opens the detail over the tabs; closing
 * it lands on Home, and opening search again keeps the typed query. Opening settings from the
 * gear hides the tab bar, and closing settings brings back the tab bar and Home.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class MytvFocusRestoreTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private lateinit var scenario: ActivityScenario<ComponentActivity>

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
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
    }

    @After
    fun tearDown() {
        scenario.close()
    }

    private fun start() {
        val container = AppContainer(context, cipher)
        val repository = FakeRepository(channels, movies, series, detail)
        scenario.onActivity { activity ->
            activity.setContent {
                NorthStreamMobileTheme {
                    MytvRoot(
                        source = source,
                        repository = repository,
                        container = container,
                        sources = listOf(source),
                        onBack = {},
                        onPlay = {},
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

    private fun waitForNoTag(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()
        }
    }

    /** The clickable card or row that carries [title]. */
    private fun card(title: String) = compose.onAllNodes(
        hasClickAction() and hasText(title, substring = true),
    )[0]

    @Test
    fun `closing a movie detail returns to the same catalog group`() {
        start()

        compose.onNodeWithTag("mytv_tab_library").performClick()
        waitForTag("mytv_movies_group_Action")
        compose.onNodeWithTag("mytv_movies_group_Action").performClick()
        waitForText("Testfilm Ett")

        card("Testfilm Ett").performClick()
        waitForTag("mytv_movie_detail")

        compose.onNodeWithTag("mytv_detail_back").performClick()
        waitForNoTag("mytv_movie_detail")

        compose.onNodeWithTag("mytv_movies_group_back").assertExists()
        waitForText("Testfilm Ett")
    }

    @Test
    fun `a search hit opens its detail and the search reopens with the query kept`() {
        start()

        compose.onNodeWithTag("mytv_open_search").performClick()
        waitForTag("mytv_search")
        compose.onNodeWithTag("mytv_search_field").performTextInput("Testfilm")
        waitForText("Testfilm Ett")

        card("Testfilm Ett").performClick()
        waitForTag("mytv_movie_detail")

        compose.onNodeWithTag("mytv_detail_back").performClick()
        waitForNoTag("mytv_movie_detail")
        waitForTag("mytv_home")

        compose.onNodeWithTag("mytv_open_search").performClick()
        waitForTag("mytv_search")
        waitForText("Testfilm Ett")
    }

    @Test
    fun `closing settings returns to Home with the tab bar back`() {
        start()

        compose.onNodeWithTag("mobile_open_settings").performClick()
        waitForTag("mobile_settings")
        compose.onNodeWithTag("mytv_tab_home").assertDoesNotExist()

        compose.onNodeWithTag("mytv_settings_back").performClick()
        waitForNoTag("mobile_settings")
        waitForTag("mytv_home")
        compose.onNodeWithTag("mytv_tab_home").assertExists()
    }
}
