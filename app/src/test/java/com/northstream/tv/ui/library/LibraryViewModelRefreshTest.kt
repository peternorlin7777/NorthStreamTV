package com.northstream.tv.ui.library

import com.northstream.tv.data.CatalogMaintenance
import com.northstream.tv.data.ContentRepository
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
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The single-flight refresh of Live-TV, Filmer and Serier.
 *
 * One manual refresh, one interval change and one double press may never start two catalog
 * downloads. The lock must also come back after a failure, a cancellation and a profile switch.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelRefreshTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private lateinit var dispatcher: TestDispatcher

    @Before
    fun setUp() {
        dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a double press starts one refresh and holds the lock until every section ends`() {
        val repository = FakeRefreshRepository().apply { blockMovies = true }
        val model = LibraryViewModel(source, repository)

        model.refreshCatalogs()
        model.refreshCatalogs()

        assertEquals("one movie download", 1, repository.movieCalls)
        assertTrue("the refresh is still running", model.catalogsLoading.value)

        repository.movieGate.complete(Unit)
        dispatcher.scheduler.advanceUntilIdle()

        assertFalse("the lock is released when the last section ends", model.catalogsLoading.value)
        assertTrue(model.live.value is Loadable.Ready)
        assertTrue(model.movies.value is Loadable.Ready)
        assertTrue(model.series.value is Loadable.Ready)
    }

    @Test
    fun `an interval change cannot start a second refresh`() {
        val repository = FakeRefreshRepository().apply { blockMovies = true }
        val model = LibraryViewModel(source, repository)

        model.refreshCatalogs()
        model.refreshCatalogsIfStale()
        dispatcher.scheduler.runCurrent()

        assertEquals("the running refresh wins", 1, repository.movieCalls)

        repository.movieGate.complete(Unit)
        dispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun `a failed refresh releases the lock`() {
        val repository = FakeRefreshRepository().apply { movieFailure = IOException("nope") }
        val model = LibraryViewModel(source, repository)

        model.refreshCatalogs()
        dispatcher.scheduler.advanceUntilIdle()

        assertFalse("a failure must not leave the lock behind", model.catalogsLoading.value)
        assertTrue(model.movies.value is Loadable.Failed)

        model.refreshCatalogs()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("the next refresh reaches the provider", 2, repository.movieCalls)
    }

    @Test
    fun `a cancelled refresh releases the lock`() {
        val repository = FakeRefreshRepository().apply {
            movieFailure = CancellationException("left the screen")
        }
        val model = LibraryViewModel(source, repository)

        model.refreshCatalogs()
        dispatcher.scheduler.advanceUntilIdle()

        assertFalse("a cancellation must not leave the lock behind", model.catalogsLoading.value)

        model.refreshCatalogs()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("a later refresh still starts", 2, repository.movieCalls)
    }

    @Test
    fun `two profiles do not share the refresh lock`() {
        val first = FakeRefreshRepository().apply { blockMovies = true }
        val second = FakeRefreshRepository()
        val firstModel = LibraryViewModel(source, first)
        val secondModel = LibraryViewModel(
            source.copy(id = "xt2", username = "other-account"),
            second,
        )

        firstModel.refreshCatalogs()
        secondModel.refreshCatalogs()
        dispatcher.scheduler.runCurrent()

        assertEquals("the first profile downloads its movies", 1, first.movieCalls)
        assertEquals("the second profile is not blocked", 1, second.movieCalls)
        assertTrue("the first profile still runs", firstModel.catalogsLoading.value)
        assertFalse("the second profile is done", secondModel.catalogsLoading.value)

        first.movieGate.complete(Unit)
        dispatcher.scheduler.advanceUntilIdle()
    }

    private class FakeRefreshRepository : ContentRepository, CatalogMaintenance {
        var liveCalls = 0
        var movieCalls = 0
        var seriesCalls = 0
        var accountCalls = 0

        var blockMovies = false
        var movieFailure: Throwable? = null
        val movieGate = CompletableDeferred<Unit>()

        override suspend fun live(source: PlaylistSource): Playlist {
            liveCalls++
            return Playlist(sourceId = source.id, categories = emptyList(), channels = emptyList())
        }

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> {
            movieCalls++
            if (blockMovies) movieGate.await()
            movieFailure?.let { throw it }
            return Catalog(
                categories = emptyList(),
                items = listOf(Movie(id = "vod_1", name = "Film", providerId = "1")),
            )
        }

        override suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> {
            seriesCalls++
            return Catalog(emptyList(), emptyList())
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

        override suspend fun account(source: PlaylistSource): XtreamAccount {
            accountCalls++
            return XtreamAccount(username = "testuser", status = "Active", isActive = true)
        }

        override suspend fun lastFetchedAt(source: PlaylistSource): Long? = null

        override suspend fun expire(source: PlaylistSource) = Unit

        override suspend fun isStale(source: PlaylistSource): Boolean = true
    }
}
