package com.northstream.tv.data

import com.northstream.tv.data.local.CatalogCache
import com.northstream.tv.data.local.CatalogSection
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.StreamKind
import java.io.File
import java.io.Writer
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The cache owns the write lock, not the ViewModel.
 *
 * Two writers for the same profile and section must run one after the other. Writers for another
 * section or another profile must not wait. A cancelled writer must release the lock for the next
 * one. These tests call the cache directly so a ViewModel lifecycle cannot hide the lock.
 */
class CatalogWriteLockTest {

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

    @Before
    fun setUp() {
        root = Files.createTempDirectory("northstream-cache-lock").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun `two writers to the same source and section run one after the other`() = runBlocking {
        val cache = CatalogCache(root)
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()

        val first = launch(Dispatchers.IO) {
            writeMovie(
                cache = cache,
                source = source,
                onStart = { firstStarted.complete(Unit) },
                waitFor = releaseFirst,
            )
        }
        firstStarted.await()
        val second = launch(Dispatchers.IO) {
            writeMovie(
                cache = cache,
                source = source,
                onStart = { secondStarted.complete(Unit) },
            )
        }

        assertNull(
            "the second writer must wait for the cache lock",
            withTimeoutOrNull(1_000) { secondStarted.await() },
        )
        releaseFirst.complete(Unit)
        first.join()
        second.join()
        assertTrue("the second writer runs after the first", secondStarted.isCompleted)
    }

    @Test
    fun `a write to another section does not wait for a movie write`() = runBlocking {
        val cache = CatalogCache(root)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        val movie = launch(Dispatchers.IO) {
            writeMovie(
                cache = cache,
                source = source,
                onStart = { started.complete(Unit) },
                waitFor = release,
            )
        }
        started.await()

        withTimeout(2_000) {
            cache.write(
                source = source,
                section = CatalogSection.LIVE,
                catalog = Catalog(categories = emptyList(), items = listOf("live")),
                fetchedAtMillis = now,
                encode = { listOf("x") },
            )
        }

        release.complete(Unit)
        movie.join()
    }

    @Test
    fun `a write to another profile does not wait for the first profile`() = runBlocking {
        val cache = CatalogCache(root)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        val first = launch(Dispatchers.IO) {
            writeMovie(
                cache = cache,
                source = source,
                onStart = { started.complete(Unit) },
                waitFor = release,
            )
        }
        started.await()

        withTimeout(2_000) {
            writeMovie(cache = cache, source = source.copy(id = "xt2"))
        }

        release.complete(Unit)
        first.join()
    }

    @Test
    fun `a cancelled writer releases the lock for the next writer`() = runBlocking {
        val cache = CatalogCache(root)
        val started = CompletableDeferred<Unit>()

        val first = launch(Dispatchers.IO) {
            cache.writeMovieStream(
                source = source,
                categories = categories,
                fetchedAtMillis = now,
                writeRow = writeRow,
            ) {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        started.await()
        first.cancelAndJoin()

        withTimeout(2_000) {
            writeMovie(cache = cache, source = source)
        }

        assertTrue("the next writer installed its file", File(root, "xt/movies.tsv").isFile)
        assertTrue(
            "no temporary files may stay",
            File(root, "xt").listFiles().orEmpty().none {
                it.name.endsWith(".body") || it.name.endsWith(".tmp")
            },
        )
    }

    private suspend fun writeMovie(
        cache: CatalogCache,
        source: PlaylistSource,
        onStart: (() -> Unit)? = null,
        waitFor: CompletableDeferred<Unit>? = null,
    ): Int = cache.writeMovieStream(
        source = source,
        categories = categories,
        fetchedAtMillis = now,
        writeRow = writeRow,
    ) { accept ->
        onStart?.invoke()
        waitFor?.await()
        accept(movie(1))
        CatalogCache.MovieStreamResult(rows = 1, truncated = false, outOfMemory = false)
    }

    private val categories = listOf(Category("10", "Action", StreamKind.MOVIE))

    private val writeRow: (Writer, Movie) -> Unit = { out, movie ->
        out.append('\t')
        out.append(movie.id)
        out.append('\t')
        out.append(movie.name)
        repeat(10) { out.append('\t') }
    }

    private fun movie(index: Int) = Movie(
        id = "vod_$index",
        name = "Film $index",
        groupTitle = "Action",
        providerId = index.toString(),
        containerExtension = "mp4",
    )
}
