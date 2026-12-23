package com.northstream.tv.data.xtream

import com.northstream.tv.data.CachedContentRepository
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.StreamingMovieSource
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
import com.northstream.tv.data.model.XtreamAccount
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import kotlin.system.exitProcess
import kotlinx.coroutines.runBlocking

/**
 * Standalone entry point for [XtreamCatalogMemoryTest] and the large-catalog checks.
 *
 * It parses a synthetic movie catalog in a fresh JVM with a small heap. That is as close as a
 * JVM test can get to the cheap TV box that ran out of memory: the old "read the whole body,
 * build the whole JSON tree" approach cannot finish in this heap, while the streaming parser can.
 *
 * Usage: `CatalogHeapProbeKt <movieCount> [--legacy] [--cap <n>] [--cycles <n>]`
 *
 * - `--legacy` reproduces the previous behaviour and is used to document the failure.
 * - `--cap <n>` parses with that catalog ceiling and prints `TRUNCATED keep=<size> total=<count>`.
 * - `--cycles <n>` runs two rounds of n search-and-sort passes over the parsed list and prints the
 *   retained heap after each, so a test can see whether repeated use grows the heap.
 * - `--update` stores a full catalog, expires it and downloads it again through the real
 *   repository, printing the heap before, during and after the update against a fixed budget.
 */
