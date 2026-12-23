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
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.ContinueWatchingEntry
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The MYTVOnline+-shaped phone workspace on a portrait phone: the five-icon bottom bar must reach
 * the live, movie and series catalogs, the series detail must list its episodes, the continue
 * watching row can be switched off in user preferences, and the gear opens settings.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class MytvLibraryShellTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private val source = PlaylistSource(
        id = "xt_mobile",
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
            sourceId = "xt_mobile",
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
    fun `bottom navigation reaches live movies and series`() {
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
    fun `series detail lists the episodes for touch`() {
        setShell()
        waitForTag("mytv_home")

        compose.onNodeWithTag("mytv_tab_library").performClick()
        waitForTag("mytv_library_tab_series")
        compose.onNodeWithTag("mytv_library_tab_series").performClick()
        waitForTag("mytv_series_group_Drama")
        compose.onNodeWithTag("mytv_series_group_Drama").performClick()
        waitForText("Testserie")
        compose.onAllNodesWithText("Testserie")[0].performClick()

        waitForTag("mytv_episode_ep_1")
        compose.onNodeWithTag("mytv_series_detail").assertExists()
        compose.onNodeWithTag("mytv_episode_ep_1").assertExists()
        compose.onNodeWithTag("mytv_detail_play").assertExists()
    }

    @Test
    fun `the continue watching row can be switched off on a phone`() {
        container.continueWatchingStore.record(
            "xt_mobile",
            ContinueWatchingEntry(
                key = "vod:vod_501",
                title = "Testfilm Ett",
                positionMs = 600_000,
                durationMs = 3_600_000,
            ),
        )
        setShell()
        waitForTag("mytv_home")
        waitForText("Fortsätt titta")

        compose.onNodeWithTag("mobile_open_settings").performClick()
        waitForTag("mobile_settings")
        compose.onNodeWithTag("mytv_settings_prefs").performClick()
        waitForTag("mytv_user_prefs")
        compose.onNodeWithTag("btn_show_continue_off").performClick()
        compose.waitForIdle()

        compose.runOnIdle {
            assertFalse(
                CatalogSettings(ApplicationProvider.getApplicationContext())
                    .showContinueWatching("xt_mobile"),
            )
            assertEquals(
                "switching the row off must not clear a position",
                1,
                container.continueWatchingStore.resumable("xt_mobile").size,
            )
        }
    }

    @Test
    fun `settings open from the gear in a phone layout`() {
        setShell()
        waitForTag("mytv_home")

        compose.onNodeWithTag("mobile_open_settings").performClick()
        waitForTag("mobile_settings")
        compose.onNodeWithTag("mobile_settings").assertExists()
        compose.onNodeWithTag("mytv_settings_sources").assertExists()

        compose.onNodeWithTag("mytv_settings_prefs").performClick()
        waitForTag("mytv_user_prefs")
        compose.onNodeWithTag("btn_clear_favorites").assertExists()
        compose.onNodeWithTag("btn_clear_continue").assertExists()
    }
}
