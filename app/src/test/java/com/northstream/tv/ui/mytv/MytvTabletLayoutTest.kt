package com.northstream.tv.ui.mytv

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The MYTV workspace on a wide landscape window: the same bottom bar and gear still reach the
 * catalogs and settings, the old permanent phone rail is gone, and a movie detail keeps its play
 * action on the wide page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h800dp")
class MytvTabletLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private val source = PlaylistSource(
        id = "xt_tablet",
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
            sourceId = "xt_tablet",
        ),
    )

    private val movies = listOf(
        Movie(
            id = "vod_501",
            name = "Testfilm Ett",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
            groupTitle = "Action",
            rating = "7.9",
            addedAtSeconds = 1_700_000_000L,
        ),
    )

    private val series = listOf(
        SeriesSummary(
            id = "series_900",
            providerId = "900",
            name = "Testserie",
            groupTitle = "Drama",
            rating = "8.2",
            addedAtSeconds = 1_700_000_000L,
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

    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        for (name in listOf(
            "northstream_sources",
            "northstream_favorites",
            "northstream_playback",
            "northstream_catalogs",
            "northstream_mytv_sources",
            "northstream_mytv_search",
        )) {
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        container = AppContainer(context, cipher)
    }

    private fun setShell() {
        compose.setContent {
            NorthStreamMobileTheme {
                MytvRoot(
                    source = source,
                    repository = FakeRepository(channels, movies, series, detail),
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

    @Test
    fun `tablet keeps the bottom bar and no old rail`() {
        setShell()
        waitForTag("mytv_home")

        compose.onNodeWithTag("mytv_tab_home").assertExists()
        compose.onNodeWithTag("mytv_tab_live").assertExists()
        compose.onNodeWithTag("mytv_tab_library").assertExists()
        compose.onNodeWithTag("mytv_tab_continue").assertExists()
        compose.onNodeWithTag("mytv_tab_favorites").assertExists()
        compose.onNodeWithTag("mobile_rail_movies").assertDoesNotExist()
        compose.onNodeWithTag("mobile_rail_settings").assertDoesNotExist()
    }

    @Test
    fun `bottom bar reaches the catalogs on a wide window`() {
        setShell()
        waitForTag("mytv_home")

        compose.onNodeWithTag("mytv_tab_live").performClick()
        waitForText("TESTKANAL ETT")

        compose.onNodeWithTag("mytv_tab_library").performClick()
        waitForTag("mytv_movies_group_Action")
        compose.onNodeWithTag("mytv_movies_group_Action").performClick()
        waitForText("Testfilm Ett")

        compose.onNodeWithTag("mytv_library_tab_series").performClick()
        waitForTag("mytv_series_group_Drama")
        compose.onNodeWithTag("mytv_series_group_Drama").performClick()
        waitForText("Testserie")
    }

    @Test
    fun `settings open from the gear on a wide window`() {
        setShell()
        waitForTag("mytv_home")

        compose.onNodeWithTag("mobile_open_settings").performClick()
        waitForTag("mobile_settings")
        compose.onNodeWithTag("mobile_settings").assertExists()
        compose.onNodeWithTag("mytv_settings_sources").assertExists()
        compose.onNodeWithTag("mytv_settings_backup").assertExists()
        compose.onNodeWithTag("mytv_settings_prefs").assertExists()
    }

    @Test
    fun `wide movie detail keeps its play action`() {
        setShell()
        waitForTag("mytv_home")

        compose.onNodeWithTag("mytv_tab_library").performClick()
        waitForTag("mytv_movies_group_Action")
        compose.onNodeWithTag("mytv_movies_group_Action").performClick()
        waitForText("Testfilm Ett")
        compose.onAllNodesWithText("Testfilm Ett")[0].performClick()

        waitForTag("mytv_movie_detail")
        compose.onNodeWithTag("mytv_movie_detail").assertExists()
        compose.onNodeWithTag("mytv_detail_play").assertExists()
    }
}
