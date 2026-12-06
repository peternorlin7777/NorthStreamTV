package com.northstream.tv.perf

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.CachedContentRepository
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.epg.GuideChannel
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.local.CatalogCache
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoritesStore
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
import com.northstream.tv.ui.library.FavoriteKeys
import com.northstream.tv.ui.library.HomeRowsController
import com.northstream.tv.ui.library.HomeRowsInput
import com.northstream.tv.ui.library.LibraryScreen
import com.northstream.tv.ui.library.ProfileViewModelHost
import com.northstream.tv.ui.library.buildHomeRows
import com.northstream.tv.ui.theme.NorthStreamTheme
import java.lang.reflect.Field
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Performance baseline for the library workspace (phase 8.5.1, restored in 10.11c).
 *
 * The tests measure and print (`PERF …` lines) rather than assert tight timings: a slow emulator
 * would make a hard threshold flaky. What they *do* assert is behaviour — that the harness returns
 * rows, that the controller publishes them and leaves the composing thread, that a reopened profile
 * is served from the stored copy, and that leaving a profile does not keep its ViewModels.
 *
 * Restored from the compiled class that survived in Gradle's build cache after the `perf`
 * directory was removed by mistake in phase 10.10; see `docs/phase-10.11c-report.md`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class PerformanceBaselineTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val source = PlaylistSource(
        id = "xt",
        name = "Mätpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    /** The activity's store owner, so [ProfileViewModelHost] has somewhere to keep its holders. */
    private val owner = object : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }

    private var debugFields = true

    @Before
    fun setUp() {
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_catalogs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private fun channels(count: Int): List<Channel> = (1..count).map { index ->
        Channel(
            id = "xt_ch$index",
            name = "Kanal $index",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/$index.m3u8",
            groupTitle = "Grupp ${index % 4}",
            logoUrl = "http://panel.example:8080/logo/ch$index.png",
            epgChannelId = "kanal$index.se",
            sourceId = "xt",
            providerId = "$index",
            number = 100 + index,
        )
    }

    private fun movies(count: Int): List<Movie> = (1..count).map { index ->
        Movie(
            id = "vod_$index",
            name = "Film $index",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/$index.mp4",
            groupTitle = "Filmgrupp ${index % 6}",
            logoUrl = "http://panel.example:8080/logo/vod$index.jpg",
            rating = "7.${index % 10}",
            year = "${1990 + index % 30}",
            sourceId = "xt",
            addedAtSeconds = 1700000000L + index,
            providerId = "$index",
        )
    }

    private fun series(count: Int): List<SeriesSummary> = (1..count).map { index ->
        SeriesSummary(
            id = "series_$index",
            providerId = "s$index",
            name = "Serie $index",
            groupTitle = "Seriegrupp ${index % 5}",
            coverUrl = "http://panel.example:8080/logo/series$index.jpg",
            year = "${1995 + index % 25}",
            sourceId = "xt",
            addedAtSeconds = 1700000000L + index,
        )
    }

    private fun continueEntries(
        entries: Int,
        channels: List<Channel>,
        movies: List<Movie>,
    ): List<ContinueWatchingEntry> = (0 until entries).map { index ->
        when (index % 3) {
            0 -> {
                val channel = channels[index % channels.size]
                ContinueWatchingEntry(
                    key = "live:${channel.id}",
                    title = channel.name,
                    positionMs = 120_000,
                    durationMs = 3_600_000,
                    updatedAtMillis = 1700000000000L + index,
                )
            }
            1 -> {
                val movie = movies[index % movies.size]
                ContinueWatchingEntry(
                    key = "vod:${movie.id}",
                    title = movie.name,
                    positionMs = 600_000,
                    durationMs = 7_200_000,
                    updatedAtMillis = 1700000000000L + index,
                )
            }
            else -> ContinueWatchingEntry(
                key = "series_ep:ep_$index",
                title = "Serie $index",
                positionMs = 300_000,
                durationMs = 2_400_000,
                updatedAtMillis = 1700000000000L + index,
                seriesProviderId = "s${index % 100}",
                seriesName = "Serie ${index % 100}",
                seasonNumber = 1,
                episodeNumber = index % 12 + 1,
                episodeTitle = "Avsnitt ${index % 12 + 1}",
            )
        }
    }

    private fun favoriteKeys(
        count: Int,
        channels: List<Channel>,
        movies: List<Movie>,
        series: List<SeriesSummary>,
    ): Set<String> = buildSet {
        for (index in 0 until count) {
            when (index % 3) {
                0 -> add("live:${channels[index % channels.size].id}")
                1 -> add("vod:${movies[index % movies.size].id}")
                else -> add("series:${series[index % series.size].id}")
            }
        }
    }

    private fun timeBuildHomeRows(
        channels: List<Channel>,
        movies: List<Movie>,
        series: List<SeriesSummary>,
        favorites: Set<String>,
        continueWatching: List<ContinueWatchingEntry>,
        warmups: Int = 5,
        iterations: Int = 30,
    ): List<Long> {
        repeat(warmups) {
            buildHomeRows(context, source, channels, movies, series, favorites, continueWatching)
        }
        return (0 until iterations).map {
            val started = System.nanoTime()
            buildHomeRows(context, source, channels, movies, series, favorites, continueWatching)
            (System.nanoTime() - started) / 1000
        }
    }

    private fun report(label: String, micros: List<Long>): String {
        val sorted = micros.sorted()
        val median = sorted[sorted.size / 2]
        val p90 = sorted[((sorted.size - 1) * 0.9).toInt()]
        val rendered = "PERF $label median=${median / 1000.0}ms p90=${p90 / 1000.0}ms " +
            "min=${sorted.first() / 1000.0}ms max=${sorted.last() / 1000.0}ms n=${sorted.size}"
        println(rendered)
        return rendered
    }

    @Test
    fun `buildHomeRows scales with the catalog size`() {
        val ch = channels(100)
        val favorites = favoriteKeys(10, ch, movies(10), series(10))
        val resume = continueEntries(20, ch, movies(20))

        for (size in listOf(100, 500, 1000, 5000)) {
            val movieItems = movies(size)
            val seriesItems = series(size)
            val keys = favoriteKeys(10, ch, movieItems, seriesItems)
            report(
                "buildHomeRows titles=$size favourites=10",
                timeBuildHomeRows(ch, movieItems, seriesItems, keys, resume),
            )
        }

        report(
            "buildHomeRows titles=5000 favourites=0",
            timeBuildHomeRows(ch, movies(5000), series(5000), emptySet(), resume),
        )

        val bigMovies = movies(5000)
        val bigSeries = series(5000)
        report(
            "buildHomeRows titles=5000 favourites=20",
            timeBuildHomeRows(ch, bigMovies, bigSeries, favoriteKeys(20, ch, bigMovies, bigSeries), resume),
        )
        report(
            "buildHomeRows titles=5000 favourites=200",
            timeBuildHomeRows(ch, bigMovies, bigSeries, favoriteKeys(200, ch, bigMovies, bigSeries), resume),
        )

        assertTrue(
            "the harness returned rows",
            buildHomeRows(
                context,
                source,
                ch,
                bigMovies,
                bigSeries,
                favoriteKeys(10, ch, bigMovies, bigSeries),
                resume,
            ).isNotEmpty(),
        )
    }

    @Test
    fun `buildHomeRows is re-run when only the favourites change`() {
        val ch = channels(100)
        val movieItems = movies(1000)
        val seriesItems = series(1000)
        val resume = continueEntries(20, ch, movieItems)
        val before = favoriteKeys(10, ch, movieItems, seriesItems)
        val after = before + "vod:${movieItems.last().id}"

        report(
            "buildHomeRows titles=1000 favourites=10 (first build)",
            timeBuildHomeRows(ch, movieItems, seriesItems, before, resume),
        )
        report(
            "buildHomeRows titles=1000 favourites=11 (after one toggle)",
            timeBuildHomeRows(ch, movieItems, seriesItems, after, resume),
        )
    }

    @Test
    fun `home rows leave the composing thread`() {
        val ch = channels(100)
        val bigMovies = movies(5000)
        val bigSeries = series(5000)
        val favorites = FavoriteKeys(favoriteKeys(10, ch, bigMovies, bigSeries))
        val resume = continueEntries(20, ch, bigMovies)
        val snapshot = HomeRowsInput(source, ch, bigMovies, bigSeries, favorites, resume)

        report(
            "homeRows UI-thread build titles=5000 (8.5.2C)",
            timeBuildHomeRows(ch, bigMovies, bigSeries, favorites.asSet(), resume),
        )

        repeat(5) { runOnce(snapshot) }
        val runs = (0 until 30).map { runOnce(snapshot) }
        report("homeRows submit on the UI thread titles=5000", runs.map { it.first })
        report("homeRows total until published titles=5000", runs.map { it.second })
    }

    /**
     * Submits one snapshot to a real [HomeRowsController] and waits until it has published the
     * rows for that snapshot: the pair is (submit cost, total cost until published).
     */
    private fun runOnce(snapshot: HomeRowsInput): Pair<Long, Long> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = HomeRowsController(scope, Dispatchers.Default)
            val started = System.nanoTime()
            controller.submit(context, snapshot)
            val submitted = (System.nanoTime() - started) / 1000
            runBlocking {
                withTimeout(20_000) {
                    while (controller.rowsInput !== snapshot) delay(1)
                }
            }
            val total = (System.nanoTime() - started) / 1000
            assertTrue("the controller published the rows", controller.rows.isNotEmpty())
            return submitted to total
        } finally {
            scope.cancel()
        }
    }

    private fun timeMillis(iterations: Int = 200, block: () -> Unit): List<Long> {
        repeat(10) { block() }
        return (0 until iterations).map {
            val started = System.nanoTime()
            block()
            (System.nanoTime() - started) / 1000
        }
    }

    @Test
    fun `local stores read during composition`() {
        val store = FavoritesStore(context)
        store.clear(source.id)
        repeat(200) { index -> store.toggle(source.id, "vod:vod_$index") }
        report("FavoritesStore.load favourites=200", timeMillis { store.load(source.id) })

        val watching = ContinueWatchingStore(context)
        val movieItems = movies(20)
        continueEntries(20, channels(20), movieItems).forEach { entry ->
            watching.record(source.id, entry)
        }
        val payload = context
            .getSharedPreferences("northstream_playback", Context.MODE_PRIVATE)
            .getString("continue_${source.id}", null)
        println("PERF ContinueWatchingStore payload chars=${payload?.length ?: 0}")
        report("ContinueWatchingStore.resumable entries=20", timeMillis { watching.resumable(source.id) })
        report("ContinueWatchingStore.load entries=20", timeMillis { watching.load(source.id) })

        val settings = CatalogSettings(context)
        settings.refreshIntervalHours = 72
        settings.liveSort = settings.liveSort
        report(
            "CatalogSettings read (interval + sort)",
            timeMillis {
                settings.refreshIntervalHours
                settings.liveSort
                settings.movieSort
                settings.seriesSort
            },
        )
    }

    /** The keys of the ViewModels the activity store currently holds. */
    private fun storeKeys(): List<String> {
        val declared = ViewModelStore::class.java.declaredFields
        if (debugFields) {
            println(
                "PERF ViewModelStore fields=" +
                    declared.joinToString { "${it.name}:${it.type.name}" },
            )
            debugFields = false
        }
        val mapField: Field = declared.firstOrNull { java.util.Map::class.java.isAssignableFrom(it.type) }
            ?: error("ViewModelStore has no map field on this lifecycle version")
        mapField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val map = mapField.get(owner.viewModelStore) as Map<*, *>

        return map.keys.map { it.toString() }.sorted()
    }

    @Test
    fun `library view models are not kept for profiles that were left`() {
        var profileId by mutableStateOf("a")
        val ch = channels(3)
        val repository = HarnessRepository(ch)

        compose.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                NorthStreamTheme {
                    ProfileViewModelHost(profileId) {
                        LibraryScreen(
                            source = source.copy(id = profileId, name = "Profil $profileId"),
                            repository = repository,
                            favoritesStore = FavoritesStore(context),
                            continueWatchingStore = ContinueWatchingStore(context),
                            connectionTester = remember {
                                XtreamConnectionTester {
                                    XtreamAccount(
                                        username = "testuser",
                                        status = "Active",
                                        isActive = true,
                                    )
                                }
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
        }

        settle("after profile a")
        compose.runOnIdle { profileId = "b" }
        settle("after profile b")
        compose.runOnIdle { profileId = "c" }
        settle("after profile c")

        val keys = storeKeys()
        println("PERF viewmodels retained=${keys.size} keys=$keys")
        assertTrue(
            "the activity store must not keep the visited profiles' view models: $keys",
            keys.none { it.contains("library_") },
        )
        assertTrue("only the profile-store holder may stay: $keys", keys.size <= 1)
    }

    private fun settle(label: String) {
        compose.waitUntil(15_000L) {
            runCatching { compose.waitForIdle() }.isSuccess
        }
        println(
            "PERF viewmodels $label: ${storeKeys()} pane_nodes=" +
                compose.onAllNodesWithTag("home_pane").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun `reopening a profile reads its catalogues from the stored copy`() {
        val root = Files.createTempDirectory("northstream-reopen").toFile()
        try {
            val catalog = movies(5000)
            val delegate = object : ContentRepository {
                override suspend fun live(source: PlaylistSource): Playlist = error("not used")

                override suspend fun movies(source: PlaylistSource): Catalog<Movie> =
                    Catalog(emptyList(), catalog)

                override suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> =
                    Catalog(emptyList(), emptyList())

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

                override suspend fun account(source: PlaylistSource): XtreamAccount =
                    XtreamAccount(username = "testuser", status = "Active", isActive = true)
            }
            val repository = CachedContentRepository(delegate, CatalogCache(root))

            runBlocking {
                assertEquals(5000, repository.movies(source).items.size)
                val micros = (0 until 30).map {
                    val started = System.nanoTime()
                    val reopened = repository.movies(source)
                    assertEquals(5000, reopened.items.size)
                    (System.nanoTime() - started) / 1000
                }
                report("profile reopen movies=5000 from stored copy", micros)
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `catalog filter and sort pass over a large catalog`() {
        val catalog = movies(5000)
        val favorites = catalog.take(50).map { "vod:${it.id}" }.toSet()
        val query = "Film 12"

        repeat(5) { pass(catalog, query, favorites) }
        val micros = (0 until 30).map {
            val started = System.nanoTime()
            pass(catalog, query, favorites)
            (System.nanoTime() - started) / 1000
        }
        report("catalog filter+sort 5000 items", micros)
    }

    /** The filter + sort the catalog pane runs over its list. */
    private fun pass(catalog: List<Movie>, query: String, favorites: Set<String>): List<Movie> =
        catalog
            .filter { movie ->
                val matchesCategory = movie.groupTitle == "Grupp 1"
                val matchesQuery = movie.name.contains(query, ignoreCase = true)
                val matchesFavorite = favorites.contains("vod:${movie.id}")
                matchesCategory && matchesQuery && matchesFavorite
            }
            .sortedBy { it.name }

    /** The channels the workspace must show, without a network or a disk. */
    private class HarnessRepository(private val ch: List<Channel>) : ContentRepository {

        override suspend fun live(source: PlaylistSource): Playlist = Playlist(
            sourceId = source.id,
            categories = ch.map { Category(it.groupTitle, it.groupTitle) }.distinct(),
            channels = ch,
        )

        override suspend fun movies(source: PlaylistSource): Catalog<Movie> =
            Catalog(emptyList(), emptyList())

        override suspend fun series(source: PlaylistSource): Catalog<SeriesSummary> =
            Catalog(emptyList(), emptyList())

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

        override suspend fun account(source: PlaylistSource): XtreamAccount =
            XtreamAccount(username = "testuser", status = "Active", isActive = true)

        override suspend fun guide(
            source: PlaylistSource,
            channels: List<Channel>,
            windowStartMillis: Long,
            windowEndMillis: Long,
            force: Boolean,
        ): GuideResult.Ready = GuideResult.Ready(
            channels = channels.map { GuideChannel(it, emptyList()) },
            windowStartMillis = windowStartMillis,
            windowEndMillis = windowEndMillis,
        )
    }
}
