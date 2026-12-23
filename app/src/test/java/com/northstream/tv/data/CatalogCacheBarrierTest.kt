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
import com.northstream.tv.data.model.XtreamAccount
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The start barrier (fas 8.1).
 *
 * The sweep of old cache files runs on `Dispatchers.IO` from the application's `onCreate`, while
 * the first screen is already being built. Without a barrier a profile can be opened in that
 * window: a read could see a file that is being deleted, and a write's `.tmp` could be removed by
 * the sweep just before it is renamed. Both wait for the sweep here, the sweep runs exactly once,
 * and the cache behaves normally afterwards.
 */
class CatalogCacheBarrierTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val channel = Channel(
        id = "xt_101",
        name = "Sportkanalen",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
        groupTitle = "Sport VIP",
        providerId = "101",
        sourceId = "xt",
    )

    private lateinit var root: File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("northstream-barrier").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    /** Writes a catalog in the current format, so the tests start from a usable cache. */
    private fun seedCache() = runBlocking {
        CachedContentRepository(FakeDelegate(), CatalogCache(root)).live(source)
        Unit
    }

    private fun decode(fields: List<String>): String? = fields.firstOrNull()

    @Test
    fun `a catalog read waits until the start sweep has finished`() = runBlocking {
        withTimeout(10_000) {
            seedCache()
            val sweepStarted = CompletableDeferred<Unit>()
            val releaseSweep = CompletableDeferred<Unit>()
            val cache = CatalogCache(
                root = root,
                onSweepStart = {
                    sweepStarted.complete(Unit)
                    releaseSweep.await()
                },
            )

            val read = async(Dispatchers.Default) {
                cache.read(source, CatalogSection.LIVE, ::decode)
            }

            sweepStarted.await()
            delay(150)
            assertFalse("a read must wait for the sweep to finish", read.isCompleted)

            releaseSweep.complete(Unit)
            val stored = read.await()
            assertNotNull("the stored catalog must be served after the sweep", stored)
            assertEquals("xt_101", stored!!.catalog.items.single())
        }
    }

    @Test
    fun `a catalog write waits until the start sweep has finished`() = runBlocking {
        withTimeout(10_000) {
            val sweepStarted = CompletableDeferred<Unit>()
            val releaseSweep = CompletableDeferred<Unit>()
            val cache = CatalogCache(
                root = root,
                onSweepStart = {
                    sweepStarted.complete(Unit)
                    releaseSweep.await()
                },
            )

            val write = async(Dispatchers.Default) {
                cache.write(
                    source = source,
                    section = CatalogSection.SERIES,
                    catalog = Catalog(categories = emptyList(), items = listOf("en serie")),
                    fetchedAtMillis = 1_700_000_000_000L,
                    encode = { value -> listOf(value) },
                )
            }

            sweepStarted.await()
            delay(150)
            assertFalse("a write must wait for the sweep to finish", write.isCompleted)
            assertFalse(
                "no catalog or .tmp may exist while the sweep runs",
                File(root, "xt/series.tsv").exists() || File(root, "xt/series.tsv.tmp").exists(),
            )

            releaseSweep.complete(Unit)
            write.await()
            assertTrue("the catalog is written once the sweep is done", File(root, "xt/series.tsv").isFile)
            assertEquals(
                "en serie",
                cache.read(source, CatalogSection.SERIES, ::decode)!!.catalog.items.single(),
            )
        }
    }

    @Test
    fun `concurrent calls run a single sweep`() = runBlocking {
        withTimeout(10_000) {
            File(root, "gammal").mkdirs()
            File(root, "gammal/live.tsv")
                .writeText("#northstream\thttp://gammal.example:8080|någon\n")
            File(root, "gammal/live.stamp").writeText("1796494000000")

            var starts = 0
            val sweepStarted = CompletableDeferred<Unit>()
            val releaseSweep = CompletableDeferred<Unit>()
            val cache = CatalogCache(
                root = root,
                onSweepStart = {
                    starts++
                    sweepStarted.complete(Unit)
                    releaseSweep.await()
                },
            )

            val calls = List(4) { async(Dispatchers.Default) { cache.purgeLegacyFiles() } }
            sweepStarted.await()
            delay(200)
            assertEquals("only one sweep may run at a time", 1, starts)

            releaseSweep.complete(Unit)
            val removed = calls.map { it.await() }

            assertEquals("the sweep must still have run exactly once", 1, starts)
            assertEquals("the old catalog is removed once", 1, removed.sum())
            assertFalse(File(root, "gammal/live.tsv").exists())
        }
    }

    @Test
    fun `the cache works normally after the sweep`() = runBlocking {
        withTimeout(10_000) {
            seedCache()
            val cache = CatalogCache(root)
            assertEquals(0, cache.purgeLegacyFiles())

            val stored = cache.read(source, CatalogSection.LIVE, ::decode)
            assertNotNull("a catalog read works after the sweep", stored)
            assertEquals("xt_101", stored!!.catalog.items.single())
            assertTrue(
                "the download moment survives the sweep",
                (cache.lastFetchedAt(source) ?: 0L) > 0L,
            )

            cache.write(
                source = source,
                section = CatalogSection.MOVIES,
                catalog = Catalog(categories = emptyList(), items = listOf("film")),
                fetchedAtMillis = 42L,
                // A movie row has twelve fields; the checksum is verified on read as well.
                encode = { value -> listOf(value) + List(11) { "" } },
            )
            assertEquals("film", cache.read(source, CatalogSection.MOVIES, ::decode)!!.catalog.items.single())

            cache.expire(source)
            assertTrue(
                "expire still drops the download moment",
                cache.lastFetchedAt(source, CatalogSection.LIVE) == null,
            )
        }
    }

    private class FakeDelegate : ContentRepository {
        override suspend fun live(source: PlaylistSource): Playlist = Playlist(
            sourceId = source.id,
            categories = listOf(Category("Sport VIP", "Sport VIP")),
            channels = listOf(
                Channel(
                    id = "xt_101",
                    name = "Sportkanalen",
                    streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
                    groupTitle = "Sport VIP",
                    providerId = "101",
                    sourceId = "xt",
                ),
            ),
        )

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> =
            Catalog(categories = emptyList(), items = emptyList())

        override suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> =
            Catalog(categories = emptyList(), items = emptyList())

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
