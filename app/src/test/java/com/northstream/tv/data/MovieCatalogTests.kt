package com.northstream.tv.data

import com.northstream.tv.data.local.CatalogCache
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
import com.northstream.tv.data.model.StreamKind
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.data.xtream.SyntheticCatalog
import com.northstream.tv.data.xtream.XtreamParser
import com.northstream.tv.ui.library.LibraryViewModel
import com.northstream.tv.ui.library.Loadable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The memory refactor of the movie catalog, end to end.
 *
 * The catalog row keeps only what the list needs: id, title, group, artwork, year, rating,
 * runtime, genre and the provider's own stream id. The plot is fetched from `get_vod_info` when a
 * film is opened, and the stream URL is built from the saved profile when playback starts. These
 * tests cover the whole 217 000 title catalog, the safety ceiling, search, the plot fetch and its
 * fallback, the playback URL, and the cache rules that protect a working catalog from an
 * incomplete one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MovieCatalogTests {

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val hour = 60L * 60L * 1000L

    private lateinit var root: File
    private var now = 1_700_000_000_000L

    private val movies = listOf(
        Movie(
            id = "vod_501",
            name = "Standupkväll",
            groupTitle = "4K STAND-UP",
            rating = "7.5",
            providerId = "501",
        ),
        Movie(
            id = "vod_502",
            name = "Gangsterfilm",
            groupTitle = "4K MAFIA",
            providerId = "502",
        ),
    )

    @Before
    fun setUp() {
        root = Files.createTempDirectory("northstream-movie-catalog").toFile()
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        root.deleteRecursively()
    }

    // ---------------------------------------------------------------- 1 and 2: capacity

    @Test
    fun `the whole 217000 movie catalog parses in a 192 MB heap`() {
        val result = runProbe(heap = "192m", args = listOf("217000"), timeoutSeconds = 300)
        println(result.output)

        assertEquals("probe failed:\n${result.output}", 0, result.exitCode)
        assertTrue(result.output, result.output.contains("OK movies=217000"))
        assertFalse(
            "the light row must not bring back the plot or the stream URL",
            result.output.contains("OutOfMemoryError"),
        )
    }

    @Test
    fun `a catalog above the safety ceiling is cut instead of crashing`() {
        val result = runProbe(heap = "192m", args = listOf("3000", "--cap", "2500"))
        println(result.output)

        assertEquals("probe failed:\n${result.output}", 0, result.exitCode)
        assertTrue(result.output, result.output.contains("TRUNCATED keep=2500"))
        assertTrue(result.output, result.output.contains("truncated=true"))
        assertEquals(XtreamParser.MAX_CATALOG_ITEMS, 250_000)
    }

    // ---------------------------------------------------------------- 3: search

    @Test
    fun `search reaches the last title of a 5000 title catalog`() {
        val file = File(root, "synthetic.json")
        SyntheticCatalog.write(file, 5_000)
        val stored = FileInputStream(file).use { input ->
            XtreamParser.parseMovies(input, source, SyntheticCatalog.categories)
        }

        assertEquals(5_000, stored.size)
        val last = stored.filter { it.name.contains("4999") }
        assertEquals(listOf("Testfilm 4999"), last.map { it.name })
        assertEquals(1, last.size)

        // Case-insensitive substring, the way the search field filters.
        val matches = stored.filter { it.name.contains("testfilm 12", ignoreCase = true) }
        assertTrue(matches.size > 1)
        assertTrue(matches.all { it.name.startsWith("Testfilm 12") })
    }

    // ---------------------------------------------------------------- 4 and 5: plot on demand

    @Test
    fun `opening a film fetches its plot from get_vod_info`() {
        val body = """{"info":{"plot":"En handling från panelen."},"episode_run_time":"95"}"""
        assertEquals("En handling från panelen.", XtreamParser.parseMoviePlot(body))
        assertEquals(
            "the description field is read when the panel sends no plot",
            "Beskrivning",
            XtreamParser.parseMoviePlot("""{"info":{"description":"Beskrivning"}}"""),
        )
        assertNull(XtreamParser.parseMoviePlot("""{"info":{}}"""))
        // An HTML error page is not a plot. XtreamApi.moviePlot feeds parseMoviePlot through the
        // same guard it uses for every other answer: the exception becomes "no description".
        assertNull(plotOrNull("<html><body>404</body></html>"))

        val repository = FakeRepository(movies = movies, plotFor = { movie ->
            if (movie.id == "vod_501") "En handling från panelen." else null
        })
        val viewModel = LibraryViewModel(source, repository)

        viewModel.loadMoviePlot(movies.first())

        val ready = viewModel.moviePlot.value as? Loadable.Ready
        assertEquals("En handling från panelen.", ready?.value)
        assertEquals(listOf("vod_501"), repository.plotRequests)
    }

    @Test
    fun `a panel without get_vod_info still opens the film`() {
        val silent = FakeRepository(movies = movies, plotFor = { null })
        val silentModel = LibraryViewModel(source, silent)
        silentModel.loadMoviePlot(movies.first())
        val ready = silentModel.moviePlot.value as? Loadable.Ready
        assertTrue("a missing plot is not an error", ready != null)
        assertNull(ready?.value)

        // A panel that answers with something broken is the same case, not a failed screen.
        val broken = FakeRepository(movies = movies, plotFor = { throw IOException("nope") })
        val brokenModel = LibraryViewModel(source, broken)
        brokenModel.loadMoviePlot(movies.first())
        val fallback = brokenModel.moviePlot.value
        assertTrue("the pane must stay usable", fallback is Loadable.Ready)
        assertNull((fallback as Loadable.Ready).value)
    }

    // ---------------------------------------------------------------- 6: playback URL

    @Test
    fun `playback builds the stream URL from the saved profile`() {
        val movie = Movie(
            id = "vod_777",
            name = "Testfilm",
            groupTitle = "Action",
            containerExtension = "mkv",
            providerId = "777",
        )

        val request = PlaybackRequests.movie(source, movie)

        assertEquals(
            "http://panel.example:8080/movie/testuser/synthetic-pass/777.mkv",
            request.sources.first().url,
        )
        assertTrue("the catalog row itself keeps no URL", movie.streamUrl.isEmpty())
        assertFalse(
            "the credentials must not be in the catalog row",
            movie.streamUrl.contains("synthetic-pass"),
        )
    }

    // ---------------------------------------------------------------- 7 and 8: cache protection

    @Test
    fun `an out of memory read keeps the working cache`() = runBlocking {
        repository(delegate()).movies(source)
        val storedBefore = File(root, "xt/movies.tsv").readText()
        val stampBefore = File(root, "xt/movies.stamp").readText()
        assertTrue(storedBefore.contains("Standupkväll"))
        assertTrue(storedBefore.contains("Gangsterfilm"))

        now += 73 * hour
        val failing = delegate().apply {
            catalog = Catalog(
                categories = emptyList(),
                items = listOf(movies.first()),
                truncated = true,
                outOfMemory = true,
            )
        }
        val result = repository(failing).movies(source)

        assertEquals("one read was made", 1, failing.movieCalls)
        assertEquals(
            "the stored catalog answers instead of the partial one",
            listOf("Standupkväll", "Gangsterfilm"),
            result.items.map { it.name },
        )
        val storedAfter = File(root, "xt/movies.tsv").readText()
        assertEquals("an incomplete catalog must never replace a working one", storedBefore, storedAfter)
        assertEquals(
            "the download moment must not move",
            stampBefore,
            File(root, "xt/movies.stamp").readText(),
        )
    }

    @Test
    fun `an out of memory read with nothing stored is not written as fresh`() = runBlocking {
        val failing = delegate().apply {
            catalog = Catalog(emptyList(), listOf(movies.first()), truncated = true, outOfMemory = true)
        }
        val first = repository(failing).movies(source)

        assertEquals("the partial list is still usable", listOf("Standupkväll"), first.items.map { it.name })
        assertTrue(first.outOfMemory)
        assertFalse(
            "a partial list must not be saved as a fresh catalog for the next 72 hours",
            File(root, "xt/movies.tsv").exists(),
        )

        // The next start has no stored copy, so it downloads again and now gets the full answer.
        val retry = delegate()
        val recovered = repository(retry).movies(source)
        assertEquals("the retry must reach the provider", 1, retry.movieCalls)
        assertEquals(listOf("Standupkväll", "Gangsterfilm"), recovered.items.map { it.name })
        assertFalse(recovered.outOfMemory)
        assertTrue(File(root, "xt/movies.tsv").exists())
    }

    @Test
    fun `the next attempt recovers after an out of memory read`() = runBlocking {
        repository(delegate()).movies(source)

        now += 73 * hour
        repository(delegate().apply {
            catalog = Catalog(emptyList(), listOf(movies.first()), truncated = true, outOfMemory = true)
        }).movies(source)

        val retry = delegate()
        val recovered = repository(retry).movies(source)

        assertEquals("the retry must reach the provider once", 1, retry.movieCalls)
        assertEquals(listOf("Standupkväll", "Gangsterfilm"), recovered.items.map { it.name })
        assertFalse(recovered.outOfMemory)
        assertTrue(File(root, "xt/movies.tsv").readText().contains("Gangsterfilm"))
    }

    // ---------------------------------------------------------------- 9: the format change

    @Test
    fun `the format change reloads the movies exactly once`() = runBlocking {
        val directory = File(root, "xt").apply { mkdirs() }
        val file = File(directory, "movies.tsv")
        file.writeText(
            buildString {
                append("#northstream\t2\thttp://panel.example:8080|testuser\n")
                // The old row: 13 columns with the plot and the authenticated URL on disk.
                append(
                    "I\tvod_501\tStandupkväll\t" +
                        "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4" +
                        "\t4K STAND-UP\tmp4\t7.5\tGammal handling\t01:30:00\t2020\tDrama\t1700000000\txt\n",
                )
            },
        )
        File(directory, "movies.stamp").writeText(now.toString())

        val first = delegate()
        val loaded = repository(first).movies(source)

        assertEquals("the old movie cache is not usable, so it is downloaded once", 1, first.movieCalls)
        assertEquals(listOf("Standupkväll", "Gangsterfilm"), loaded.items.map { it.name })
        val rewritten = file.readText()
        assertTrue(
            "the new movie format is on disk: $rewritten",
            rewritten.startsWith("#northstream\t3\t"),
        )
        assertFalse("the plot is gone from the cache", rewritten.contains("Gammal handling"))
        assertFalse("the stream URL is gone from the cache", rewritten.contains("synthetic-pass"))

        val second = delegate()
        repository(second).movies(source)
        assertEquals("after that the new cache answers", 0, second.movieCalls)
    }

    // ---------------------------------------------------------------- 10: truncated cache is usable

    @Test
    fun `a truncated catalog is stored and reported`() = runBlocking {
        val capped = delegate().apply {
            catalog = Catalog(
                categories = emptyList(),
                items = movies,
                truncated = true,
            )
        }
        val first = repository(capped).movies(source)
        assertTrue("the viewer is told the list is not complete", first.truncated)
        assertEquals(2, first.items.size)

        val second = delegate()
        val stored = repository(second).movies(source)
        assertEquals("the capped list is a usable cache, not an empty section", 0, second.movieCalls)
        assertEquals(2, stored.items.size)
        // The list is still capped after a restart, so the viewer is told so again: the flag is
        // part of the stored movie header, not a property of the load that fetched it.
        assertTrue("a stored capped list stays reported as capped", stored.truncated)
        assertFalse(stored.outOfMemory)
    }

    // ---------------------------------------------------------------- 3: update with a full catalog

    @Test
    fun `a 217000 title catalog is updated with the old one on disk`() {
        val result = runProbe(
            heap = "192m",
            args = listOf("217000", "--update"),
            timeoutSeconds = 420,
        )
        println(result.output)

        assertEquals("probe failed:\n${result.output}", 0, result.exitCode)
        assertTrue(result.output, result.output.contains("OK update movies=217000"))
        assertTrue(result.output, result.output.contains("calls=2"))
        val peak = Regex("peakMb=(\\d+)").find(result.output)?.groupValues?.get(1)?.toInt()
        assertTrue("the probe must report its peak heap: ${result.output}", peak != null)
        assertTrue(
            "the update held ${peak} MB, over the 140 MB budget: ${result.output}",
            peak!! <= 140,
        )
    }

    @Test
    fun `217000 old movies stay in memory while the update builds the new list`() {
        val result = runProbe(
            heap = "320m",
            args = listOf("217000", "--update-hold"),
            timeoutSeconds = 480,
        )
        println(result.output)

        assertEquals("probe failed:\n${result.output}", 0, result.exitCode)
        assertTrue(
            result.output,
            result.output.contains("OK update-hold old=217000 new=217000"),
        )
        assertTrue("the old list must stay reachable", result.output.contains("held=true"))
        val peak = Regex("peakMb=(\\d+)").find(result.output)?.groupValues?.get(1)?.toInt()
        assertTrue("the probe must report its peak heap: ${result.output}", peak != null)
        assertTrue(
            "the hold test held ${peak} MB, over the 220 MB budget: ${result.output}",
            peak!! <= 220,
        )
    }

    @Test
    fun `250000 old movies stay in memory while the update builds the new list`() {
        val result = runProbe(
            heap = "384m",
            args = listOf("250000", "--update-hold"),
            timeoutSeconds = 600,
        )
        println(result.output)

        assertEquals("probe failed:\n${result.output}", 0, result.exitCode)
        assertTrue(
            result.output,
            result.output.contains("OK update-hold old=250000 new=250000"),
        )
        assertTrue("the old list must stay reachable", result.output.contains("held=true"))
        val peak = Regex("peakMb=(\\d+)").find(result.output)?.groupValues?.get(1)?.toInt()
        assertTrue("the probe must report its peak heap: ${result.output}", peak != null)
        assertTrue(
            "the hold test held ${peak} MB, over the 220 MB budget: ${result.output}",
            peak!! <= 220,
        )
    }

    /**
     * The same 250 000 update with every explicit GC request disabled in the JVM.
     *
     * This is the honest budget test: the code may not ask for a collection. The probe runs with
     * `-XX:+DisableExplicitGC` and `--no-gc`, so its own setup calls are ignored too, and the
     * "after" check is skipped because only the collector decides when garbage is freed. The peak
     * is still sampled every 5 ms, and the old list must still be reachable.
     */
    @Test
    fun `250000 old movies stay in memory without explicit garbage collection`() {
        val result = runProbe(
            heap = "384m",
            args = listOf("250000", "--update-hold", "--no-gc"),
            timeoutSeconds = 600,
            jvmArgs = listOf("-XX:+DisableExplicitGC"),
        )
        println(result.output)

        assertEquals("probe failed:\n${result.output}", 0, result.exitCode)
        assertTrue(
            result.output,
            result.output.contains("OK update-hold old=250000 new=250000"),
        )
        assertTrue("the old list must stay reachable", result.output.contains("held=true"))
        assertTrue("explicit GC must be off in this run", result.output.contains("gc=off"))
        val peak = Regex("peakMb=(\\d+)").find(result.output)?.groupValues?.get(1)?.toInt()
        assertTrue("the probe must report its peak heap: ${result.output}", peak != null)
        assertTrue(
            "the no-GC hold test held ${peak} MB, over the 220 MB budget: ${result.output}",
            peak!! <= 220,
        )
    }

    @Test
    fun `the catalog hero reuses the plot already fetched for that film`() {
        val repository = FakeRepository(movies = movies, plotFor = { movie ->
            if (movie.id == "vod_501") "En handling från panelen." else null
        })
        val viewModel = LibraryViewModel(source, repository)

        assertNull("nothing is fetched for a hero that was never opened", viewModel.plotFor(movies.first()))
        viewModel.loadMoviePlot(movies.first())
        assertEquals("En handling från panelen.", viewModel.plotFor(movies.first()))

        // Closing the film drops the open state but keeps that one string for the hero.
        viewModel.closeMoviePlot()
        assertNull(viewModel.moviePlot.value)
        assertEquals("En handling från panelen.", viewModel.plotFor(movies.first()))
        assertNull("another film never inherits the description", viewModel.plotFor(movies.last()))
        assertEquals(1, repository.plotRequests.size)
    }

    @Test
    fun `a memory failure in the catalog is reported apart from the provider cap`() {
        val fake = FakeRepository(movies = movies).apply {
            catalog = Catalog(emptyList(), listOf(movies.first()), truncated = true, outOfMemory = true)
        }
        val viewModel = LibraryViewModel(source, fake)
        viewModel.ensureMovies()

        val data = (viewModel.movies.value as Loadable.Ready).value
        assertTrue("the screen must be able to name the real cause", data.outOfMemory)
        assertTrue(data.truncated)
    }

    // ---------------------------------------------------------------- 11: stable memory

    @Test
    fun `memory stays stable across repeated catalog passes`() {
        val result = runProbe(
            heap = "192m",
            args = listOf("217000", "--cycles", "200"),
            timeoutSeconds = 400,
        )
        println(result.output)

        assertEquals("probe failed:\n${result.output}", 0, result.exitCode)
        assertTrue(result.output, result.output.contains("OK movies=217000"))

        val first = Regex("CYCLES=200 retainedMb=(\\d+)").find(result.output)?.groupValues?.get(1)?.toInt()
        val second = Regex("CYCLES2=200 retainedMb=(\\d+)").find(result.output)?.groupValues?.get(1)?.toInt()
        assertTrue("both rounds must report their heap: ${result.output}", first != null && second != null)
        assertTrue(
            "repeated navigation must not grow the heap (round 1: ${first} MB, round 2: ${second} MB)",
            kotlin.math.abs(second!! - first!!) <= 16,
        )
    }

    // ---------------------------------------------------------------- fixtures

    private fun plotOrNull(body: String): String? =
        runCatching { XtreamParser.parseMoviePlot(body) }.getOrNull()

    private fun repository(delegate: ContentRepository) = CachedContentRepository(
        delegate = delegate,
        cache = CatalogCache(root),
        clock = { now },
    )

    private fun delegate() = FakeRepository(movies = movies)

    /** One in-memory profile; [catalog] is what `movies()` answers with. */
    private class FakeRepository(
        private val movies: List<Movie>,
        val plotFor: suspend (Movie) -> String? = { null },
    ) : ContentRepository {
        var catalog: Catalog<Movie>? = null
        var movieCalls = 0
        val plotRequests = mutableListOf<String>()

        override suspend fun live(source: PlaylistSource) =
            Playlist(sourceId = source.id, categories = emptyList(), channels = emptyList())

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> {
            movieCalls++
            return catalog ?: Catalog(
                categories = listOf(Category("10", "Action", StreamKind.MOVIE)),
                items = movies,
            )
        }

        override suspend fun moviePlot(source: PlaylistSource, movie: Movie): String? {
            plotRequests += movie.id
            return plotFor(movie)
        }

        override suspend fun series(source: PlaylistSource) =
            Catalog(emptyList(), emptyList<SeriesSummary>())

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = SeriesDetail(id = seriesId, name = fallbackName)

        override suspend fun epg(
            source: PlaylistSource,
            channel: Channel,
            limit: Int,
        ): List<EpgEntry> = emptyList()

        override suspend fun account(source: PlaylistSource) =
            XtreamAccount(username = "testuser", status = "Active", isActive = true)
    }

    private data class ProbeResult(val exitCode: Int, val output: String)

    private fun runProbe(
        heap: String,
        args: List<String>,
        timeoutSeconds: Long = 240,
        jvmArgs: List<String> = emptyList(),
    ): ProbeResult {
        val java = File(System.getProperty("java.home"), "bin/java").absolutePath
        val command = mutableListOf(
            java,
            "-Xmx$heap",
        )
        command += jvmArgs
        command += listOf(
            "-cp",
            System.getProperty("java.class.path"),
            "com.northstream.tv.data.xtream.CatalogHeapProbeKt",
        )
        command += args

        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertTrue("probe did not finish in time", process.waitFor(timeoutSeconds, TimeUnit.SECONDS))
        return ProbeResult(process.exitValue(), output.takeLast(6_000))
    }
}