fun main(args: Array<String>) {
    val count = args.getOrNull(0)?.toIntOrNull() ?: 12_000
    val legacy = args.contains("--legacy")
    val cap = args.flagValue("--cap")?.toIntOrNull()
    val cycles = args.flagValue("--cycles")?.toIntOrNull()
    // Set when the JVM runs with `-XX:+DisableExplicitGC`: the probe then makes no explicit GC
    // requests, and the "after" check is skipped because only the collector decides when the
    // update's garbage is freed. The peak is still sampled every 5 ms and still measured.
    val noExplicitGc = args.contains("--no-gc")
    val source = PlaylistSource(
        id = "probe",
        name = "Probe",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    val file = File.createTempFile("xtream-catalog-probe", ".json")
    try {
        SyntheticCatalog.write(file, count)
        val categories = SyntheticCatalog.categories

        if (args.contains("--update-hold")) {
            updateHoldProbe(file, count, source, noExplicitGc)
            return
        }

        if (args.contains("--update")) {
            updateProbe(file, count, source)
            return
        }

        if (cap != null) {
            // A provider that publishes more titles than the app keeps: the first `cap` are kept
            // and the result says so, without an OutOfMemoryError.
            val parsed = FileInputStream(file).use { input ->
                XtreamParser.parseMovieCatalog(input, source, categories, limit = cap)
            }
            println(
                "TRUNCATED keep=${parsed.movies.size} total=$count " +
                    "truncated=${parsed.truncated} outOfMemory=${parsed.outOfMemory}",
            )
            check(parsed.movies.size == cap) { "expected $cap rows but parsed ${parsed.movies.size}" }
            check(parsed.truncated) { "a capped catalog must be reported as truncated" }
            return
        }

        val movies = if (legacy) {
            // The previous production path: whole response as String, then a full JSON tree.
            val body = FileInputStream(file).use { it.readBytes().toString(Charsets.UTF_8) }
            XtreamParser.parseMovies(body, source, categories)
        } else {
            FileInputStream(file).use { input ->
                XtreamParser.parseMovies(input, source, categories)
            }
        }

        check(movies.size == count) { "expected $count movies but parsed ${movies.size}" }
        check(movies.first().name.isNotBlank()) { "first movie lost its name" }
        check(movies.none { it.streamUrl.isNotEmpty() }) { "a catalog row must carry no stream URL" }

        System.gc()
        Thread.sleep(200)
        val runtime = Runtime.getRuntime()
        val retainedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        println(
            "OK movies=${movies.size} jsonBytes=${file.length()} " +
                "maxHeapMb=${runtime.maxMemory() / (1024 * 1024)} retainedAfterParseMb=$retainedMb",
        )

        if (cycles != null && cycles > 0) {
            repeat(2) { round ->
                repeat(cycles) { index ->
                    // The same work the catalog screen does per keystroke and per sort change:
                    // filter by name, order by name, and keep nothing afterwards.
                    val hits = movies.asSequence()
                        .filter { it.name.contains((index % 9).toString(), ignoreCase = true) }
                        .sortedBy { it.name }
                        .toList()
                    check(hits.isNotEmpty()) { "a digit must match some title" }
                }
                System.gc()
                Thread.sleep(200)
                val cheap = Runtime.getRuntime()
                val retained = (cheap.totalMemory() - cheap.freeMemory()) / (1024 * 1024)
                println(if (round == 0) "CYCLES=$cycles retainedMb=$retained" else "CYCLES2=$cycles retainedMb=$retained")
            }
        }
    } finally {
        file.delete()
    }
}

/** The retained heap must stay under this, with 192 MB as the process limit. */
private const val UPDATE_BUDGET_MB = 140

/** The hold test runs with a 320 MB heap, so a doubled list has room to finish. */
private const val HOLD_BUDGET_MB = 220

/** How often the hold test reads the heap while the update runs. */
private const val HOLD_SAMPLE_INTERVAL_MS = 5L

/**
 * The old catalog, held outside the update call.
 *
 * A field of the probe, read again after the update, is what stops the JIT and the collector from
 * treating the old list as dead: the scenario under test is "a second 217 000 list is still
 * reachable while the new one is built".
 */
private var heldCatalog: List<Movie>? = null

/**
 * The update path with a full catalog already stored.
 *
 * A 217 000 title list is written to the cache, the stamp is moved past the 72 hour limit, and the
 * catalog is fetched again through the real [CachedContentRepository]. The old rows must not be
 * held while the new list is built; the peak is measured right after the download returns, before
 * anything is written, and compared with [UPDATE_BUDGET_MB].
 */
private fun updateProbe(file: File, count: Int, source: PlaylistSource) {
    val root = Files.createTempDirectory("northstream-update-probe").toFile()
    try {
        val cache = CatalogCache(root)
        var now = 1_700_000_000_000L
        val delegate = ProbeRepository(file, source, count)
        val repository = CachedContentRepository(
            delegate = delegate,
            cache = cache,
            maxAgeMillis = { 72L * 60L * 60L * 1000L },
            clock = { now },
        )
        val runtime = Runtime.getRuntime()
        fun retainedMb() = ((runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)).toInt()

        // A first start with nothing stored: the catalog is downloaded and written. The loaded
        // list stays inside this call, so the update below starts without it - the app drops the
        // old catalog the same way, by setting the section to Loading before it loads again.
        check(firstLoad(repository, source) == count) { "the first load lost rows" }
        System.gc()
        Thread.sleep(250)
        val before = retainedMb()
        val storedBytes = File(root, "probe/movies.tsv").length()
        check(storedBytes > 0) { "the catalog was not stored" }

        // The stored copy is now older than the limit: this is the update.
        now += 73L * 60L * 60L * 1000L
        delegate.reset()
        val updated = runBlocking { repository.movies(source) }

        failOnPartial(updated, count, held = false)
        check(delegate.calls == 2) { "the expired catalog was not downloaded again (${delegate.calls})" }
        System.gc()
        Thread.sleep(250)
        val after = retainedMb()

        println(
            "OK update movies=${updated.items.size} calls=${delegate.calls} " +
                "maxHeapMb=${runtime.maxMemory() / (1024 * 1024)} beforeMb=$before " +
                "peakMb=${delegate.peakRetainedMb} afterMb=$after budgetMb=$UPDATE_BUDGET_MB " +
                "cacheBytes=$storedBytes",
        )
        check(delegate.peakRetainedMb <= UPDATE_BUDGET_MB) {
            "the update held ${delegate.peakRetainedMb} MB, over the $UPDATE_BUDGET_MB MB budget"
        }
        check(after <= UPDATE_BUDGET_MB) { "the update kept $after MB afterwards" }
    } finally {
        root.deleteRecursively()
    }
}

/**
 * The hard scenario: the old 217 000 list stays reachable while the new one is built.
 *
 * The heap is sampled every [HOLD_SAMPLE_INTERVAL_MS] ms for the whole update, so the number is
 * the highest observed value, not a single reading after parsing. It is still a sample, not a
 * proven absolute maximum.
 */
private fun updateHoldProbe(
    file: File,
    count: Int,
    source: PlaylistSource,
    noExplicitGc: Boolean = false,
) {
    val root = Files.createTempDirectory("northstream-hold-probe").toFile()
    try {
        val cache = CatalogCache(root)
        var now = 1_700_000_000_000L
        val delegate = ProbeRepository(file, source, count)
        val repository = CachedContentRepository(
            delegate = delegate,
            cache = cache,
            maxAgeMillis = { 72L * 60L * 60L * 1000L },
            clock = { now },
        )
        val runtime = Runtime.getRuntime()
        fun retainedMb() = ((runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)).toInt()

        // The old catalog: downloaded once and kept in the field above for the rest of the run.
        heldCatalog = runBlocking { repository.movies(source) }.items
        val old = heldCatalog
        check(old != null && old.size == count) { "the old catalog was not loaded" }
        // A clean baseline for the measured update: only the held catalog stays, the garbage of
        // the setup does not count against the budget. The sampler below still sees the peak.
        // With explicit GC disabled the baseline is whatever the collector has decided so far;
        // it is printed, never asserted.
        if (!noExplicitGc) {
            System.gc()
            Thread.sleep(250)
        }
        val before = retainedMb()

        now += 73L * 60L * 60L * 1000L
        delegate.reset()
        val sampler = HeapSampler(HOLD_SAMPLE_INTERVAL_MS).also { it.start() }

        val updated = try {
            runBlocking { repository.movies(source) }
        } catch (outOfMemory: OutOfMemoryError) {
            sampler.stopSampling()
            println(
                "OOM harness phase=update heldOld=${heldCatalog?.size ?: 0} " +
                    "peakMb=${sampler.peakMb} budgetMb=$HOLD_BUDGET_MB",
            )
            exitProcess(3)
        }

        sampler.stopSampling()
        sampler.join(1_000)
        failOnPartial(updated, count, held = true)

        // Reading the old list now proves it was still reachable while the new one was built.
        val heldSize = heldCatalog?.size ?: 0
        if (!noExplicitGc) {
            System.gc()
            Thread.sleep(250)
        }
        val after = retainedMb()

        println(
            "OK update-hold old=$heldSize new=${updated.items.size} " +
                "held=${heldSize == count} beforeMb=$before peakMb=${sampler.peakMb} " +
                "afterMb=$after budgetMb=$HOLD_BUDGET_MB sampleMs=$HOLD_SAMPLE_INTERVAL_MS " +
                "samples=${sampler.samples} peakAt=${sampler.peakAtMillis} " +
                "gc=${if (noExplicitGc) "off" else "on"} " +
                "cacheBytes=${File(root, "probe/movies.tsv").length()}",
        )
        check(heldSize == count) { "the old catalog was not held during the update" }
        check(sampler.peakMb <= HOLD_BUDGET_MB) {
            "the update held ${sampler.peakMb} MB, over the $HOLD_BUDGET_MB MB budget"
        }
        if (!noExplicitGc) {
            check(after <= HOLD_BUDGET_MB) { "the update kept $after MB afterwards" }
        }
    } finally {
        heldCatalog = null
        root.deleteRecursively()
    }
}

/**
 * Ends the run with a labelled result when the parser cut the list short.
 *
 * Exit 2 is the catalog's own signal, 4 is a silent partial answer. The harness has its own exit 3
 * in the callers, so the three cases never look the same in a log.
 */
private fun failOnPartial(updated: Catalog<Movie>, count: Int, held: Boolean) {
    if (updated.outOfMemory) {
        println(
            "OOM catalog phase=update rows=${updated.items.size} expected=$count " +
                "heldOld=${heldCatalog?.size ?: 0} held=$held",
        )
        exitProcess(2)
    }
    if (updated.items.size != count) {
        println("PARTIAL rows=${updated.items.size} expected=$count held=$held")
        exitProcess(4)
    }
}

/** Reads the heap every [intervalMs] ms and keeps the highest observed value. */
private class HeapSampler(private val intervalMs: Long) : Thread("heap-sampler") {
    @Volatile
    var peakMb = 0
        private set

    @Volatile
    var samples = 0
        private set

    /** Epoch millis when the highest value was seen, so a phase trace can be matched to it. */
    @Volatile
    var peakAtMillis = 0L
        private set

    @Volatile
    private var running = true

    override fun run() {
        val runtime = Runtime.getRuntime()
        while (running) {
            val mb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)).toInt()
            if (mb > peakMb) {
                peakMb = mb
                peakAtMillis = System.currentTimeMillis()
            }
            samples++
            try {
                Thread.sleep(intervalMs)
            } catch (interrupted: InterruptedException) {
                return
            }
        }
    }

    fun stopSampling() {
        running = false
    }
}

