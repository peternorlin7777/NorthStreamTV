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
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * What the stored catalogs are allowed to contain (fas 8.1).
 *
 * The catalog cache is the one place where a whole provider's channel list is written to disk, so
 * it must not become a second copy of the profile's credentials: rows carry the provider's stream
 * id and the authenticated URL is assembled from the saved profile when the catalog is read.
 *
 * The upgrade path matters as much as the new format: files written before 8.1 hold the URLs and
 * the username in clear text, and they are removed the moment the app touches them.
 */
private val VERSIONED_HEADER = Regex("^#northstream\\t[23]\\t")

class CatalogCacheSecretsTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val username = "testuser"
    private val password = "synthetic-pass"

    private lateinit var root: File
    private var now = 1_700_000_000_000L

    private val channels = listOf(
        Channel(
            id = "xt_101",
            name = "Sportkanalen",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
            groupTitle = "Sport VIP",
            providerId = "101",
            number = 7,
            sourceId = "xt",
        ),
    )

    private val movies = listOf(
        Movie(
            id = "vod_501",
            name = "Standupkväll",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
            groupTitle = "4K STAND-UP",
            containerExtension = "mp4",
            providerId = "501",
            sourceId = "xt",
        ),
    )

    private val series = listOf(
        SeriesSummary(id = "series_900", providerId = "900", name = "Testserie", groupTitle = "Drama"),
    )

    @Before
    fun setUp() {
        root = Files.createTempDirectory("northstream-secrets").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun repository(delegate: FakeDelegate = delegate()) = CachedContentRepository(
        delegate = delegate,
        cache = CatalogCache(root),
        clock = { now },
    )

    private fun delegate() = FakeDelegate(channels = channels, movies = movies, series = series)

    private fun storedFiles(): List<File> = root.walkTopDown().filter { it.isFile }.toList()

    @Test
    fun `no catalog file carries the username the password or an authenticated url`() = runBlocking {
        val repository = repository()
        repository.live(source)
        repository.movies(source)
        repository.series(source)

        val files = storedFiles().filter { it.name.endsWith(".tsv") }
        assertEquals("all three sections must be stored", 3, files.size)

        files.forEach { file ->
            val text = file.readText()
            assertFalse("${file.name} must not contain the username", text.contains(username))
            assertFalse("${file.name} must not contain the password", text.contains(password))
            assertFalse(
                "${file.name} must not contain an authenticated stream URL",
                text.contains("/live/") || text.contains("/movie/") || text.contains("/series/"),
            )
            assertFalse(
                "${file.name} must not contain a host with a stream path",
                text.contains("panel.example:8080/"),
            )
        }
    }

    @Test
    fun `a stored catalog plays again even though the credentials are not on disk`() = runBlocking {
        repository().live(source)
        repository().movies(source)

        val later = delegate()
        val storedChannels = repository(later).live(source).channels
        val storedMovies = repository(later).movies(source).items

        assertEquals("the provider must not be asked again", 0, later.liveCalls)
        assertEquals(0, later.movieCalls)
        assertEquals(
            "the stream is rebuilt from the saved profile",
            "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
            storedChannels.single().streamUrl,
        )
        assertTrue(
            "a catalog row must not carry the stream URL",
            storedMovies.single().streamUrl.isEmpty(),
        )
        assertEquals("501", storedMovies.single().providerId)
    }

    @Test
    fun `changing the password rebuilds the stream with the saved profile`() = runBlocking {
        repository().live(source)

        val rotated = source.copy(password = "nytt-lösenord")
        val rebuilt = repository().live(rotated).channels.single()

        assertEquals(
            "the stored catalog must follow the profile's current password",
            "http://panel.example:8080/live/testuser/nytt-l%C3%B6senord/101.m3u8",
            rebuilt.streamUrl,
        )
        assertFalse("the old password must not be on disk", storedFiles().any { it.readText().contains(password) })
    }

    @Test
    fun `an old cache with authenticated urls is deleted and downloaded again`() = runBlocking {
        writeLegacyFile(
            section = "live",
            headerFingerprint = "http://panel.example:8080|$username",
            rows = listOf(
                "K\tSport VIP\tSport VIP\tLIVE",
                "I\txt_101\tSportkanalen\thttp://panel.example:8080/live/$username/$password/101.m3u8" +
                    "\tSport VIP\t\t\t101\t7\tLIVE\txt",
            ),
        )
        val directory = File(root, "xt")
        val legacy = File(directory, "live.tsv")
        assertTrue("the fixture must look like an old cache", legacy.readText().contains(password))

        val delegate = delegate()
        val result = repository(delegate).live(source)

        assertEquals("an old cache must not answer", 1, delegate.liveCalls)
        assertEquals(1, result.channels.size)
        val rewritten = legacy.readText()
        assertTrue("the file is stored in the new format", rewritten.startsWith("#northstream\t2\t"))
        assertFalse("the username must be gone", rewritten.contains(username))
        assertFalse("the password must be gone", rewritten.contains(password))
    }

    @Test
    fun `an old cache is removed even when the provider cannot be reached`() = runBlocking {
        writeLegacyFile(
            section = "movies",
            headerFingerprint = "http://panel.example:8080|$username",
            rows = listOf(
                "K\t4K STAND-UP\t4K STAND-UP\tMOVIE",
                "I\tvod_501\tStandupkväll\thttp://panel.example:8080/movie/$username/$password/501.mp4" +
                    "\t4K STAND-UP\tmp4\t\t\t\t\t\t501\txt",
            ),
        )
        val directory = File(root, "xt")
        assertTrue(File(directory, "movies.tsv").isFile)

        val failing = delegate().apply { failure = IOException("Servern svarade HTTP 500") }
        try {
            repository(failing).movies(source)
            fail("the error should reach the done screen")
        } catch (expected: IOException) {
            assertEquals("Servern svarade HTTP 500", expected.message)
        }

        assertFalse("the old file must be deleted even without a new one", File(directory, "movies.tsv").exists())
        assertFalse(File(directory, "movies.stamp").exists())
        assertFalse(storedFiles().any { it.isFile && it.readText().contains(password) })
    }

    @Test
    fun `a cache stored for another account is not served`() = runBlocking {
        repository().live(source)

        val other = delegate()
        repository(other).live(source.copy(username = "någon-annan"))

        assertEquals("another account must download its own catalog", 1, other.liveCalls)
    }

    @Test
    fun `the start sweep removes old files of profiles that are never opened`() = runBlocking {
        // One catalog in the current format, then two profiles written by an older version.
        repository().live(source)
        writeLegacyFile(
            section = "live",
            headerFingerprint = "http://gammal.example:8080|$username",
            rows = listOf(
                "I	gammal_1	Gammal kanal	http://gammal.example:8080/live/$username/$password/1.m3u8" +
                    "	Nyheter			1	1	LIVE	gammal",
            ),
            profile = "gammal",
        )
        writeLegacyFile(
            section = "movies",
            headerFingerprint = "http://annan.example:8080|$username",
            rows = listOf(
                "I	vod_9	Gammal film	http://annan.example:8080/movie/$username/$password/9.mp4" +
                    "	Action	mp4						9	annan",
            ),
            profile = "annan",
        )

        val removed = CatalogCache(root).purgeLegacyFiles()

        assertEquals("one old catalog per inactive profile", 2, removed)
        assertFalse("the old profile must leave no catalog", File(root, "gammal/live.tsv").exists())
        assertFalse(File(root, "gammal/live.stamp").exists())
        assertFalse(File(root, "annan/movies.tsv").exists())
        assertFalse(
            "nothing older than the current format may survive the sweep",
            storedFiles().any {
                it.name.endsWith(".tsv") && !VERSIONED_HEADER.containsMatchIn(it.readText())
            },
        )

        val current = File(root, "xt/live.tsv")
        assertTrue("the current format must be kept", current.isFile)
        assertTrue(current.readText().startsWith("#northstream\t2\t"))
        assertTrue("its download moment must be kept too", File(root, "xt/live.stamp").isFile)
    }

    @Test
    fun `the start sweep is safe to run repeatedly`() = runBlocking {
        repository().live(source)
        val file = File(root, "xt/live.tsv")
        val before = file.readText()

        assertEquals(0, CatalogCache(root).purgeLegacyFiles())
        assertEquals(0, CatalogCache(root).purgeLegacyFiles())
        assertEquals(0, CatalogCache(root).purgeLegacyFiles())

        assertEquals("a second run must not change the current catalog", before, file.readText())
        assertTrue(File(root, "xt/live.stamp").isFile)
    }

    @Test
    fun `the start sweep leaves everything outside the catalog cache alone`() = runBlocking {
        val marker = File(root, "anteckning.txt").apply { writeText("behåll mig") }
        writeLegacyFile(
            section = "series",
            headerFingerprint = "http://gammal.example:8080|$username",
            rows = listOf("I	series_1	1	Gammal serie	Drama	http://x/cover.jpg"),
            profile = "gammal",
        )

        CatalogCache(root).purgeLegacyFiles()

        assertTrue("only catalog files are swept", marker.isFile)
        assertEquals("behåll mig", marker.readText())
        assertFalse(File(root, "gammal/series.tsv").exists())
    }

    @Test
    fun `a deleted profile leaves nothing behind and the sweep still works`() = runBlocking {
        repository().live(source)
        CatalogCache(root).clear(source)
        assertFalse("a deleted profile takes its cache with it", File(root, "xt").exists())

        val legacy = File(root, "gammal").apply { mkdirs() }
        File(legacy, "live.tsv").writeText("#northstream\thttp://gammal.example:8080|$username\n")

        assertEquals(1, CatalogCache(root).purgeLegacyFiles())
        assertFalse(File(root, "gammal/live.tsv").exists())
    }

    @Test
    fun `backup rules exclude the catalog cache and the profiles for every version`() {
        val legacyRules = mainFile("src/main/res/xml/backup_rules.xml").readText()
        val modernRules = mainFile("src/main/res/xml/data_extraction_rules.xml").readText()

        listOf(legacyRules, modernRules).forEach { rules ->
            assertTrue("the catalog cache must be excluded", rules.contains("path=\"catalogs\""))
            assertTrue(
                "the profiles must be excluded (the password is Keystore-bound)",
                rules.contains("path=\"northstream_sources.xml\""),
            )
            assertTrue(rules.contains("domain=\"sharedpref\""))
            assertTrue(rules.contains("domain=\"file\""))
        }

        assertTrue(
            "device transfer needs its own rules on Android 12+",
            modernRules.contains("<device-transfer>"),
        )
        assertTrue(
            "cloud backup must not run without encryption",
            modernRules.contains("disableIfNoEncryptionCapabilities=\"true\""),
        )

        val manifest = mainFile("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""))
        assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
        assertTrue("backup stays on for the viewer's own data", manifest.contains("android:allowBackup=\"true\""))
    }

    /**
     * Writes a catalog the way versions before 8.1 did: no format version in the header, the
     * username in the fingerprint and the full authenticated URL in the stream column.
     */
    private fun writeLegacyFile(
        section: String,
        headerFingerprint: String,
        rows: List<String>,
        profile: String = "xt",
    ) {
        val directory = File(root, profile).apply { mkdirs() }
        File(directory, "$section.tsv").writeText(
            buildString {
                append("#northstream\t")
                append(headerFingerprint)
                append('\n')
                rows.forEach { append(it).append('\n') }
            },
        )
        File(directory, "$section.stamp").writeText(now.toString())
    }

    /** Unit tests run from the module directory, but a different working directory is tolerated. */
    private fun mainFile(path: String): File {
        val candidates = listOf(File(path), File("app/$path"))
        return candidates.firstOrNull { it.isFile }
            ?: error("Hittade inte $path (arbetskatalog ${File(".").absolutePath})")
    }

    private class FakeDelegate(
        var channels: List<Channel>,
        var movies: List<Movie>,
        var series: List<SeriesSummary>,
    ) : ContentRepository {
        var liveCalls = 0
        var movieCalls = 0
        var seriesCalls = 0
        var failure: IOException? = null

        private fun maybeFail() {
            failure?.let { throw it }
        }

        override suspend fun live(source: PlaylistSource): Playlist {
            liveCalls++
            maybeFail()
            return Playlist(
                sourceId = source.id,
                categories = channels.map { Category(it.groupTitle, it.groupTitle) }.distinct(),
                channels = channels,
            )
        }

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> {
            movieCalls++
            maybeFail()
            return Catalog(
                categories = movies.map { Category(it.groupTitle, it.groupTitle, StreamKind.MOVIE) }.distinct(),
                items = movies,
            )
        }

        override suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> {
            seriesCalls++
            maybeFail()
            return Catalog(
                categories = series.map { Category(it.groupTitle, it.groupTitle, StreamKind.SERIES) }.distinct(),
                items = series,
            )
        }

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
