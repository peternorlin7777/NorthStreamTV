package com.northstream.tv.ui.mytv

import android.content.Context
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A narrow window must stay usable: every main control has a size, sits inside the window, and
 * the content the viewer came for (the live channel row, a movie/series card, Home and Search)
 * starts inside the viewport from 228 dp up.
 *
 * The heights match the narrow-window regression from the old phone shell: 457 dp tall at 228-320
 * dp wide, and a landscape phone at 891 x 411 dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MytvNarrowLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private val source = PlaylistSource(
        id = "xt_narrow",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val channels = listOf(
        Channel(
            id = "xt_101",
            name = CHANNEL,
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
            groupTitle = "Sport",
            sourceId = "xt_narrow",
        ),
    )

    private val movies = listOf(
        Movie(
            id = "vod_501",
            name = MOVIE,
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
            name = SERIES,
            groupTitle = "Drama",
            rating = "8.2",
            addedAtSeconds = 1_700_000_000L,
        ),
    )

    private val detail = SeriesDetail(
        id = "series_900",
        name = SERIES,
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

    /**
     * A header control: it has to have a size and sit inside the window. This is the assertion
     * that failed before the old compact-header fix, when the title came out 0 dp wide.
     */
    private fun assertInsideWindow(
        name: String,
        node: SemanticsNodeInteraction,
        widthDp: Float,
        heightDp: Float,
    ) {
        val bounds = node.getUnclippedBoundsInRoot()
        assertTrue("$name has no width: $bounds", bounds.right - bounds.left > 0.dp)
        assertTrue("$name has no height: $bounds", bounds.bottom - bounds.top > 0.dp)
        assertTrue("$name starts left of the window: $bounds", bounds.left >= -SLACK)
        assertTrue("$name starts above the window: $bounds", bounds.top >= -SLACK)
        assertTrue(
            "$name ends right of the ${widthDp}dp window: $bounds",
            bounds.right <= widthDp.dp + SLACK,
        )
        assertTrue(
            "$name ends below the ${heightDp}dp window: $bounds",
            bounds.bottom <= heightDp.dp + SLACK,
        )
    }

    /**
     * A row of content: it has to be laid out and start inside the window. Its bottom may pass
     * the viewport of the scrolling container that holds it, which is normal for a tall card.
     */
    private fun assertContentRow(
        name: String,
        node: SemanticsNodeInteraction,
        widthDp: Float,
        heightDp: Float,
    ) {
        val bounds = node.getUnclippedBoundsInRoot()
        assertTrue("$name has no width: $bounds", bounds.right - bounds.left > 0.dp)
        assertTrue("$name has no height: $bounds", bounds.bottom - bounds.top > 0.dp)
        assertTrue("$name starts above the window: $bounds", bounds.top >= -SLACK)
        assertTrue(
            "$name starts below the ${heightDp}dp window: $bounds",
            bounds.top < heightDp.dp,
        )
        assertTrue(
            "$name ends right of the ${widthDp}dp window: $bounds",
            bounds.left < widthDp.dp,
        )
    }

    private fun boundedWidth(node: SemanticsNodeInteraction): Dp {
        val bounds = node.getUnclippedBoundsInRoot()
        return bounds.right - bounds.left
    }

    private fun assertAtLeast(name: String, node: SemanticsNodeInteraction, min: Dp) {
        val width = boundedWidth(node)
        assertTrue("$name is $width wide, less than $min", width >= min - SLACK)
    }

    /** Live-TV keeps its heading, search icon, both tabs, the first channel row and bottom bar. */
    private fun assertLiveIsUsable(widthDp: Float, heightDp: Float) {
        compose.onNodeWithTag("mytv_tab_live").performClick()
        waitForText(CHANNEL_UPPER)
        waitForTag("mytv_live")

        assertInsideWindow("live screen", compose.onNodeWithTag("mytv_live"), widthDp, heightDp)
        assertInsideWindow("live heading", compose.onNodeWithText("Live-TV"), widthDp, heightDp)
        assertInsideWindow(
            "live search icon",
            compose.onNodeWithContentDescription("Sök"),
            widthDp,
            heightDp,
        )
        assertInsideWindow(
            "channels tab",
            compose.onNodeWithTag("mytv_live_tab_channels"),
            widthDp,
            heightDp,
        )
        assertInsideWindow(
            "guide tab",
            compose.onNodeWithTag("mytv_live_tab_guide"),
            widthDp,
            heightDp,
        )
        assertInsideWindow("live channel row", compose.onNodeWithText(CHANNEL_UPPER), widthDp, heightDp)
        assertInsideWindow("bottom bar", compose.onNodeWithTag("mytv_tab_live"), widthDp, heightDp)
    }

    @Test
    @Config(qualifiers = "sv-w228dp-h457dp")
    fun `live is usable at 228 dp`() {
        setShell()

        assertLiveIsUsable(228f, 457f)
        assertAtLeast(
            "live channel name",
            compose.onNodeWithText(CHANNEL_UPPER),
            90.dp,
        )
    }

    @Test
    @Config(qualifiers = "sv-w280dp-h457dp")
    fun `live is usable at 280 dp`() {
        setShell()

        assertLiveIsUsable(280f, 457f)
        assertAtLeast("live channel name", compose.onNodeWithText(CHANNEL_UPPER), 90.dp)
    }

    @Test
    @Config(qualifiers = "sv-w320dp-h457dp")
    fun `live is usable at 320 dp`() {
        setShell()

        assertLiveIsUsable(320f, 457f)
    }

    @Test
    @Config(qualifiers = "sv-w360dp-h800dp")
    fun `live is usable at 360 dp`() {
        setShell()

        assertLiveIsUsable(360f, 800f)
    }

    @Test
    @Config(qualifiers = "sv-w411dp-h891dp")
    fun `live is usable at 411 dp`() {
        setShell()

        assertLiveIsUsable(411f, 891f)
    }

    @Test
    @Config(qualifiers = "sv-w891dp-h411dp")
    fun `a landscape phone keeps the compact header on one row`() {
        setShell()

        assertLiveIsUsable(891f, 411f)

        // The title and the search icon share the top row instead of stacking.
        val heading = compose.onNodeWithText("Live-TV").getUnclippedBoundsInRoot()
        val search = compose.onNodeWithContentDescription("Sök").getUnclippedBoundsInRoot()
        assertTrue(
            "the search icon sits outside the title row: heading=$heading search=$search",
            search.top < heading.bottom && search.bottom > heading.top,
        )

        // The two Live tabs share one row below the title.
        val channels = compose.onNodeWithTag("mytv_live_tab_channels").getUnclippedBoundsInRoot()
        val guide = compose.onNodeWithTag("mytv_live_tab_guide").getUnclippedBoundsInRoot()
        assertTrue(
            "the guide tab sits below the channels tab: channels=$channels guide=$guide",
            guide.top < channels.bottom && guide.bottom > channels.top,
        )
        assertTrue(
            "the tabs overlap the header: channels=$channels heading=$heading",
            channels.top >= heading.bottom - SLACK,
        )
    }

    /** Movies and Series keep the two tabs, the category row and a poster card at narrow widths. */
    private fun assertCatalogsAreUsable(widthDp: Float, heightDp: Float) {
        compose.onNodeWithTag("mytv_tab_library").performClick()
        waitForTag("mytv_movies_group_Action")
        waitForTag("mytv_movies_root")

        assertInsideWindow("movies root", compose.onNodeWithTag("mytv_movies_root"), widthDp, heightDp)
        assertInsideWindow(
            "vod tab",
            compose.onNodeWithTag("mytv_library_tab_vod"),
            widthDp,
            heightDp,
        )
        assertInsideWindow(
            "series tab",
            compose.onNodeWithTag("mytv_library_tab_series"),
            widthDp,
            heightDp,
        )
        assertInsideWindow(
            "movies category",
            compose.onNodeWithTag("mytv_movies_group_Action"),
            widthDp,
            heightDp,
        )

        compose.onNodeWithTag("mytv_movies_group_Action").performClick()
        waitForText(MOVIE)
        assertContentRow("movie card", compose.onAllNodesWithText(MOVIE)[0], widthDp, heightDp)

        compose.onNodeWithTag("mytv_library_tab_series").performClick()
        waitForTag("mytv_series_group_Drama")
        assertInsideWindow("series root", compose.onNodeWithTag("mytv_series_root"), widthDp, heightDp)
        assertInsideWindow(
            "series category",
            compose.onNodeWithTag("mytv_series_group_Drama"),
            widthDp,
            heightDp,
        )

        compose.onNodeWithTag("mytv_series_group_Drama").performClick()
        waitForText(SERIES)
        assertContentRow("series card", compose.onAllNodesWithText(SERIES)[0], widthDp, heightDp)
    }

    @Test
    @Config(qualifiers = "sv-w228dp-h457dp")
    fun `movie and series catalogs are usable at 228 dp`() {
        setShell()

        assertCatalogsAreUsable(228f, 457f)
    }

    @Test
    @Config(qualifiers = "sv-w320dp-h457dp")
    fun `movie and series catalogs are usable at 320 dp`() {
        setShell()

        assertCatalogsAreUsable(320f, 457f)
    }

    @Test
    @Config(qualifiers = "sv-w411dp-h891dp")
    fun `movie and series catalogs are usable at 411 dp`() {
        setShell()

        assertCatalogsAreUsable(411f, 891f)
    }

    @Test
    @Config(qualifiers = "sv-w320dp-h568dp")
    fun `home and search are usable at 320 dp`() {
        setShell()
        waitForTag("mytv_home")

        assertInsideWindow("home", compose.onNodeWithTag("mytv_home"), 320f, 568f)
        assertInsideWindow("home title", compose.onNodeWithText("NorthStream"), 320f, 568f)
        assertInsideWindow("bottom bar", compose.onNodeWithTag("mytv_tab_home"), 320f, 568f)

        compose.onNodeWithTag("mytv_open_search").performClick()
        waitForTag("mytv_search")

        assertInsideWindow("search", compose.onNodeWithTag("mytv_search"), 320f, 568f)
        assertInsideWindow(
            "search back",
            compose.onNodeWithTag("mytv_search_back"),
            320f,
            568f,
        )
        assertInsideWindow(
            "search field",
            compose.onNodeWithTag("mytv_search_field"),
            320f,
            568f,
        )
        assertInsideWindow(
            "recent searches label",
            compose.onNodeWithText("Senaste sökningar"),
            320f,
            568f,
        )
    }

    private companion object {
        const val CHANNEL = "Testkanal Ett"
        const val CHANNEL_UPPER = "TESTKANAL ETT"
        const val MOVIE = "Testfilm Ett"
        const val SERIES = "Testserie"

        /** One dp of rounding: a rounded pixel boundary must not fail a bounds check. */
        val SLACK = 1.dp
    }
}
