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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * The 72 hour rule: a stored catalog is used until it is older than three days, a manual refresh
 * goes to the provider at once, and a failed download never empties a section.
 */
class CachedContentRepositoryTest {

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
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
            groupTitle = "4K STAND-UP",
            rating = "7.5",
        ),
        Movie(
            id = "vod_502",
            name = "Gangsterfilm",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/502.mp4",
            groupTitle = "4K MAFIA",
        ),
    )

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

    private val series = listOf(
        SeriesSummary(id = "series_900", providerId = "900", name = "Testserie", groupTitle = "Drama"),
    )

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

    @Before
    fun setUp() {
        root = Files.createTempDirectory("northstream-catalogs").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun repository(delegate: FakeDelegate) = CachedContentRepository(
        delegate = delegate,
        cache = CatalogCache(root),
        clock = { now },
    )

    private fun delegate() = FakeDelegate(channels = channels, movies = movies, series = series)

    @Test
    fun `a stored catalog is used instead of downloading it again`() = runBlocking {
        val first = delegate()
        repository(first).movies(source)
        assertEquals(1, first.movieCalls)

        // A later start within three days: the stored lines answer, the provider is not asked.
        now += 71 * hour
        val second = delegate()
        val stored = repository(second).movies(source)

        assertEquals(0, second.movieCalls)
        assertEquals(2, stored.items.size)
        assertEquals("Standupkväll", stored.items.first().name)
        assertEquals("7.5", stored.items.first().rating)
        assertEquals("4K STAND-UP", stored.items.first().groupTitle)
        assertEquals(listOf("4K STAND-UP", "4K MAFIA"), stored.categories.map { it.name })
    }

    @Test
    fun `live channels and series are stored with the fields the UI uses`() = runBlocking {
        repository(delegate()).live(source)
        repository(delegate()).series(source)

        val storedChannels = repository(delegate()).live(source).channels
        assertEquals(1, storedChannels.size)
        assertEquals("xt_101", storedChannels.first().id)
        assertEquals("101", storedChannels.first().providerId)
        assertEquals(7, storedChannels.first().number)
        assertTrue(storedChannels.first().streamUrl.endsWith("/101.m3u8"))

        val storedSeries = repository(delegate()).series(source).items
        assertEquals("series_900", storedSeries.first().id)
        assertEquals("900", storedSeries.first().providerId)
        assertEquals("Drama", storedSeries.first().groupTitle)
    }

    @Test
    fun `a catalog older than 72 hours is downloaded again`() = runBlocking {
        repository(delegate()).movies(source)

        now += 73 * hour
        val second = delegate()
        val refreshed = repository(second).movies(source)

        assertEquals(1, second.movieCalls)
        assertEquals(2, refreshed.items.size)
    }

    @Test
    fun `the chosen interval decides when the stored catalog is stale`() = runBlocking {
        val first = delegate()
        val everyDay = CachedContentRepository(
            delegate = first,
            cache = CatalogCache(root),
            maxAgeMillis = { 24 * hour },
            clock = { now },
        )
        everyDay.movies(source)
        assertFalse("a fresh copy must not be stale", everyDay.isStale(source))

        now += 25 * hour
        assertTrue("older than the chosen 24 hours must be stale", everyDay.isStale(source))

        val second = delegate()
        CachedContentRepository(
            delegate = second,
            cache = CatalogCache(root),
            maxAgeMillis = { 24 * hour },
            clock = { now },
        ).movies(source)
        assertEquals(1, second.movieCalls)
    }

    @Test
    fun `a failed download falls back to the stored catalog`() = runBlocking {
        repository(delegate()).movies(source)

        now += 96 * hour
        val failing = delegate().apply { failure = IOException("Servern svarade HTTP 500") }

        val fallback = repository(failing).movies(source)

        assertEquals(1, failing.movieCalls)
        assertEquals(listOf("vod_501", "vod_502"), fallback.items.map { it.id })
    }

    @Test
    fun `a failed first download reports the error`() = runBlocking {
        val failing = delegate().apply { failure = IOException("Servern svarade HTTP 500") }

        try {
            repository(failing).movies(source)
            fail("the error should reach the done screen")
        } catch (expected: IOException) {
            assertEquals("Servern svarade HTTP 500", expected.message)
        }
        assertNull(repository(delegate()).lastFetchedAt(source))
    }

    @Test
    fun `hämta nu downloads everything again even though the copy is fresh`() = runBlocking {
        val first = delegate()
        val repository = repository(first)
        repository.movies(source)
        repository.live(source)
        repository.series(source)
        assertEquals(1, first.movieCalls)

        repository.expire(source)
        repository.movies(source)
        repository.live(source)
        repository.series(source)

        assertEquals(2, first.movieCalls)
        assertEquals(2, first.liveCalls)
        assertEquals(2, first.seriesCalls)
    }

    @Test
    fun `the download moment is the oldest of the three catalogs`() = runBlocking {
        val repository = repository(delegate())
        assertNull(repository.lastFetchedAt(source))

        repository.live(source)
        assertEquals(now, repository.lastFetchedAt(source))

        now += 2 * hour
        repository.series(source)
        assertEquals(now - 2 * hour, repository.lastFetchedAt(source))
    }

    @Test
    fun `titles with tabs line breaks and backslashes survive the round trip`() = runBlocking {
        val odd = delegate().apply {
            movies = listOf(
                Movie(
                    id = "vod_777",
                    name = "Tab\there\nBreak \\ back",
                    streamUrl = "http://panel.example:8080/movie/u/p/777.mp4",
                    groupTitle = "A\tB",
                ),
            )
        }
        repository(odd).movies(source)

        val stored = repository(delegate()).movies(source)
        assertEquals("Tab\there\nBreak \\ back", stored.items.first().name)
        assertEquals("A\tB", stored.items.first().groupTitle)
    }

    @Test
    fun `a catalog stored for another account is not served`() = runBlocking {
        repository(delegate()).movies(source)

        val otherAccount = delegate()
        val other = source.copy(username = "someone-else")
        val result = repository(otherAccount).movies(other)

        assertEquals(1, otherAccount.movieCalls)
        assertEquals(2, result.items.size)
    }

    @Test
    fun `an empty catalogue is not stored so the next start tries again`() = runBlocking {
        val empty = delegate().apply { movies = emptyList() }
        repository(empty).movies(source)
        assertNull(repository(empty).lastFetchedAt(source))

        val second = delegate()
        repository(second).movies(source)
        assertEquals(1, second.movieCalls)
    }
}
