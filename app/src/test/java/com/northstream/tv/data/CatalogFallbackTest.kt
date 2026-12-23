package com.northstream.tv.data

import com.northstream.tv.data.local.CatalogCache
import com.northstream.tv.data.local.CatalogSection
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
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * The upgrade from 2.2.3's movie cache (format 2) to the light format 3.
 *
 * Format 2 is credential-free, so it may stay on disk as an offline fallback. It is deleted only
 * after a complete format 3 file has been written and read back. A failed, cancelled or
 * memory-cut download must leave it exactly where it was.
 */
class CatalogFallbackTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private lateinit var root: File
    private var now = 1_700_000_000_000L

    private val movies = listOf(
        Movie(
            id = "vod_501",
            name = "Standupkväll",
            groupTitle = "4K STAND-UP",
            rating = "7.5",
            duration = "01:30:00",
            year = "2020",
            providerId = "501",
        ),
        Movie(
            id = "vod_502",
            name = "Gangsterfilm",
            groupTitle = "4K MAFIA",
            rating = "8.1",
            providerId = "502",
        ),
    )

    @Before
    fun setUp() {
        root = Files.createTempDirectory("northstream-fallback").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    // ------------------------------------------------------------ the sweep

    @Test
    fun `a format 2 movie file is kept as fallback by the start sweep`() = runBlocking {
        writeV2Primary()

        CatalogCache(root).purgeLegacyFiles()

        assertFalse("the old name must be free for format 3", primary().exists())
        assertTrue("the old rows must survive as a fallback", fallback().isFile)
        assertTrue(fallback().readText().startsWith("#northstream\t2\t"))
    }

    @Test
    fun `the start sweep removes a half written body file`() = runBlocking {
        writeV2Primary()
        val directory = File(root, "xt")
        // The rows of a write that never finished: the header would come only after them.
        val body = File(directory, "movies.tsv.body").apply { writeText("I\tvod_501\tAvbruten\n") }
        val temp = File(directory, "live.tsv.tmp").apply { writeText("#northstream\t2\t…\n") }

        val removed = CatalogCache(root).purgeLegacyFiles()

        assertFalse("a body without a header is never a stored catalog", body.exists())
        assertFalse("a temp file from an interrupted write is not a catalog", temp.exists())
        assertEquals("both files are counted in the sweep result", 2, removed)
        assertTrue("the format 2 fallback is still there", fallback().isFile)
    }

    @Test
    fun `a start sweep with a complete format 3 file drops the fallback`() = runBlocking {
        writeV2Primary()
        repository(delegate()).movies(source)

        assertTrue("the new catalog is on disk", primary().readText().startsWith("#northstream\t3\t"))
        assertFalse("a complete format 3 copy makes the fallback pointless", fallback().exists())
    }

    // ------------------------------------------------------------ offline

    @Test
    fun `an offline start serves the format 2 fallback without warning about the wrong thing`() =
        runBlocking {
            writeV2Primary()

            val failing = delegate().apply { error = IOException("Servern svarade HTTP 500") }
            val loaded = repository(failing).movies(source)

            assertEquals(
                "the old catalog answers when the provider cannot be reached",
                listOf("Standupkväll", "Gangsterfilm"),
                loaded.items.map { it.name },
            )
            assertTrue("the viewer is told it is the saved catalog", loaded.servedFromCache)
            assertFalse(loaded.outOfMemory)
            assertFalse(loaded.truncated)
            // The old row has the plot in the middle: the fallback decoder must skip it, or the
            // rest of the metadata would move one column.
            assertEquals("7.5", loaded.items.first().rating)
            assertEquals("01:30:00", loaded.items.first().duration)
            assertEquals("2020", loaded.items.first().year)
            assertTrue("the fallback is still there for the next start", fallback().isFile)
        }

    @Test
    fun `a format 2 file from another account is not served`() = runBlocking {
        writeV2Primary()

        val other = source.copy(username = "annat-konto")
        val failing = delegate().apply { error = IOException("nere") }
        try {
            repository(failing).movies(other)
            fail("another account must not read this fallback")
        } catch (expected: IOException) {
            assertEquals("nere", expected.message)
        }
    }

    // ------------------------------------------------------------ the new copy

    @Test
    fun `a truncated format 3 catalog keeps the fallback`() = runBlocking {
        writeV2Primary()

        val capped = delegate().apply { catalog = Catalog(emptyList(), movies, truncated = true) }
        val loaded = repository(capped).movies(source)

        assertTrue(loaded.truncated)
        assertFalse("a capped list is not a complete replacement", loaded.servedFromCache)
        assertTrue(fallback().isFile)
        assertFalse("the plot never reaches format 3", primary().readText().contains("Gammal handling"))
    }

    @Test
    fun `a memory failure leaves the fallback untouched and serves it`() = runBlocking {
        writeV2Primary()

        val broken = delegate().apply {
            catalog = Catalog(
                categories = emptyList(),
                items = listOf(movies.first()),
                truncated = true,
                outOfMemory = true,
            )
        }
        val loaded = repository(broken).movies(source)

        assertEquals(
            "the complete old list answers instead of the cut one",
            listOf("Standupkväll", "Gangsterfilm"),
            loaded.items.map { it.name },
        )
        assertTrue("a memory failure is still a failed download", loaded.servedFromCache)
        assertTrue(fallback().isFile)
    }

    @Test
    fun `a cancelled download leaves the fallback untouched`() = runBlocking {
        writeV2Primary()
        val before = primary().readText()

        val cancelled = delegate().apply { cancel = true }
        try {
            repository(cancelled).movies(source)
            fail("a cancellation must reach the caller")
        } catch (expected: CancellationException) {
            // Expected: the screen stops loading instead of lying about a saved catalog.
        }

        assertEquals("nothing may change on disk", before, fallback().readText())
        assertFalse("the old name must stay free for the new file", primary().exists())
    }

    @Test
    fun `profiles keep their own fallback`() = runBlocking {
        writeV2Primary()
        val other = source.copy(id = "xt2", name = "Annan panel", username = "annan")
        repository(delegate()).movies(other)

        assertTrue("the second profile has its own cache", File(root, "xt2/movies.tsv").isFile)
        assertTrue("the first profile's fallback is untouched", File(root, "xt/movies.v2.tsv").isFile)
    }

    // ------------------------------------------------------------ downgrade

    @Test
    fun `a format 3 file is not a format 2 file for an older build`() = runBlocking {
        writeV2Primary()

        // A capped list is usable but not complete, so the old copy stays next to it.
        val capped = delegate().apply { catalog = Catalog(emptyList(), movies, truncated = true) }
        repository(capped).movies(source)

        // 2.2.3 keeps a file only when the header version is "2"; everything else is deleted.
        val version3 = primary().readText().lineSequence().first()
            .removePrefix("#northstream\t").split('\t').first()
        assertEquals("3", version3)
        assertTrue("the old build can never read a version 3 row as its own", version3 != "2")

        // A kept fallback still says 2, so 2.2.3 leaves it alone instead of misreading it.
        val version2 = fallback().readText().lineSequence().first()
            .removePrefix("#northstream\t").split('\t').first()
        assertEquals("2", version2)
    }

    @Test
    fun `a format 3 file that does not match its own row count keeps the fallback`() = runBlocking {
        writeV2Primary()
        // First start: the 2.2.3 file becomes the fallback.
        CatalogCache(root).purgeLegacyFiles()
        val directory = File(root, "xt")
        // The header promises three rows; only two are there. A file like this must never count
        // as complete, or the fallback would go while the new copy is short.
        val header = "#northstream\t3\t${fingerprint()}\t0\t3"
        val rows = movies.take(2).joinToString("\n") { movie ->
            "I\t${movie.id}\t${movie.name}\t${movie.providerId}\t${movie.groupTitle}\t\t" +
                "${movie.containerExtension}\t${movie.rating}\t${movie.duration}\t${movie.year}\t\t1\t${movie.sourceId}"
        }
        File(directory, "movies.tsv").writeText(header + "\n" + rows + "\n")

        CatalogCache(root).purgeLegacyFiles()

        assertTrue("the newer file is left for the next start to replace", primary().isFile)
        assertTrue("a short file does not cost the viewer the fallback", fallback().isFile)
    }

    /**
     * The file rules of the shipped 2.2.3 build, taken from its own source at the release commit.
     *
     * It keeps a stored catalog only when the header version is "2"; every other `.tsv` goes,
     * with its stamp. A format 3 file is foreign to it, so it can never read a light row as a
     * format 2 row with the plot in the middle.
     */
    @Test
    fun `the 2_2_3 rules remove the new file and keep the fallback and user data`() = runBlocking {
        writeV2Primary()
        val capped = delegate().apply { catalog = Catalog(emptyList(), movies, truncated = true) }
        repository(capped).movies(source)

        val userData = File(root, "sources.json")
        userData.writeText("{\"profiles\":[\"Testpanel\"]}")
        val fallbackBefore = fallback().readBytes()
        val userDataBefore = userData.readBytes()

        val directory = File(root, "xt")
        directory.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".tsv") }
            .forEach { file ->
                val parts = file.readText().lineSequence().first()
                    .removePrefix("#northstream\t").split('\t')
                if (parts.size >= 2 && parts[0] == "2") return@forEach
                file.delete()
                File(directory, file.name.removeSuffix(".tsv") + ".stamp").delete()
            }

        assertFalse("2.2.3 cannot use the light format", primary().exists())
        assertFalse("its stamp goes with the file", File(directory, "movies.stamp").exists())
        assertTrue("the fallback is not touched", fallback().isFile)
        assertTrue("the fallback bytes are unchanged", fallbackBefore.contentEquals(fallback().readBytes()))
        assertTrue("user data is never part of the cache sweep", userDataBefore.contentEquals(userData.readBytes()))
    }

    // ------------------------------------------------------------ checksum

    @Test
    fun `the header carries a checksum for the movie body`() = runBlocking {
        writeV2Primary()
        val capped = delegate().apply { catalog = Catalog(emptyList(), movies, truncated = true) }
        repository(capped).movies(source)

        val header = primary().readText().lineSequence().first().split('\t')
        assertEquals("prefix, version, fingerprint, capped, rows, checksum", 6, header.size)
        assertEquals("3", header[1])
        assertEquals("1", header[3])
        assertEquals("2", header[4])
        assertEquals("the checksum is eight hex digits", 8, header[5].length)
        assertNotNull("the checksum is a number", header[5].toLongOrNull(16))
    }

    @Test
    fun `a changed row fails the checksum and the fallback answers`() = runBlocking {
        writeV2Primary()
        val capped = delegate().apply { catalog = Catalog(emptyList(), movies, truncated = true) }
        repository(capped).movies(source)

        // One letter changes; tabs, row count and header stay as they were.
        primary().writeText(primary().readText().replaceFirst("Standupkväll", "Standupkvall"))
        assertNull(
            "a file whose bytes do not match the checksum is not a stored catalog",
            CatalogCache(root).read(source, CatalogSection.MOVIES, ::decodeMovie),
        )

        val offline = delegate().apply { error = IOException("Servern svarade HTTP 500") }
        val loaded = repository(offline).movies(source)
        assertTrue("the viewer is told it is the saved catalog", loaded.servedFromCache)
        assertEquals(
            "the untrusted new copy is never shown in place of the old one",
            listOf("Standupkväll", "Gangsterfilm"),
            loaded.items.map { it.name },
        )
        assertTrue("the fallback is still there", fallback().isFile)
    }

    @Test
    fun `a truncated movie file fails the checksum`() = runBlocking {
        writeV2Primary()
        val capped = delegate().apply { catalog = Catalog(emptyList(), movies, truncated = true) }
        repository(capped).movies(source)

        val text = primary().readText()
        primary().writeText(text.dropLast(12))

        assertNull(CatalogCache(root).read(source, CatalogSection.MOVIES, ::decodeMovie))
        assertTrue("the fallback is kept for a short file", fallback().isFile)
    }

    @Test
    fun `an interrupted write keeps the stored file and the fallback`() = runBlocking {
        writeV2Primary()
        val capped = delegate().apply { catalog = Catalog(emptyList(), movies, truncated = true) }
        repository(capped).movies(source)
        val stored = primary().readBytes()
        val reserved = fallback().readBytes()

        CatalogCache(root).write(
            source = source,
            section = CatalogSection.MOVIES,
            catalog = Catalog(emptyList(), movies, truncated = true),
            fetchedAtMillis = now,
            encode = { movie ->
                if (movie.providerId == "502") throw IOException("avbruten skrivning")
                listOf(
                    movie.id, movie.name, movie.providerId, movie.groupTitle, movie.logoUrl,
                    movie.containerExtension, movie.rating, movie.duration, movie.year,
                    movie.genre, movie.addedAtSeconds?.toString(), movie.sourceId,
                )
            },
        )

        assertTrue(
            "a failed write never replaces a working file",
            stored.contentEquals(primary().readBytes()),
        )
        assertTrue("the fallback is untouched", reserved.contentEquals(fallback().readBytes()))
        assertFalse("no half written temp file stays", File(root, "xt/movies.tsv.tmp").exists())
        assertFalse("no body file stays", File(root, "xt/movies.tsv.body").exists())
        assertNotNull(
            "the previous catalog still reads",
            CatalogCache(root).read(source, CatalogSection.MOVIES, ::decodeMovie),
        )
    }

    // ------------------------------------------------------------ fixtures

    private fun decodeMovie(fields: List<String>): Movie = Movie(
        id = fields[0],
        name = fields[1],
        groupTitle = fields.getOrNull(3).orEmpty(),
        logoUrl = fields.getOrNull(4),
        containerExtension = fields.getOrNull(5).orEmpty(),
        rating = fields.getOrNull(6),
        duration = fields.getOrNull(7),
        year = fields.getOrNull(8),
        genre = fields.getOrNull(9),
        sourceId = fields.getOrNull(11).orEmpty(),
        addedAtSeconds = fields.getOrNull(10)?.toLongOrNull(),
        providerId = fields.getOrNull(2).orEmpty(),
    )

    private fun primary() = File(root, "xt/movies.tsv")

    private fun fallback() = File(root, "xt/movies.v2.tsv")

    /** Writes 2.2.3's movie file: format 2 header, one plot column after the rating. */
    private fun writeV2Primary() {
        val directory = File(root, "xt").apply { mkdirs() }
        val header = "#northstream\t2\t${fingerprint()}"
        val body = movies.joinToString("") { movie ->
            "I\t${movie.id}\t${movie.name}\t${movie.providerId}\t${movie.groupTitle}\t" +
                "\t${movie.containerExtension}\t${movie.rating}\tGammal handling\t" +
                "${movie.duration}\t${movie.year}\t\t1700000000\t${movie.sourceId}\n"
        }
        File(directory, "movies.tsv").writeText(header + "\n" + body)
        File(directory, "movies.stamp").writeText(now.toString())
    }

    /** The same fingerprint the cache computes: server plus a hash of the username. */
    private fun fingerprint(): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(source.username.orEmpty().trim().toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "${source.url.trim()}|$hex"
    }

    private fun repository(delegate: ContentRepository) =
        CachedContentRepository(
            delegate = delegate,
            cache = CatalogCache(root),
            clock = { now },
        )

    private fun delegate() = FakeRepository(movies)

    private class FakeRepository(
        private val movies: List<Movie>,
    ) : ContentRepository {
        var catalog: Catalog<Movie>? = null
        var error: Exception? = null
        var cancel = false
        var calls = 0

        override suspend fun live(source: PlaylistSource) =
            Playlist(sourceId = source.id, categories = emptyList(), channels = emptyList())

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> {
            calls++
            if (cancel) throw CancellationException("left the screen")
            error?.let { throw it }
            return catalog ?: Catalog(
                categories = listOf(Category("10", "Action", StreamKind.MOVIE)),
                items = movies,
            )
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
}
