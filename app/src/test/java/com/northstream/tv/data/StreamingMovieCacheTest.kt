package com.northstream.tv.data

import com.northstream.tv.R
import com.northstream.tv.core.UserFacingError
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
import com.northstream.tv.data.xtream.XtreamParser
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * The production streaming path: [CachedContentRepository] writing rows from
 * [StreamingMovieSource] through [CatalogCache.writeMovieStream], then reading the verified file
 * back.
 *
 * The list-building path is never allowed here. The fake answers [ContentRepository.movies] with
 * an assertion, so a fallback to the old route shows up as a failed test instead of passing
 * silently. Every failure path must leave the previous complete format 3 file byte for byte.
 */
class StreamingMovieCacheTest {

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

    @Before
    fun setUp() {
        root = Files.createTempDirectory("northstream-streaming-cache").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    // ------------------------------------------------------------ normal writes

    @Test
    fun `a streamed write installs a verified format 3 file`() = runBlocking {
        val fake = FakeStreaming(Plan.Complete(3))

        val loaded = repository(fake).movies(source)

        assertEquals("the screen gets the streamed rows", 3, loaded.items.size)
        assertEquals("Film 2", loaded.items[2].name)
        assertFalse("a complete answer is not a cached fallback", loaded.servedFromCache)
        assertFalse(loaded.truncated)
        assertFalse(loaded.outOfMemory)
        assertEquals("the list route must never run", 0, fake.listCalls)

        val header = primary().bufferedReader().use { it.readLine() }.split('\t')
        assertEquals("#northstream", header[0])
        assertEquals("3", header[1])
        assertEquals("0", header[3])
        assertEquals("3", header[4])
        assertEquals("the checksum is eight hex digits", 8, header[5].length)
        assertTrue("the checksum is a number", header[5].toLongOrNull(16) != null)

        val lines = primary().readLines()
        assertEquals("header, one category and three rows", 5, lines.size)
        assertTrue(lines[1].startsWith("K\t"))
        assertEquals(3, lines.count { it.startsWith("I\t") })
        assertFalse("no plot may reach format 3", primary().readText().contains("Handling"))
        assertTrue("the download moment is stored", stamp().isFile)
        assertFalse("no body file stays", body().exists())
        assertFalse("no temp file stays", temp().exists())
    }

    @Test
    fun `a failed atomic install leaves the complete stored file untouched`() = runBlocking {
        repository(Plan.Complete(2)).movies(source)
        val before = primary().readBytes()
        val stampBefore = stamp().readText()
        now += 73 * hour

        val fake = FakeStreaming(Plan.Complete(4))
        val loaded = repository(fake, install = { _, _ -> throw IOException("rename failed") })
            .movies(source)

        assertEquals(
            "the previous complete catalog answers",
            listOf("Film 0", "Film 1"),
            loaded.items.map { it.name },
        )
        assertTrue("the viewer is told it is the saved copy", loaded.servedFromCache)
        assertArrayEquals("the old file must be byte for byte", before, primary().readBytes())
        assertEquals("the download moment must not move", stampBefore, stamp().readText())
        assertFalse(body().exists())
        assertFalse(temp().exists())
        assertEquals(0, fake.listCalls)
    }

    @Test
    fun `250000 streamed movies are written and read back`() = runBlocking {
        val fake = FakeStreaming(Plan.Complete(250_000))

        val loaded = repository(fake).movies(source)

        assertEquals(250_000, loaded.items.size)
        assertEquals("Film 249999", loaded.items.last().name)
        assertEquals(0, fake.listCalls)

        val header = primary().bufferedReader().use { it.readLine() }.split('\t')
        assertEquals("250000", header[4])
        assertEquals("0", header[3])
        assertEquals(8, header[5].length)
        assertTrue("the file must hold all rows", primary().length() > 1_000_000)
        assertTrue(stamp().isFile)
        assertFalse(body().exists())
        assertFalse(temp().exists())
    }

    // ------------------------------------------------------------ memory failures

    @Test
    fun `an out of memory result never replaces the stored catalog`() = runBlocking {
        repository(Plan.Complete(2)).movies(source)
        val before = primary().readBytes()
        val stampBefore = stamp().readText()
        now += 73 * hour

        // Exactly what XtreamParser.streamMovieCatalog returns after it catches the error: two
        // accepted rows on disk, then a result that says the heap ran out.
        val fake = FakeStreaming(Plan.OutOfMemoryAfter(1))
        val loaded = repository(fake).movies(source)

        assertEquals(
            "the complete stored catalog answers",
            listOf("Film 0", "Film 1"),
            loaded.items.map { it.name },
        )
        assertTrue("the viewer is told it is the saved copy", loaded.servedFromCache)
        assertFalse("a stored complete catalog is not truncated", loaded.truncated)
        assertFalse(loaded.outOfMemory)
        assertEquals(1, fake.streamCalls)
        assertEquals("the list route must never run", 0, fake.listCalls)

        assertArrayEquals("the stored file must not change", before, primary().readBytes())
        assertEquals("the download moment must not move", stampBefore, stamp().readText())
        assertFalse(body().exists())
        assertFalse(temp().exists())

        // The next start must still report a complete saved catalog, not a truncated one.
        val after = repository(FakeStreaming(Plan.ThrowAfter(0, IOException("offline"))))
            .movies(source)
        assertEquals(2, after.items.size)
        assertTrue(after.servedFromCache)
        assertFalse(after.truncated)
        assertFalse(after.outOfMemory)
    }

    @Test
    fun `an out of memory result with nothing stored is a clear error and writes no file`() =
        runBlocking {
            try {
                repository(FakeStreaming(Plan.OutOfMemoryAfter(10))).movies(source)
                fail("a memory failure without a stored copy must reach the caller")
            } catch (expected: OutOfMemoryError) {
                // Expected: the view model turns this into the memory error message.
            }

            assertFalse("no incomplete catalog may be installed", primary().exists())
            assertFalse("no stamp may be written", stamp().exists())
            assertFalse(body().exists())
            assertFalse(temp().exists())
        }

    @Test
    fun `an out of memory error thrown while writing leaves the stored file untouched`() =
        runBlocking {
            repository(Plan.Complete(1)).movies(source)
            val before = primary().readBytes()
            val stampBefore = stamp().readText()
            now += 73 * hour

            var written = 0
            try {
                CatalogCache(root).writeMovieStream(
                    source = source,
                    categories = listOf(Category("10", "Action", StreamKind.MOVIE)),
                    fetchedAtMillis = now,
                    writeRow = { _, _ ->
                        written++
                        if (written == 2) throw OutOfMemoryError("the writer ran out of memory")
                    },
                ) { accept ->
                    accept(movie(10))
                    accept(movie(11))
                    CatalogCache.MovieStreamResult(rows = 2, truncated = false, outOfMemory = false)
                }
                fail("the writer's memory error must reach the caller")
            } catch (expected: OutOfMemoryError) {
                // Expected: only the temporary files are cleaned up.
            }

            assertEquals("one row was written before the failure", 2, written)
            assertArrayEquals("the stored file must not change", before, primary().readBytes())
            assertEquals("the download moment must not move", stampBefore, stamp().readText())
            assertFalse(body().exists())
            assertFalse(temp().exists())
        }

    // ------------------------------------------------------------ aborts and damaged files

    @Test
    fun `a cancelled stream leaves the stored catalog untouched`() = runBlocking {
        repository(Plan.Complete(2)).movies(source)
        val before = primary().readBytes()
        val stampBefore = stamp().readText()
        now += 73 * hour

        val fake = FakeStreaming(Plan.ThrowAfter(1, CancellationException("left the screen")))
        try {
            repository(fake).movies(source)
            fail("a cancelled stream must stay cancelled")
        } catch (expected: CancellationException) {
            // Expected: the screen stops loading instead of showing a saved catalog.
        }

        assertArrayEquals(before, primary().readBytes())
        assertEquals(stampBefore, stamp().readText())
        assertFalse(body().exists())
        assertFalse(temp().exists())
        assertEquals(0, fake.listCalls)
    }

    @Test
    fun `a file that fails the row count check is never installed`() = runBlocking {
        repository(Plan.Complete(2)).movies(source)
        val before = primary().readBytes()
        val stampBefore = stamp().readText()
        now += 73 * hour

        // The parser says two rows, the cache wrote one: the header and the body disagree.
        val fake = FakeStreaming(Plan.RowMismatch(written = 1, declared = 2))
        val loaded = repository(fake).movies(source)

        assertEquals(
            "the complete stored catalog answers instead",
            listOf("Film 0", "Film 1"),
            loaded.items.map { it.name },
        )
        assertTrue(loaded.servedFromCache)
        assertArrayEquals("a failed verification must not cost the old file", before, primary().readBytes())
        assertEquals(stampBefore, stamp().readText())
        assertFalse(body().exists())
        assertFalse(temp().exists())
        assertEquals(0, fake.listCalls)
    }

    @Test
    fun `a file that fails verification with nothing stored gives a clear error`() = runBlocking {
        try {
            repository(FakeStreaming(Plan.RowMismatch(written = 1, declared = 2))).movies(source)
            fail("an untrusted file without a stored copy must fail")
        } catch (expected: Exception) {
            val message = (expected as? UserFacingError)?.userMessage
            assertEquals(
                "the viewer gets the catalog failure message",
                R.string.catalog_load_failed,
                message?.resId,
            )
        }

        assertFalse("no untrusted file may stay installed", primary().exists())
        assertFalse("no stamp may be written", stamp().exists())
        assertFalse(body().exists())
        assertFalse(temp().exists())
    }

    @Test
    fun `a corrupt checksum is never served`() = runBlocking {
        repository(Plan.Complete(2)).movies(source)
        // Change one body byte without touching the header: the CRC32 no longer matches.
        primary().writeText(primary().readText().replace("Film 1", "Film X"))
        val stampBefore = stamp().readText()

        // A fresh stamp means no download is needed, but the corrupt file is still rejected.
        val offline = FakeStreaming(Plan.ThrowAfter(0, IOException("offline")))
        try {
            repository(offline).movies(source)
            fail("a file with a bad checksum must not answer")
        } catch (expected: IOException) {
            // Expected: no valid stored copy and no network.
        }
        assertEquals(0, offline.listCalls)
        assertEquals("the failed read must not move the stamp", stampBefore, stamp().readText())

        // A complete answer replaces the damaged file and the next read is trusted again.
        val good = FakeStreaming(Plan.Complete(3))
        val loaded = repository(good).movies(source)
        assertEquals(3, loaded.items.size)
        assertEquals(1, good.streamCalls)
        assertTrue(primary().readText().contains("Film 2"))
    }

    @Test
    fun `a truncated catalog is installed and keeps its note after a restart`() = runBlocking {
        val loaded = repository(Plan.Complete(5, truncated = true)).movies(source)

        assertTrue("the capped list is reported", loaded.truncated)
        assertFalse(loaded.outOfMemory)
        assertEquals(5, loaded.items.size)
        val header = primary().bufferedReader().use { it.readLine() }.split('\t')
        assertEquals("the header keeps the cap", "1", header[3])
        assertEquals("5", header[4])

        // A restart with an offline provider reads the stored file: the note must survive.
        val after = repository(FakeStreaming(Plan.ThrowAfter(0, IOException("offline"))))
            .movies(source)
        assertEquals(5, after.items.size)
        // Served from the stored copy as the current catalog, not as a fallback: a fresh start
        // has no failed download to report.
        assertTrue("the saved list is still marked as capped", after.truncated)
        assertFalse(after.servedFromCache)
    }

    // ------------------------------------------------------------ fixtures

    private fun repository(plan: Plan) = repository(FakeStreaming(plan))

    private fun repository(fake: FakeStreaming) = CachedContentRepository(
        delegate = fake,
        cache = CatalogCache(root),
        clock = { now },
    )

    private fun repository(
        fake: FakeStreaming,
        install: (File, File) -> Unit,
    ) = CachedContentRepository(
        delegate = fake,
        cache = CatalogCache(root, installVerified = install),
        clock = { now },
    )

    private fun primary() = File(root, "xt/movies.tsv")
    private fun stamp() = File(root, "xt/movies.stamp")
    private fun body() = File(root, "xt/movies.tsv.body")
    private fun temp() = File(root, "xt/movies.tsv.tmp")

    private sealed interface Plan {
        data class Complete(val count: Int, val truncated: Boolean = false) : Plan
        data class OutOfMemoryAfter(val rows: Int) : Plan
        data class ThrowAfter(val rows: Int, val error: Throwable) : Plan
        data class RowMismatch(val written: Int, val declared: Int) : Plan
    }

    /**
     * A real [StreamingMovieSource]. It builds rows on the fly, so the 250 000 test never holds a
     * second prepared list beside the catalog being verified.
     */
    private class FakeStreaming(private val plan: Plan) : ContentRepository, StreamingMovieSource {
        var listCalls = 0
        var streamCalls = 0

        override suspend fun movieCategories(source: PlaylistSource): List<Category> =
            listOf(Category("10", "Action", StreamKind.MOVIE))

        override suspend fun streamMovies(
            source: PlaylistSource,
            categories: List<Category>,
            accept: (Movie) -> Unit,
        ): XtreamParser.MovieStream {
            streamCalls++
            return when (plan) {
                is Plan.Complete -> {
                    repeat(plan.count) { index -> accept(movie(index)) }
                    XtreamParser.MovieStream(plan.count, plan.truncated, outOfMemory = false)
                }
                is Plan.OutOfMemoryAfter -> {
                    repeat(plan.rows) { index -> accept(movie(index)) }
                    // The same result XtreamParser.streamMovieCatalog returns after its catch.
                    XtreamParser.MovieStream(plan.rows, truncated = true, outOfMemory = true)
                }
                is Plan.ThrowAfter -> {
                    repeat(plan.rows) { index -> accept(movie(index)) }
                    throw plan.error
                }
                is Plan.RowMismatch -> {
                    repeat(plan.written) { index -> accept(movie(index)) }
                    XtreamParser.MovieStream(plan.declared, truncated = false, outOfMemory = false)
                }
            }
        }

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> {
            listCalls++
            throw AssertionError("the list route must not run for a streaming source")
        }

        override suspend fun live(source: PlaylistSource) =
            Playlist(sourceId = source.id, categories = emptyList(), channels = emptyList())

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
}

/** One row for the streamed fake; top level so the nested fake can call it too. */
private fun movie(index: Int) = Movie(
    id = "vod_$index",
    name = "Film $index",
    groupTitle = "Action",
    providerId = index.toString(),
    containerExtension = "mp4",
)
