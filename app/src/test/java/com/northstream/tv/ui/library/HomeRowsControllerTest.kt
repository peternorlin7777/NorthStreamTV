package com.northstream.tv.ui.library

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.theme.NorthStreamTheme
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.coroutines.CoroutineContext

/**
 * Phase 8.5.2 D: the home rows are built off the UI thread and only the newest snapshot is
 * published.
 *
 * The tests drive the same controller [HomePane] uses: one build per snapshot, cancellation when a
 * newer snapshot arrives, and no result from a cancelled or superseded build.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class HomeRowsControllerTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun profile(id: String = "a") = PlaylistSource(
        id = id,
        name = "Profil $id",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private fun channels(count: Int, sourceId: String = "a") = (1..count).map { index ->
        Channel(
            id = "${sourceId}_ch$index",
            name = "Kanal $index",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/$index.m3u8",
            groupTitle = "Live",
            sourceId = sourceId,
            providerId = index.toString(),
        )
    }

    private fun movies(count: Int, sourceId: String = "a") = (1..count).map { index ->
        Movie(
            id = "${sourceId}_vod_$index",
            name = "Film $index",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/$index.mp4",
            groupTitle = "Filmgrupp",
            sourceId = sourceId,
            providerId = index.toString(),
            addedAtSeconds = 1_700_000_000L + index,
        )
    }

    private fun seriesSummaries(count: Int, sourceId: String = "a") = (1..count).map { index ->
        SeriesSummary(
            id = "${sourceId}_series_$index",
            providerId = "${sourceId}s$index",
            name = "Serie $index",
            groupTitle = "Seriegrupp",
            sourceId = sourceId,
            addedAtSeconds = 1_700_000_000L + index,
        )
    }

    private fun input(
        source: PlaylistSource = profile(),
        channels: List<Channel> = channels(2),
        movies: List<Movie> = movies(3),
        series: List<SeriesSummary> = seriesSummaries(2),
        favorites: FavoriteKeys = FavoriteKeys.Empty,
        continueWatching: List<ContinueWatchingEntry> = emptyList(),
    ) = HomeRowsInput(source, channels, movies, series, favorites, continueWatching)

    private fun controller(
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        build: (Context, HomeRowsInput, () -> Unit) -> List<HomeRow> = ::buildHomeRowsFor,
    ) = HomeRowsController(scope, Dispatchers.Default, build)

    /** Waits until the rows of [input] are published, like a frame that receives the result. */
    private suspend fun HomeRowsController.awaitRows(
        input: HomeRowsInput,
        timeoutMillis: Long = 20_000,
    ): List<HomeRow> {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (rowsInput !== input) {
            check(System.currentTimeMillis() < deadline) { "the home rows were not published in time" }
            delay(1)
        }
        return rows
    }

    private fun markerRow(input: HomeRowsInput) = HomeRow(
        id = "marker",
        titleRes = R.string.home_row_continue,
        section = LibrarySection.HOME,
        cards = listOf(
            HomeCard(
                key = input.source.id,
                title = input.source.name,
                subtitle = null,
                imageUrl = null,
                poster = false,
                favoriteKey = "live:${input.source.id}",
            ),
        ),
    )

    // -----------------------------------------------------------------------------------------
    // 1. Same rows, same order as the synchronous build.
    // -----------------------------------------------------------------------------------------

    @Test
    fun `the built rows match the previous synchronous implementation`() = runBlocking {
        val ch = channels(2)
        val movieItems = movies(3)
        val seriesItems = seriesSummaries(2)
        val favorites = FavoriteKeys(setOf("live:a_ch1", "vod:a_vod_2", "series:a_series_1"))
        val resume = listOf(
            ContinueWatchingEntry(
                key = "vod:a_vod_3",
                title = "Film 3",
                positionMs = 600_000,
                durationMs = 3_600_000,
            ),
        )
        val snapshot = input(
            channels = ch,
            movies = movieItems,
            series = seriesItems,
            favorites = favorites,
            continueWatching = resume,
        )

        // The old implementation: the same pure builder, run on the calling thread.
        val expected = buildHomeRows(
            context = context,
            source = snapshot.source,
            channels = ch,
            movies = movieItems,
            series = seriesItems,
            favorites = favorites.asSet(),
            continueWatching = resume,
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = controller(scope)
            controller.submit(context, snapshot)
            val rows = controller.awaitRows(snapshot)

            assertEquals(expected, rows)
            assertEquals(
                listOf(
                    "continue",
                    "favourite_channels",
                    "favourite_movies",
                    "favourite_series",
                    "new_movies",
                    "new_series",
                ),
                rows.map { it.id },
            )
            assertEquals(listOf("vod:a_vod_3"), rows[0].cards.map { it.key })
            assertEquals(listOf("live:a_ch1"), rows[1].cards.map { it.key })
            assertEquals(listOf("vod:a_vod_2"), rows[2].cards.map { it.key })
            assertEquals(listOf("series:a_series_1"), rows[3].cards.map { it.key })
            assertEquals(
                listOf("vod:a_vod_3", "vod:a_vod_2", "vod:a_vod_1"),
                rows[4].cards.map { it.key },
            )
            assertEquals(
                listOf("series:a_series_2", "series:a_series_1"),
                rows[5].cards.map { it.key },
            )
        } finally {
            scope.cancel()
        }
    }

    // -----------------------------------------------------------------------------------------
    // 2. A large catalogue, built away from the caller.
    // -----------------------------------------------------------------------------------------

    @Test
    fun `a catalogue of five thousand titles is built off the calling thread`() = runBlocking {
        val ch = channels(100)
        val movieItems = movies(5_000)
        val seriesItems = seriesSummaries(5_000)
        val favorites = FavoriteKeys(
            (1..50).map { "vod:a_vod_$it" }.toSet() + (1..50).map { "series:a_series_$it" },
        )
        val snapshot = input(channels = ch, movies = movieItems, series = seriesItems, favorites = favorites)

        val caller = Thread.currentThread()
        val buildThread = AtomicReference<Thread?>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = controller(scope) { ctx, rowsInput, checkCancelled ->
                buildThread.set(Thread.currentThread())
                buildHomeRowsFor(ctx, rowsInput, checkCancelled)
            }
            val started = System.nanoTime()
            controller.submit(context, snapshot)
            val rows = controller.awaitRows(snapshot)
            val millis = (System.nanoTime() - started) / 1_000_000.0

            assertNotSame("the rows must not be built on the caller (UI) thread", caller, buildThread.get())
            assertEquals(50, rows.first { it.id == "favourite_movies" }.cards.size)
            val newest = rows.first { it.id == "new_movies" }
            assertEquals(20, newest.cards.size)
            assertEquals("vod:a_vod_5000", newest.cards.first().key)
            println("PERF homeRows controller titles=10000 elapsed=${millis}ms")
        } finally {
            scope.cancel()
        }
    }

    // -----------------------------------------------------------------------------------------
    // 3. A favourite change rebuilds the favourite rows.
    // -----------------------------------------------------------------------------------------

    @Test
    fun `a favourite change rebuilds the rows it belongs to`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = controller(scope)
            val plain = input()
            controller.submit(context, plain)
            assertTrue(controller.awaitRows(plain).none { it.id.startsWith("favourite") })

            val starred = input(favorites = FavoriteKeys(setOf("vod:a_vod_2")))
            controller.submit(context, starred)
            val starredRows = controller.awaitRows(starred)
            assertEquals(
                listOf("vod:a_vod_2"),
                starredRows.first { it.id == "favourite_movies" }.cards.map { it.key },
            )

            val unstarred = input(favorites = FavoriteKeys.Empty)
            controller.submit(context, unstarred)
            assertNull(
                controller.awaitRows(unstarred).firstOrNull { it.id == "favourite_movies" },
            )
        } finally {
            scope.cancel()
        }
    }

    // -----------------------------------------------------------------------------------------
    // 4. A catalogue update rebuilds the rows.
    // -----------------------------------------------------------------------------------------

    @Test
    fun `a catalogue update rebuilds the rows`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = controller(scope)
            val small = input(movies = movies(1), series = seriesSummaries(1))
            controller.submit(context, small)
            assertEquals(
                listOf("vod:a_vod_1"),
                controller.awaitRows(small).first { it.id == "new_movies" }.cards.map { it.key },
            )

            val grown = input(movies = movies(3), series = seriesSummaries(1))
            controller.submit(context, grown)
            assertEquals(
                listOf("vod:a_vod_3", "vod:a_vod_2", "vod:a_vod_1"),
                controller.awaitRows(grown).first { it.id == "new_movies" }.cards.map { it.key },
            )
        } finally {
            scope.cancel()
        }
    }

    // -----------------------------------------------------------------------------------------
    // 5. Rapid updates publish only the newest snapshot.
    // -----------------------------------------------------------------------------------------

    @Test
    fun `rapid updates publish only the newest result`() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = controller(scope) { _, snapshot, _ ->
                if (snapshot.favorites.isEmpty) {
                    // The first snapshot is slow: it is still running when the next one arrives.
                    started.countDown()
                    release.await(20, TimeUnit.SECONDS)
                }
                listOf(markerRow(snapshot))
            }

            val slow = input()
            controller.submit(context, slow)
            assertTrue("the first build did not start", started.await(10, TimeUnit.SECONDS))

            val newer = input(source = profile("b"), favorites = FavoriteKeys(setOf("vod:a_vod_1")))
            controller.submit(context, newer)
            val rows = controller.awaitRows(newer)
            assertEquals("b", rows.single().cards.single().key)

            // Let the superseded build finish: it must not replace the newer result.
            release.countDown()
            delay(250)
            assertSame(newer, controller.rowsInput)
            assertEquals("b", controller.rows.single().cards.single().key)
        } finally {
            release.countDown()
            scope.cancel()
        }
    }

    // -----------------------------------------------------------------------------------------
    // 6. A cancelled build publishes nothing.
    // -----------------------------------------------------------------------------------------

    @Test
    fun `a cancelled build publishes nothing`() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = controller(scope) { _, snapshot, _ ->
                started.countDown()
                release.await(20, TimeUnit.SECONDS)
                listOf(markerRow(snapshot))
            }
            val snapshot = input()
            controller.submit(context, snapshot)
            assertTrue("the build did not start", started.await(10, TimeUnit.SECONDS))

            controller.cancel()
            release.countDown()
            delay(250)

            assertTrue("a cancelled build published rows", controller.rows.isEmpty())
            assertNull("a cancelled build named a snapshot", controller.rowsInput)
        } finally {
            release.countDown()
            scope.cancel()
        }
    }

    // -----------------------------------------------------------------------------------------
    // 7. A profile switch never shows the previous profile's rows.
    // -----------------------------------------------------------------------------------------

    @Test
    fun `a profile switch never shows the previous profile's rows`() = runBlocking {
        val aStarted = CountDownLatch(1)
        val releaseA = CountDownLatch(1)
        val profileA = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controllerA = controller(profileA) { _, snapshot, _ ->
            aStarted.countDown()
            releaseA.await(20, TimeUnit.SECONDS)
            listOf(markerRow(snapshot))
        }
        try {
            controllerA.submit(context, input(source = profile("a")))
            assertTrue("profile a's build did not start", aStarted.await(10, TimeUnit.SECONDS))

            // HomePane keys the controller by profile and cancels the old one on a switch.
            profileA.cancel()
            val profileB = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val controllerB = controller(profileB)
            releaseA.countDown()

            assertTrue("the new profile started with rows", controllerB.rows.isEmpty())
            assertNull("the new profile named the old snapshot", controllerB.rowsInput)

            val snapshotB = input(
                source = profile("b"),
                channels = channels(2, "b"),
                movies = movies(3, "b"),
                series = seriesSummaries(2, "b"),
            )
            controllerB.submit(context, snapshotB)
            val rowsB = controllerB.awaitRows(snapshotB)
            assertTrue(
                "profile a's cards leaked into profile b",
                rowsB.flatMap { it.cards }.none { it.key == "a" },
            )
            assertTrue(rowsB.flatMap { it.cards }.any { it.key == "vod:b_vod_1" })
            profileB.cancel()
        } finally {
            releaseA.countDown()
            profileA.cancel()
        }
    }

    // -----------------------------------------------------------------------------------------
    // 8. An empty catalogue.
    // -----------------------------------------------------------------------------------------

    @Test
    fun `an empty catalogue publishes no rows and is not left pending`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = controller(scope)
            val empty = input(channels = emptyList(), movies = emptyList(), series = emptyList())
            controller.submit(context, empty)
            assertTrue("an empty catalogue produced rows", controller.awaitRows(empty).isEmpty())
            // Ready and empty: the pane shows its empty state instead of a loading state.
            assertSame(empty, controller.rowsInput)
        } finally {
            scope.cancel()
        }
    }

    // -----------------------------------------------------------------------------------------
    // 9. The pane wires it: a profile switch replaces the rows on screen.
    // -----------------------------------------------------------------------------------------

    @Test
    fun `switching profile replaces the rows on the home pane`() {
        var current by mutableStateOf(profile("a"))

        compose.setContent {
            NorthStreamTheme {
                HomePane(
                    source = current,
                    live = Loadable.Ready(CatalogData(emptyList(), channels(2, current.id))),
                    movies = Loadable.Ready(CatalogData(emptyList(), movies(2, current.id))),
                    series = Loadable.Ready(CatalogData(emptyList(), emptyList())),
                    favorites = FavoriteKeys.Empty,
                    continueWatching = emptyList(),
                    onToggleFavorite = {},
                    onPlay = {},
                    onOpenSeries = { _, _ -> },
                    onOpenSection = {},
                    focusRestore = FocusRestoreRequest(),
                )
            }
        }

        fun waitForTag(tag: String) {
            compose.waitUntil(timeoutMillis = 20_000) {
                compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
            }
        }

        waitForTag("home_new_movies_item_vod_a_vod_1")

        compose.runOnIdle { current = profile("b") }
        waitForTag("home_new_movies_item_vod_b_vod_1")

        assertEquals(
            "the previous profile's row is still on screen",
            0,
            compose.onAllNodesWithTag("home_new_movies_item_vod_a_vod_1").fetchSemanticsNodes().size,
        )
    }

    // -----------------------------------------------------------------------------------------
    // 10. The build itself is cooperative: cancellation stops the work between passes.
    // -----------------------------------------------------------------------------------------

    @Test
    fun `a cancelled build stops between passes instead of finishing the work`() = runBlocking {
        val ch = channels(10)
        val movieItems = movies(5_000)
        val seriesItems = seriesSummaries(5_000)

        // Reference: an uncancelled build makes every pass and visits every checkpoint.
        var checks = 0
        val complete = buildHomeRows(
            context = context,
            source = profile(),
            channels = ch,
            movies = movieItems,
            series = seriesItems,
            favorites = emptySet(),
            continueWatching = emptyList(),
            checkCancelled = { checks++ },
        )
        assertTrue("the uncancelled build returned rows", complete.isNotEmpty())
        assertEquals("checkpoints inside the row builder", 7, checks)

        // The catalogue cancels the job at the end of the first walk over the movies (the
        // favourite row). The newest-movies pass must then never start.
        val compute = QueuedDispatcher()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = HomeRowsController(scope, compute)
        val catalog = CancellingCatalog(movieItems) { controller.cancel() }
        val snapshot = input(channels = ch, movies = catalog, series = seriesItems)

        try {
            controller.submit(context, snapshot)
            val worker = thread(name = "home-rows-cancellation") { compute.runOne() }
            assertTrue("the build did not start", compute.started.await(10, TimeUnit.SECONDS))
            assertTrue("the cancelled build kept running", compute.finished.await(20, TimeUnit.SECONDS))
            worker.join(2_000)

            // One pass over the catalogue: the cancelled build stopped working instead of
            // finishing the remaining four passes.
            assertEquals("the build started another pass", 1, catalog.iterations.get())
            assertTrue("a cancelled build published rows", controller.rows.isEmpty())
            assertNull("a cancelled build named a snapshot", controller.rowsInput)
        } finally {
            scope.cancel()
        }
    }

    // -----------------------------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------------------------

    /** Runs the one task it is handed on the calling test thread, so completion is observable. */
    private class QueuedDispatcher : CoroutineDispatcher() {
        private val tasks = LinkedBlockingQueue<Runnable>()
        val started = CountDownLatch(1)
        val finished = CountDownLatch(1)

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks.put(block)
        }

        fun runOne() {
            val task = tasks.take()
            started.countDown()
            try {
                task.run()
            } finally {
                finished.countDown()
            }
        }
    }

    /**
     * A catalogue that counts how often it is walked and reports the end of the first walk: that
     * is the moment the running row build is cancelled in the middle of its work.
     */
    private class CancellingCatalog(
        private val items: List<Movie>,
        private val onFirstPassDone: () -> Unit,
    ) : AbstractList<Movie>() {
        val iterations = AtomicInteger()

        override val size: Int get() = items.size

        override fun get(index: Int): Movie = items[index]

        override fun iterator(): Iterator<Movie> {
            val pass = iterations.incrementAndGet()
            val delegate = items.iterator()
            return object : Iterator<Movie> {
                override fun hasNext(): Boolean {
                    val more = delegate.hasNext()
                    if (!more && pass == 1) onFirstPassDone()
                    return more
                }

                override fun next(): Movie = delegate.next()
            }
        }
    }
}
