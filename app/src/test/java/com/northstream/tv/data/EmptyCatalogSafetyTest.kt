package com.northstream.tv.data

import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.local.CatalogCache
import com.northstream.tv.data.local.CatalogSection
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.data.xtream.XtreamException
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * The rule for an empty or failed Live-TV/Serier answer.
 *
 * A blank body, an HTTP error, a timeout, a cancellation, invalid JSON and a memory failure are
 * all failures: they may never replace a working stored catalog and may never create an empty
 * one. A real `[]` is a legitimate empty answer, but it is still never installed: a stored copy
 * answers instead and keeps its download moment, and with nothing stored the empty answer is
 * shown without a file, so the next load asks the provider again.
 */
class EmptyCatalogSafetyTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val hour = 60L * 60L * 1000L
    private var now = 1_700_000_000_000L

    private lateinit var root: File

    private val channels = listOf(
        Channel(
            id = "xt_101",
            name = "Sportkanalen",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
            groupTitle = "Sport",
            providerId = "101",
            number = 7,
            sourceId = "xt",
        ),
    )

    private val series = listOf(
        SeriesSummary(id = "series_900", providerId = "900", name = "Testserie", groupTitle = "Drama"),
    )

    @Before
    fun setUp() {
        root = Files.createTempDirectory("northstream-empty").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    // -------------------------------------------------------------- blank and bad answers

    @Test
    fun `blank and bad live answers fail and leave the stored catalog byte for byte`() = runBlocking {
        assertFailuresKeepStored(Kind.LIVE)
    }

    @Test
    fun `blank and bad series answers fail and leave the stored catalog byte for byte`() = runBlocking {
        assertFailuresKeepStored(Kind.SERIES)
    }

    private suspend fun assertFailuresKeepStored(kind: Kind) {
        seed(kind)
        val stored = cacheFile(kind).readBytes()
        val stamp = stampFile(kind).readText()
        now += 96 * hour

        val failures = listOf(
            "HTTP 500" to IOException("Servern svarade HTTP 500"),
            "timeout" to SocketTimeoutException("timeout"),
            "invalid JSON" to XtreamException(
                UserMessage(
                    R.string.error_parse_payload,
                    listOf(UserMessage(whatRes(kind))),
                ),
            ),
            "blank body" to emptyAnswer(kind),
        )
        failures.forEach { (label, error) ->
            val failing = delegate().apply { failure = error }
            val result = shown(kind, failing)

            assertEquals("$label: the old catalog must answer", oldIds(kind), result.ids)
            if (kind == Kind.SERIES) {
                assertEquals("$label: a saved answer says so", true, result.servedFromCache)
            }
            assertCacheUntouched(kind, stored, stamp, label)
            assertEquals("$label: the provider was asked", 1, failing.calls(kind))
        }

        // A cancellation must reach the caller, not turn into an old or empty catalog.
        val cancelled = delegate().apply { failure = CancellationException("left the screen") }
        try {
            shown(kind, cancelled)
            fail("a cancellation must reach the caller")
        } catch (expected: CancellationException) {
            // Expected.
        }
        assertCacheUntouched(kind, stored, stamp, "cancellation")

        // A real memory failure is never a catalog either: nothing is written or removed.
        val broken = delegate().apply { memoryFailure = true }
        try {
            shown(kind, broken)
            fail("a memory failure must reach the caller")
        } catch (expected: OutOfMemoryError) {
            // Expected.
        }
        assertCacheUntouched(kind, stored, stamp, "out of memory")
    }

    // -------------------------------------------------------------- legitimate empty answer

    @Test
    fun `a legitimate empty live answer keeps the old catalog and its stamp`() = runBlocking {
        assertEmptyAnswerKeepsStored(Kind.LIVE)
    }

    @Test
    fun `a legitimate empty series answer keeps the old catalog and its stamp`() = runBlocking {
        assertEmptyAnswerKeepsStored(Kind.SERIES)
    }

    private suspend fun assertEmptyAnswerKeepsStored(kind: Kind) {
        seed(kind)
        val stored = cacheFile(kind).readBytes()
        val stamp = stampFile(kind).readText()
        val fetchedBefore = repository(delegate()).lastFetchedAt(source)
        now += 96 * hour

        val empty = delegate().apply { clear(kind) }
        val result = shown(kind, empty)

        assertEquals("a real empty answer must not hide the stored catalog", oldIds(kind), result.ids)
        if (kind == Kind.SERIES) {
            assertEquals("the viewer is told it is the saved catalog", true, result.servedFromCache)
        }
        assertCacheUntouched(kind, stored, stamp, "empty answer")
        assertEquals(
            "the download moment is unchanged",
            fetchedBefore,
            repository(delegate()).lastFetchedAt(source),
        )

        // The stored copy is still stale, so the next load asks the provider again.
        val next = delegate().apply { clear(kind) }
        shown(kind, next)
        assertEquals("the next load must try the provider again", 1, next.calls(kind))
    }

    @Test
    fun `a legitimate empty live answer reports the saved catalog`() = runBlocking {
        seed(Kind.LIVE)
        now += 96 * hour

        val empty = delegate().apply { clear(Kind.LIVE) }
        val playlist = repository(empty).live(source)

        assertEquals(
            "the stored channels answer a real empty answer",
            oldIds(Kind.LIVE),
            playlist.channels.map { it.id },
        )
        assertTrue(
            "Live must tell the UI that the answer is the saved catalog",
            playlist.servedFromCache,
        )
    }

    @Test
    fun `a legitimate empty live answer with nothing stored is shown but not saved`() = runBlocking {
        assertEmptyFirstLoadIsNotSaved(Kind.LIVE)
    }

    @Test
    fun `a legitimate empty series answer with nothing stored is shown but not saved`() = runBlocking {
        assertEmptyFirstLoadIsNotSaved(Kind.SERIES)
    }

    private suspend fun assertEmptyFirstLoadIsNotSaved(kind: Kind) {
        val empty = delegate().apply { clear(kind) }
        val result = shown(kind, empty)

        assertTrue("an empty catalog is still a valid answer", result.ids.isEmpty())
        assertFalse("an empty catalog is never installed", cacheFile(kind).exists())
        assertFalse("an empty catalog gets no download moment", stampFile(kind).exists())
        assertNull("nothing is reported as downloaded", repository(delegate()).lastFetchedAt(source))

        val next = delegate().apply { clear(kind) }
        shown(kind, next)
        assertEquals("the next load must try the provider again", 1, next.calls(kind))
    }

    // -------------------------------------------------------------- fixtures

    private enum class Kind { LIVE, SERIES }

    private data class Shown(val ids: List<String>, val servedFromCache: Boolean?)

    private fun section(kind: Kind) = when (kind) {
        Kind.LIVE -> CatalogSection.LIVE
        Kind.SERIES -> CatalogSection.SERIES
    }

    private fun whatRes(kind: Kind) = when (kind) {
        Kind.LIVE -> R.string.data_live_channels
        Kind.SERIES -> R.string.data_series
    }

    private fun oldIds(kind: Kind) = when (kind) {
        Kind.LIVE -> listOf("xt_101")
        Kind.SERIES -> listOf("series_900")
    }

    private fun cacheFile(kind: Kind) = File(root, "xt/${section(kind).file}.tsv")

    private fun stampFile(kind: Kind) = File(root, "xt/${section(kind).file}.stamp")

    private fun repository(delegate: FakeDelegate) = CachedContentRepository(
        delegate = delegate,
        cache = CatalogCache(root),
        clock = { now },
    )

    private fun delegate() = FakeDelegate(channels = channels, series = series)

    private suspend fun seed(kind: Kind) {
        when (kind) {
            Kind.LIVE -> repository(delegate()).live(source)
            Kind.SERIES -> repository(delegate()).series(source)
        }
    }

    private suspend fun shown(kind: Kind, delegate: FakeDelegate): Shown = when (kind) {
        Kind.LIVE -> Shown(repository(delegate).live(source).channels.map { it.id }, null)
        Kind.SERIES -> repository(delegate).series(source).let { catalog ->
            Shown(catalog.items.map { it.id }, catalog.servedFromCache)
        }
    }

    private fun FakeDelegate.calls(kind: Kind) = when (kind) {
        Kind.LIVE -> liveCalls
        Kind.SERIES -> seriesCalls
    }

    /** The failure a blank HTTP 200 body becomes in the Xtream client. */
    private fun emptyAnswer(kind: Kind) = XtreamException(
        UserMessage(R.string.error_empty_response_for, listOf(UserMessage(whatRes(kind)))),
    )

    private fun assertCacheUntouched(kind: Kind, bytes: ByteArray, stamp: String, label: String) {
        assertTrue("$label: the stored catalog must still exist", cacheFile(kind).isFile)
        assertArrayEquals(
            "$label: the stored catalog must not change",
            bytes,
            cacheFile(kind).readBytes(),
        )
        assertTrue("$label: the download moment must still exist", stampFile(kind).isFile)
        assertEquals("$label: the download moment must not change", stamp, stampFile(kind).readText())
    }

    private class FakeDelegate(
        var channels: List<Channel>,
        var series: List<SeriesSummary>,
    ) : ContentRepository {
        var liveCalls = 0
        var seriesCalls = 0
        var failure: Exception? = null
        var memoryFailure = false

        fun clear(kind: Kind) {
            when (kind) {
                Kind.LIVE -> channels = emptyList()
                Kind.SERIES -> series = emptyList()
            }
        }

        private fun fail() {
            if (memoryFailure) throw OutOfMemoryError("synthetic")
            failure?.let { throw it }
        }

        override suspend fun live(source: PlaylistSource): Playlist {
            liveCalls++
            fail()
            return Playlist(sourceId = source.id, categories = emptyList(), channels = channels)
        }

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> {
            fail()
            return Catalog(categories = emptyList(), items = emptyList())
        }

        override suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> {
            seriesCalls++
            fail()
            return Catalog(categories = emptyList(), items = series)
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