/** Downloads the catalog once and returns its size, so no list escapes into the caller's frame. */
private fun firstLoad(repository: CachedContentRepository, source: PlaylistSource): Int {
    val loaded = runBlocking { repository.movies(source) }
    return loaded.items.size
}

/**
 * A delegate that parses a fresh catalog from disk on every call, like a real download, and
 * records the retained heap right after the answer is built.
 */
private class ProbeRepository(
    private val file: File,
    private val source: PlaylistSource,
    private val count: Int,
) : ContentRepository, StreamingMovieSource {
    var calls = 0
    var peakRetainedMb = 0

    fun reset() {
        peakRetainedMb = 0
    }

    override suspend fun live(source: PlaylistSource) =
        Playlist(sourceId = source.id, categories = emptyList(), channels = emptyList())

    override suspend fun movies(source: PlaylistSource): Catalog<Movie> {
        calls++
        val parsed = FileInputStream(file).use { input ->
            XtreamParser.parseMovieCatalog(input, this.source, SyntheticCatalog.categories)
        }
        check(parsed.movies.size == count) { "expected $count movies but parsed ${parsed.movies.size}" }
        val runtime = Runtime.getRuntime()
        val retained = ((runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)).toInt()
        peakRetainedMb = maxOf(peakRetainedMb, retained)
        return Catalog(
            categories = SyntheticCatalog.categories,
            items = parsed.movies,
            truncated = parsed.truncated,
            outOfMemory = parsed.outOfMemory,
        )
    }

    override suspend fun movieCategories(source: PlaylistSource) = SyntheticCatalog.categories

    /** The real provider path: rows go to the cache as they are parsed, none are retained. */
    override suspend fun streamMovies(
        source: PlaylistSource,
        categories: List<Category>,
        accept: (Movie) -> Unit,
    ): XtreamParser.MovieStream {
        calls++
        return FileInputStream(file).use { input ->
            XtreamParser.streamMovieCatalog(
                input = input,
                source = this.source,
                categories = SyntheticCatalog.categories,
                accept = accept,
            )
        }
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
        XtreamAccount(username = "probe", status = "Active", isActive = true)
}

/** The value after [flag], or null when the flag is absent or has no value. */
private fun Array<String>.flagValue(flag: String): String? {
    val index = indexOf(flag)
    return if (index >= 0 && index + 1 < size) this[index + 1] else null
}
