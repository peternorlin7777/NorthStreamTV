package com.northstream.tv.ui.mobile

import android.content.Context
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M-07 regression: a narrow window must degrade, not empty the content area.
 *
 * The compact header used to give its search field a fixed 280 dp. At 228 dp the field took the
 * whole content column, the title was left zero wide, its texts wrapped one word per line, and the
 * header grew until the filter chips and the list had no height left. These tests pin down what has
 * to stay on screen from 228 dp up, and that a wide window keeps the field at its 280 dp cap.
 *
 * The height of 457 dp on the narrow runs is the window the defect was reproduced in: a 228 dp wide
 * phone inside the height that turns the header compact (below 480 dp). A content card is allowed to
 * run past the bottom edge of a scrolling container; a card that starts below it is not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MobileNarrowLayoutTest {

    @get:Rule
    val compose = createComposeRule()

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
            // Dated, so the start screen has a "new" rail and renders its content column.
            addedAtSeconds = 1_700_000_000L,
        ),
    )

    private val series = listOf(
        SeriesSummary(
            id = "series_900",
            providerId = "900",
            name = SERIES,
            groupTitle = "Drama",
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

    private lateinit var favoritesStore: FavoritesStore
    private lateinit var continueWatchingStore: ContinueWatchingStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_catalogs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        favoritesStore = FavoritesStore(context)
        continueWatchingStore = ContinueWatchingStore(context)
    }

    private fun setContent() {
        compose.setContent {
            NorthStreamMobileTheme {
                MobileLibraryScreen(
                    source = source,
                    repository = FakeRepository(channels, movies, series, detail),
                    favoritesStore = favoritesStore,
                    continueWatchingStore = continueWatchingStore,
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

    private fun openTab(tag: String) {
        compose.onNodeWithTag(tag).performClick()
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
     * A header control: it has to have a size and sit inside the window. This is the assertion the
     * compact header failed before the fix — the title came out 0 dp wide at 228 dp.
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
     * A row of content: it has to be laid out and start inside the window. Its bottom may pass the
     * viewport of the scrolling container that holds it, which is normal for a tall card.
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

    private fun assertAtMost(name: String, node: SemanticsNodeInteraction, max: Dp) {
        val width = boundedWidth(node)
        assertTrue("$name is $width wide, more than the $max cap", width <= max + SLACK)
    }

    private fun assertAtLeast(name: String, node: SemanticsNodeInteraction, min: Dp) {
        val width = boundedWidth(node)
        assertTrue("$name is $width wide, less than $min", width >= min - SLACK)
    }

    /**
     * A header control keeps one line of height: the field's own padding plus one line of text
     * (56 dp of chrome on a device, a little more with Robolectric's font metrics). A squeezed
     * field used to wrap its placeholder and grow to several hundred dp, which pushed the whole
     * channel list out of the window.
     */
    private fun assertSingleLine(name: String, node: SemanticsNodeInteraction, max: Dp = 72.dp) {
        val bounds = node.getUnclippedBoundsInRoot()
        val height = bounds.bottom - bounds.top
        assertTrue("$name is $height high, more than the $max header line", height <= max + SLACK)
    }

    /** The Live header keeps its heading, its field, its first chip and its channel list. */
    private fun assertLiveIsUsable(widthDp: Float, heightDp: Float) {
        openTab("mobile_tab_live")
        waitForText(CHANNEL)

        assertInsideWindow("live heading", compose.onNodeWithText("LIVE-TV"), widthDp, heightDp)
        assertInsideWindow(
            "live search field",
            compose.onNodeWithTag("mobile_live_search"),
            widthDp,
            heightDp,
        )
        assertSingleLine("live search field", compose.onNodeWithTag("mobile_live_search"))
        assertInsideWindow("live filter chip", compose.onNodeWithText("Alla"), widthDp, heightDp)
        assertInsideWindow("live channel row", compose.onNodeWithText(CHANNEL), widthDp, heightDp)
    }

    @Test
    @Config(qualifiers = "sv-w228dp-h457dp")
    fun `live is usable at 228 dp`() {
        setContent()

        assertLiveIsUsable(228f, 457f)
        // The field shrinks with the title instead of claiming its 280 dp.
        assertAtMost("live search field", compose.onNodeWithTag("mobile_live_search"), 280.dp)
    }

    @Test
    @Config(qualifiers = "sv-w280dp-h457dp")
    fun `live is usable at 280 dp`() {
        setContent()

        assertLiveIsUsable(280f, 457f)
        assertAtMost("live search field", compose.onNodeWithTag("mobile_live_search"), 280.dp)
    }

    @Test
    @Config(qualifiers = "sv-w320dp-h457dp")
    fun `live is usable at 320 dp`() {
        setContent()

        assertLiveIsUsable(320f, 457f)
    }

    @Test
    @Config(qualifiers = "sv-w360dp-h800dp")
    fun `live is usable at 360 dp`() {
        setContent()

        assertLiveIsUsable(360f, 800f)
        // A portrait phone is tall enough for the stacked header, so the field keeps its width.
        assertAtLeast("live search field", compose.onNodeWithTag("mobile_live_search"), 280.dp)
    }

    @Test
    @Config(qualifiers = "sv-w411dp-h891dp")
    fun `live is usable at 411 dp`() {
        setContent()

        assertLiveIsUsable(411f, 891f)
        assertAtLeast("live search field", compose.onNodeWithTag("mobile_live_search"), 280.dp)
    }

    @Test
    @Config(qualifiers = "sv-w891dp-h411dp")
    fun `a landscape phone keeps the compact header on one row`() {
        setContent()

        assertLiveIsUsable(891f, 411f)
        assertAtMost("live search field", compose.onNodeWithTag("mobile_live_search"), 280.dp)

        // The field and the heading share the row instead of the field taking a line of its own.
        val heading = compose.onNodeWithText("LIVE-TV").getUnclippedBoundsInRoot()
        val field = compose.onNodeWithTag("mobile_live_search").getUnclippedBoundsInRoot()
        assertTrue(
            "the search field sits below the heading: heading=$heading field=$field",
            field.top < heading.bottom && field.bottom > heading.top,
        )
    }

    /** Movies and Series keep heading, field, chip and a card at their compact widths. */
    private fun assertCatalogsAreUsable(widthDp: Float, heightDp: Float) {
        openTab("mobile_tab_movies")
        waitForText(MOVIE)

        assertInsideWindow("movies heading", compose.onNodeWithText("FILMER"), widthDp, heightDp)
        assertInsideWindow(
            "movies search field",
            compose.onNodeWithTag("mobile_catalog_search"),
            widthDp,
            heightDp,
        )
        assertSingleLine("movies search field", compose.onNodeWithTag("mobile_catalog_search"))
        assertInsideWindow("movies filter chip", compose.onNodeWithText("Alla"), widthDp, heightDp)
        assertContentRow("movie card", compose.onNodeWithText(MOVIE), widthDp, heightDp)

        openTab("mobile_tab_series")
        waitForText(SERIES)

        assertInsideWindow("series heading", compose.onNodeWithText("SERIER"), widthDp, heightDp)
        assertInsideWindow(
            "series search field",
            compose.onNodeWithTag("mobile_catalog_search"),
            widthDp,
            heightDp,
        )
        assertSingleLine("series search field", compose.onNodeWithTag("mobile_catalog_search"))
        assertInsideWindow("series filter chip", compose.onNodeWithText("Alla"), widthDp, heightDp)
        assertContentRow("series card", compose.onNodeWithText(SERIES), widthDp, heightDp)
    }

    @Test
    @Config(qualifiers = "sv-w228dp-h457dp")
    fun `movie and series catalogs are usable at 228 dp`() {
        setContent()

        assertCatalogsAreUsable(228f, 457f)
        assertAtMost(
            "movies search field",
            compose.onNodeWithTag("mobile_catalog_search"),
            280.dp,
        )
    }

    @Test
    @Config(qualifiers = "sv-w320dp-h457dp")
    fun `movie and series catalogs are usable at 320 dp`() {
        setContent()

        assertCatalogsAreUsable(320f, 457f)
    }

    @Test
    @Config(qualifiers = "sv-w411dp-h891dp")
    fun `movie and series catalogs are usable at 411 dp`() {
        setContent()

        assertCatalogsAreUsable(411f, 891f)
        assertAtLeast(
            "movies search field",
            compose.onNodeWithTag("mobile_catalog_search"),
            280.dp,
        )
    }

    @Test
    @Config(qualifiers = "sv-w320dp-h568dp")
    fun `home and search are usable at 320 dp`() {
        setContent()
        waitForTag("mobile_home")

        assertInsideWindow("home", compose.onNodeWithTag("mobile_home"), 320f, 568f)
        assertInsideWindow(
            "home profile name",
            compose.onAllNodesWithText("Testpanel")[0],
            320f,
            568f,
        )

        openTab("mobile_tab_search")
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("SÖK").fetchSemanticsNodes().isNotEmpty()
        }

        assertInsideWindow("search", compose.onNodeWithTag("mobile_search"), 320f, 568f)
        assertInsideWindow("search heading", compose.onNodeWithText("SÖK"), 320f, 568f)
        assertInsideWindow(
            "search field",
            compose.onNodeWithTag("mobile_search_field"),
            320f,
            568f,
        )
    }

    private companion object {
        const val CHANNEL = "Testkanal Ett"
        const val MOVIE = "Testfilm Ett"
        const val SERIES = "Testserie"

        /** One dp of rounding: a rounded pixel boundary must not fail a bounds check. */
        val SLACK = 1.dp
    }
}
