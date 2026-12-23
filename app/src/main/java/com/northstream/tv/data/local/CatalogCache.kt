package com.northstream.tv.data.local

import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.StreamKind
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.CheckedOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One catalog that can be kept on disk between starts. */
enum class CatalogSection(val file: String) {
    LIVE("live"),
    MOVIES("movies"),
    SERIES("series"),
}

/**
 * A catalog read back from disk, with the moment it was downloaded.
 *
 * `fetchedAtMillis == 0` means the lines are there but the download moment is unknown (the stamp
 * was removed by [CatalogCache.expire]); the data is then still usable as a fallback but never as
 * a fresh answer.
 */
data class CachedCatalog<T>(val catalog: Catalog<T>, val fetchedAtMillis: Long)

/** The age and the truncation note of a stored section, without its rows. */
data class CatalogMeta(val fetchedAtMillis: Long, val truncated: Boolean)

/**
 * The provider catalogs as lines on disk, one file per profile and section.
 *
 * Reading them back is what lets the app start without downloading a 200 000 item movie
 * catalogue: the parsed lists are written as tab separated lines, so a restart costs a local read
 * instead of three provider requests. The moment of the last download lives in a small stamp file
 * next to the data, which is also what [expire] removes to send the next load to the provider.
 *
 * A missing, unreadable or foreign cache (another provider or account) is reported as "nothing
 * stored" instead of failing: the cache must never be able to break a screen.
 *
 * The first access of the process also runs the sweep of old cache files (see [purgeLegacyFiles]);
 * every read or write waits for that sweep, so a profile opened immediately after an upgrade can
 * never race the deletion of an old file or of a half written `.tmp`/`.body`.
 */
class CatalogCache internal constructor(
    private val root: File,
    /**
     * Replaces a verified temp file. The default is one atomic rename. Tests can pass a failing
     * implementation to prove that the old catalog survives a failed installation.
     */
    private val installVerified: (File, File) -> Unit = ::installVerifiedFile,
    /**
     * Runs inside the start barrier before the one-time sweep. Tests use it to hold the sweep open
     * and prove that cache reads and writes wait for it; production leaves it empty.
     */
    private val onSweepStart: suspend () -> Unit = {},
) {

    /** Completes when the start-up sweep has run; every cache access waits for it. */
    private val sweepFinished = CompletableDeferred<Unit>()

    /** True for the one caller that performs the sweep; every other caller waits for it. */
    private val sweepClaimed = AtomicBoolean(false)

    @Volatile
    private var removedBySweep = 0

    /**
     * One write lock per profile and section. The entry is reference counted and removed when the
     * last writer leaves, so the map only holds locks that are in use and cannot grow with every
     * write. A viewer who never writes never creates an entry.
     */
    private val writeLocks = ConcurrentHashMap<String, SourceLocks>()

    /** When [section] of [source] was downloaded, or null when nothing usable is stored. */
    suspend fun lastFetchedAt(source: PlaylistSource, section: CatalogSection): Long? =
        withContext(Dispatchers.IO) {
            awaitStartSweep()
            try {
                if (!belongsTo(source, section)) return@withContext null
                readStamp(source, section)
            } catch (error: Exception) {
                // An unreadable stamp is "not known", never a crash.
                null
            }
        }

    /** True when the stored lines were written for this provider and account in the current format. */
    private fun belongsTo(source: PlaylistSource, section: CatalogSection): Boolean {
        val file = dataFile(source, section)
        if (!file.isFile) return false
        return when (val header = readHeader(file)) {
            is CacheHeader.Current ->
                header.version == versionFor(section) && header.fingerprint == fingerprint(source)
            // A file from a version that kept the stream URLs on disk (username included).
            // It is deleted the moment it is seen and the section is downloaded again.
            CacheHeader.Legacy -> {
                discard(source, section)
                false
            }
            CacheHeader.Foreign -> false
        }
    }

    /**
     * Deletes every stored catalog that is not in the current format, in every profile directory.
     *
     * This is the sweep that runs at start-up. Waiting for a profile to be opened is not enough: a
     * viewer can upgrade and keep using another profile for weeks, and files written before 8.1
     * hold the authenticated stream URLs - and the username - in clear text. Only rows of the
     * current format are kept; an old data file is removed together with its stamp, so the next
     * load of that profile downloads the catalog again.
     *
     * Safe to run any number of times: it looks only at stored catalogs and their stamps under
     * [root], never at format 2 lines, and nothing outside the cache directory (profiles,
     * favourites and "Fortsätt titta" live elsewhere) is touched.
     *
     * @return how many stored catalogs this call removed; 0 when another caller had already run
     * the sweep (a read or a write can get there first, or the call simply comes later).
     */
    suspend fun purgeLegacyFiles(): Int {
        // Only the caller that actually ran the sweep reports the count; everyone who waited for
        // it reports 0, so repeated and concurrent calls can never look like extra deletions.
        return if (awaitStartSweep()) removedBySweep else 0
    }

    /**
     * Waits for the start-up sweep, performing it when this is the first cache access.
     *
     * The sweep and every catalog read or write meet at this point, so a profile opened in the
     * first second after an upgrade can neither read a catalog nor create a `.tmp` file while the
     * old files are being deleted. Exactly one caller runs the sweep; the others await the same
     * completion and then carry on. Nothing here touches the main thread: it is a suspending wait
     * on the I/O path.
     *
     * @return true when this call ran the sweep itself.
     */
    private suspend fun awaitStartSweep(): Boolean {
        if (sweepFinished.isCompleted) return false
        if (!sweepClaimed.compareAndSet(false, true)) {
            sweepFinished.await()
            return false
        }
        try {
            onSweepStart()
            removedBySweep = purgeLegacyFilesNow()
        } finally {
            // The gate always opens: a failed sweep must not leave every screen waiting.
            sweepFinished.complete(Unit)
        }
        return true
    }

    private suspend fun purgeLegacyFilesNow(): Int = withContext(Dispatchers.IO) {
        try {
            var removed = 0
            root.listFiles().orEmpty().filter { it.isDirectory }.forEach { directory ->
                directory.listFiles().orEmpty()
                    .filter {
                        it.isFile && (
                            it.name.endsWith(DATA_SUFFIX) ||
                                it.name.endsWith(TEMP_SUFFIX) ||
                                it.name.endsWith(BODY_SUFFIX)
                            )
                    }
                    .forEach { file ->
                        // A body file holds the rows of a write that never finished: the header is
                        // written only after the body is complete, so this is never a catalog.
                        if (file.name.endsWith(BODY_SUFFIX)) {
                            if (runCatching { file.delete() }.getOrDefault(false)) removed++
                            return@forEach
                        }
                        // A readable, credential-free format 2 movie copy is the offline fallback.
                        // It is never deleted here; see the rule after this loop.
                        if (file.name == MOVIE_FALLBACK_NAME) {
                            if (!isLegacyFallback(file) &&
                                runCatching { file.delete() }.getOrDefault(false)
                            ) {
                                removed++
                            }
                            return@forEach
                        }
                        val section = sectionOf(file.name)
                        val header = readHeader(file)
                        if (section == CatalogSection.MOVIES &&
                            header is CacheHeader.Current &&
                            header.version == FALLBACK_VERSION
                        ) {
                            // 2.2.3's movie file: no URL and no password, so it may wait for the
                            // new file instead of being deleted the moment the app starts.
                            val fallback = File(directory, MOVIE_FALLBACK_NAME)
                            if (fallback.isFile) file.delete() else file.renameTo(fallback)
                            return@forEach
                        }
                        val current = file.name.endsWith(DATA_SUFFIX) &&
                            header is CacheHeader.Current &&
                            section != null && header.version == versionFor(section)
                        if (current) return@forEach
                        // An old file, a leftover of an interrupted write, or a format this version
                        // does not understand. None of them may keep a URL on the device.
                        if (runCatching { file.delete() }.getOrDefault(false)) removed++
                        runCatching {
                            File(directory, file.name.removeSuffix(DATA_SUFFIX) + STAMP_SUFFIX).delete()
                        }
                    }
                // A stamp without a stored catalog only sends the next start to the provider.
                directory.listFiles().orEmpty()
                    .filter { it.isFile && it.name.endsWith(STAMP_SUFFIX) }
                    .forEach { stamp ->
                        val data = File(directory, stamp.name.removeSuffix(STAMP_SUFFIX) + DATA_SUFFIX)
                        if (!data.isFile && fallbackOf(directory)?.isFile != true) {
                            runCatching { stamp.delete() }
                        }
                    }
                // The format 2 fallback goes only when a complete format 3 movie file is there.
                dropFallbackWhenComplete(directory)
            }
            removed
        } catch (error: Exception) {
            // The sweep can wait: an old file only delays the next download, it breaks nothing.
            0
        }
    }

    /** Removes a section's data and its download moment, used when an old cache is found. */
    private fun discard(source: PlaylistSource, section: CatalogSection) {
        runCatching {
            dataFile(source, section).delete()
            stampFile(source, section).delete()
        }
        Unit
    }

    private fun readHeader(file: File): CacheHeader {
        val line = runCatching { file.bufferedReader().use { it.readLine() } }.getOrNull()
            ?: return CacheHeader.Foreign
        return parseHeader(line)
    }

    private fun parseHeader(line: String): CacheHeader {
        if (!line.startsWith(HEADER_PREFIX)) return CacheHeader.Foreign
        val parts = line.removePrefix(HEADER_PREFIX).split('\t')
        return when {
            // Format 1 carried no version: `#northstream<TAB><fingerprint>`.
            parts.size == 1 -> CacheHeader.Legacy
            parts.size >= 2 -> CacheHeader.Current(
                version = parts[0],
                fingerprint = unescape(parts[1]),
                // Only the movie file has a third field; the others keep their two-field header.
                truncated = parts.getOrNull(2) == "1",
                rows = parts.getOrNull(3)?.toIntOrNull(),
                checksum = parts.getOrNull(4)?.toLongOrNull(16),
            )
            else -> CacheHeader.Foreign
        }
    }

    /**
     * The row format of one section.
     *
     * Movies moved to format 3 when the light model arrived (no plot, no stream URL), so an old
     * movie file is simply not usable: it is dropped by the start-up sweep and Filmer is loaded
     * once from the provider. Live-TV and Serier keep format 2 and are not downloaded again.
     */
    private fun versionFor(section: CatalogSection): String = when (section) {
        CatalogSection.MOVIES -> MOVIE_FORMAT_VERSION
        else -> FORMAT_VERSION
    }

    /** Which section a stored file name belongs to, or null for a file this version does not know. */
    private fun sectionOf(name: String): CatalogSection? = when (name) {
        "${CatalogSection.LIVE.file}$DATA_SUFFIX" -> CatalogSection.LIVE
        "${CatalogSection.MOVIES.file}$DATA_SUFFIX" -> CatalogSection.MOVIES
        "${CatalogSection.SERIES.file}$DATA_SUFFIX" -> CatalogSection.SERIES
        else -> null
    }

    /** The oldest download moment of the three catalogs, or null when nothing is stored. */
    suspend fun lastFetchedAt(source: PlaylistSource): Long? =
        CatalogSection.entries.mapNotNull { lastFetchedAt(source, it) }.minOrNull()

    /**
     * Reads one section back, or null when there is nothing stored for this provider and account.
     *
     * Lines that cannot be decoded are skipped instead of failing the whole read, so a truncated
     * or half written file still yields a usable catalogue.
     */
    suspend fun <T> read(
        source: PlaylistSource,
        section: CatalogSection,
        decode: (List<String>) -> T?,
        /**
         * Decoder for the old movie format, used only when the current file is missing. It has to
         * read the same rows with one extra column (the plot), which it skips.
         */
        fallbackDecode: ((List<String>) -> T?)? = null,
    ): CachedCatalog<T>? = withContext(Dispatchers.IO) {
        awaitStartSweep()
        try {
            readFile(source, section, dataFile(source, section), decode, versionFor(section))
                ?: fallbackDecode?.let { oldDecode ->
                    readFile(source, section, fallbackFile(source), oldDecode, FALLBACK_VERSION)
                        ?.let { stored ->
                            // A fallback that answers in place of the new file is a saved copy,
                            // even when the reason is a failed checksum, not a failed download.
                            CachedCatalog(
                                stored.catalog.copy(servedFromCache = true),
                                stored.fetchedAtMillis,
                            )
                        }
                }
        } catch (error: Exception) {
            // A missing, half written or foreign file is "nothing stored", never a crash. A real
            // OutOfMemoryError is not caught here: the caller must see it.
            null
        }
    }

    private fun <T> readFile(
        source: PlaylistSource,
        section: CatalogSection,
        file: File,
        decode: (List<String>) -> T?,
        expectedVersion: String,
    ): CachedCatalog<T>? {
        if (!file.isFile) return null

        val categories = ArrayList<Category>()
        val items = ArrayList<T>()
        // The truncation note survives a restart: a capped catalog stays capped, and the viewer
        // must still be told so on the next start. It comes from the header that is already open,
        // so the file is not read a second time.
        var truncated = false
        file.bufferedReader(Charsets.UTF_8, BUFFER_SIZE).use { reader ->
            when (val header = parseHeader(reader.readLine() ?: return null)) {
                is CacheHeader.Current -> {
                    if (header.version != expectedVersion ||
                        header.fingerprint != fingerprint(source)
                    ) {
                        return null
                    }
                    // A movie file is trusted only when its checksum still matches. Anything
                    // else is treated as "nothing stored", so the fallback answers instead.
                    if (section == CatalogSection.MOVIES &&
                        expectedVersion == MOVIE_FORMAT_VERSION &&
                        !verifyMovieFile(file, source, header.rows)
                    ) {
                        return null
                    }
                    truncated = header.truncated
                }
                // Written by a version that kept the credentials on disk: remove it at once.
                CacheHeader.Legacy -> {
                    discard(source, section)
                    return null
                }
                CacheHeader.Foreign -> return null
            }
            // One field list is reused for every row: 250 000 lists of twelve strings are 250 000
            // objects of garbage in the middle of an update that must fit beside the old list.
            // The decoders read the fields and keep their own copies, never the list.
            val parts = ArrayList<String>(MOVIE_FIELDS)
            reader.forEachLine { line ->
                when {
                    line.startsWith("K\t") -> decodeCategory(line)?.let { categories += it }
                    line.startsWith("I\t") -> decode(fields(line, parts))?.let { items += it }
                }
            }
        }
        // A file with a header but not one usable row is damaged, or was written by a version
        // that still installed empty lists. It counts as "nothing stored", never as an empty
        // catalog: a damaged copy must not hide a working one or skip a fresh download.
        if (items.isEmpty()) return null
        return CachedCatalog(
            Catalog(categories, items, truncated = truncated),
            readStamp(source, section) ?: 0L,
        )
    }

    /**
     * What the header and the stamp say about a stored section, without reading one catalog row.
     *
     * This is what a refresh decision needs: the age of the copy and whether it was capped. The
     * thousands of rows are only read when they are about to be shown, so an update never holds
     * the stored list while the new one is built.
     */
    suspend fun meta(source: PlaylistSource, section: CatalogSection): CatalogMeta? =
        withContext(Dispatchers.IO) {
            awaitStartSweep()
            try {
                val file = dataFile(source, section)
                if (!file.isFile) return@withContext null
                // One open for the header; the rows are never touched here.
                val header = readHeader(file) as? CacheHeader.Current ?: return@withContext null
                if (header.version != versionFor(section) ||
                    header.fingerprint != fingerprint(source)
                ) {
                    return@withContext null
                }
                val fetchedAt = readStamp(source, section) ?: return@withContext null
                CatalogMeta(fetchedAtMillis = fetchedAt, truncated = header.truncated)
            } catch (error: Exception) {
                null
            }
        }

    /** The header of one stored catalog; a movie file also carries its row count and checksum. */
    private fun headerFor(
        source: PlaylistSource,
        section: CatalogSection,
        catalog: Catalog<*>,
        checksum: Long,
    ): String = headerFor(source, section, catalog.items.size, catalog.truncated, checksum)

    /** How a streamed movie write ended: rows accepted, ceiling hit, memory failure. */
    data class MovieStreamResult(
        val rows: Int,
        val truncated: Boolean,
        val outOfMemory: Boolean,
    )

    /**
     * Writes a movie catalog row by row, without the caller ever holding the whole list.
     *
     * The producer receives [accept] and writes every row to the body file as it is parsed. The
     * checksum covers exactly those bytes, so the header, the rename and the read-back check are
     * the same as for a list-built catalog. This is what keeps the peak at "the old list plus one
     * row" while a 250 000 title update runs.
     *
     * A download error from [produce] is rethrown so the repository can tell it from a disk error;
     * a disk error is swallowed the same way [write] swallows it, because the screen already has
     * its answer and the next start downloads again.
     */
    suspend fun writeMovieStream(
        source: PlaylistSource,
        categories: List<Category>,
        fetchedAtMillis: Long,
        writeRow: (java.io.Writer, Movie) -> Unit,
        produce: suspend (accept: (Movie) -> Unit) -> MovieStreamResult,
    ): Int = withContext(Dispatchers.IO) {
        awaitStartSweep()
        withWriteLock(source, CatalogSection.MOVIES) {
            writeMovieStreamLocked(source, categories, fetchedAtMillis, writeRow, produce)
        }
    }

    private suspend fun writeMovieStreamLocked(
        source: PlaylistSource,
        categories: List<Category>,
        fetchedAtMillis: Long,
        writeRow: (java.io.Writer, Movie) -> Unit,
        produce: suspend (accept: (Movie) -> Unit) -> MovieStreamResult,
    ): Int {
        val directory = directory(source).apply { mkdirs() }
        val target = dataFile(source, CatalogSection.MOVIES)
        val temp = File(directory, "${target.name}$TEMP_SUFFIX")
        val body = File(directory, "${target.name}$BODY_SUFFIX")
        return try {
            val checksum = CRC32()
            val outcome = try {
                CheckedOutputStream(body.outputStream(), checksum)
                    .buffered(BUFFER_SIZE)
                    .writer(Charsets.UTF_8)
                    .buffered(BUFFER_SIZE)
                    .use { out ->
                        categories.forEach { category ->
                            out.append("K\t")
                            out.append(escape(category.id))
                            out.append('\t')
                            out.append(escape(category.name))
                            out.append('\t')
                            out.append(escape(category.kind.name))
                            out.append('\n')
                        }
                        produce { movie ->
                            out.append("I")
                            writeRow(out, movie)
                            out.append('\n')
                        }
                    }
            } catch (error: Throwable) {
                // The download failed, was cancelled or ran out of memory: the half written body
                // is no catalog, and the caller must see the real cause.
                body.delete()
                throw error
            }
            if (outcome.outOfMemory) {
                // The parser caught a real OutOfMemoryError and returned the rows it had. Those
                // rows are not a catalog: never write a header, never verify them and never touch
                // the stored copy. Only the temporary files go; the repository turns this into
                // the stored catalog or a clear memory error for the screen.
                body.delete()
                temp.delete()
                throw OutOfMemoryError("The movie catalog ran out of memory")
            }
            if (outcome.rows <= 0) {
                body.delete()
                return 0
            }

            temp.outputStream().buffered(BUFFER_SIZE).use { out ->
                val header = headerFor(
                    source = source,
                    section = CatalogSection.MOVIES,
                    rows = outcome.rows,
                    truncated = outcome.truncated,
                    checksum = checksum.value,
                )
                out.write(header.toByteArray(Charsets.UTF_8))
                body.inputStream().use { input -> input.copyTo(out, BUFFER_SIZE) }
            }
            body.delete()

            // Verify the temp file before the old catalog is replaced. A file that fails the
            // row count, field count or CRC32 check is never installed, so a write problem can
            // never cost the viewer a working catalog.
            if (!verifyMovieFile(temp, source, outcome.rows, MOVIE_FIELDS)) {
                temp.delete()
                return 0
            }
            installVerified(temp, target)
            stampFile(source, CatalogSection.MOVIES).writeText(fetchedAtMillis.toString())
            if (!outcome.truncated) fallbackOf(directory)?.delete()
            outcome.rows
        } catch (cancelled: CancellationException) {
            body.delete()
            temp.delete()
            throw cancelled
        } catch (outOfMemory: OutOfMemoryError) {
            // The writer itself can run out of memory while copying. The half-written files go
            // now, not only at the next start, and the error reaches the repository.
            body.delete()
            temp.delete()
            throw outOfMemory
        } catch (error: Exception) {
            body.delete()
            temp.delete()
            0
        }
    }

    /**
     * One write lock per profile and section, with a short reference-counted lifetime.
     *
     * The map entry is removed when the last writer leaves, so it does not grow with every write
     * or with profiles that are no longer used. Different sections of the same profile use
     * different mutexes, and different profiles use different entries; they never wait for each
     * other.
     */
    private class SourceLocks {
        val sections = Array(CatalogSection.entries.size) { Mutex() }
        var users = 0
    }

    private fun acquireLocks(sourceId: String): SourceLocks =
        writeLocks.compute(sourceId) { _, existing ->
            (existing ?: SourceLocks()).also { it.users++ }
        }!!

    private fun releaseLocks(sourceId: String, locks: SourceLocks) {
        writeLocks.compute(sourceId) { _, existing ->
            if (existing !== locks) {
                existing
            } else {
                locks.users--
                if (locks.users <= 0) null else locks
            }
        }
    }

    private suspend fun <T> withWriteLock(
        source: PlaylistSource,
        section: CatalogSection,
        block: suspend () -> T,
    ): T {
        val locks = acquireLocks(source.id)
        try {
            return locks.sections[section.ordinal].withLock { block() }
        } finally {
            releaseLocks(source.id, locks)
        }
    }

    private suspend fun <T> withAllWriteLocks(
        source: PlaylistSource,
        block: suspend () -> T,
    ): T {
        val locks = acquireLocks(source.id)
        try {
            return locks.sections[0].withLock {
                locks.sections[1].withLock {
                    locks.sections[2].withLock { block() }
                }
            }
        } finally {
            releaseLocks(source.id, locks)
        }
    }

    private fun headerFor(
        source: PlaylistSource,
        section: CatalogSection,
        rows: Int,
        truncated: Boolean,
        checksum: Long,
    ): String = buildString {
        append(HEADER_PREFIX)
        append(versionFor(section))
        append('\t')
        append(escape(fingerprint(source)))
        // Only movies can be capped; live and series keep the two-field header they had.
        if (section == CatalogSection.MOVIES) {
            append('\t')
            append(if (truncated) "1" else "0")
            append('\t')
            append(rows.toString())
            append('\t')
            append(checksum.toString(16).padStart(CHECKSUM_HEX_LENGTH, '0'))
        }
        append('\n')
    }

    suspend fun <T> write(
        source: PlaylistSource,
        section: CatalogSection,
        catalog: Catalog<T>,
        fetchedAtMillis: Long,
        encode: (T) -> List<String?>,
        /**
         * Optional row writer: appends a row's fields without building a list for every item.
         *
         * A 217 000 title catalog would otherwise create 217 000 small field lists, which is a
         * large amount of garbage exactly when two lists already fill the heap. The movies use
         * this path; live and series keep [encode], where the counts are small.
         */
        writeRow: ((java.io.Writer, T) -> Unit)? = null,
    ) = withContext(Dispatchers.IO) {
        awaitStartSweep()
        withWriteLock(source, section) {
            writeLocked(source, section, catalog, fetchedAtMillis, encode, writeRow)
        }
    }

    private suspend fun <T> writeLocked(
        source: PlaylistSource,
        section: CatalogSection,
        catalog: Catalog<T>,
        fetchedAtMillis: Long,
        encode: (T) -> List<String?>,
        writeRow: ((java.io.Writer, T) -> Unit)? = null,
    ) {
        // An empty list is never installed: it is far more often a failed answer than a real
        // empty catalogue. No directory, data file or stamp is created for it, so a stored
        // catalog and its download moment stay exactly as they were.
        if (catalog.items.isEmpty()) return
        try {
            val directory = directory(source).apply { mkdirs() }
            val target = dataFile(source, section)
            val temp = File(directory, "${target.name}.tmp")
            val body = File(directory, "${target.name}$BODY_SUFFIX")

            // The rows go to a body file first. Those bytes are the checksum's input, so the
            // checksum is known before the header is written, and computing it never needs a
            // second pass over 217 000 rows.
            val checksum = CRC32()
            CheckedOutputStream(body.outputStream(), checksum)
                .buffered(BUFFER_SIZE)
                .writer(Charsets.UTF_8)
                .buffered(BUFFER_SIZE)
                .use { out ->
                    catalog.categories.forEach { category ->
                        out.append("K\t")
                        out.append(escape(category.id))
                        out.append('\t')
                        out.append(escape(category.name))
                        out.append('\t')
                        out.append(escape(category.kind.name))
                        out.append('\n')
                    }
                    catalog.items.forEach { item ->
                        out.append("I")
                        if (writeRow != null) {
                            writeRow(out, item)
                        } else {
                            encode(item).forEach { field ->
                                out.append('\t')
                                out.append(escape(field))
                            }
                        }
                        out.append('\n')
                    }
                }

            temp.outputStream().buffered(BUFFER_SIZE).use { out ->
                val header = headerFor(source, section, catalog, checksum.value)
                out.write(header.toByteArray(Charsets.UTF_8))
                body.inputStream().use { input -> input.copyTo(out, BUFFER_SIZE) }
            }
            body.delete()

            // Check the temp file before it replaces anything. A movie file is trusted only after
            // a full read-back; a file that fails the check is removed and the old copy stays.
            if (section == CatalogSection.MOVIES &&
                !verifyMovieFile(
                    temp,
                    source,
                    catalog.items.size,
                    if (writeRow != null) MOVIE_FIELDS else null,
                )
            ) {
                temp.delete()
                return
            }
            installVerified(temp, target)
            stampFile(source, section).writeText(fetchedAtMillis.toString())
            // A capped list is usable but not complete, so the fallback waits for a full one.
            if (section == CatalogSection.MOVIES && !catalog.truncated) {
                fallbackOf(directory(source))?.delete()
            }
        } catch (outOfMemory: OutOfMemoryError) {
            File(directory(source), "${dataFile(source, section).name}$BODY_SUFFIX").delete()
            File(directory(source), "${dataFile(source, section).name}$TEMP_SUFFIX").delete()
            throw outOfMemory
        } catch (error: Exception) {
            // The screen already has its answer, so a catalog that could not be written is not a
            // failure the viewer must see: the next start downloads it again. A real memory
            // error is rethrown above; the repository decides what it means. The body and temp
            // files go, so an interrupted write can never look stored.
            File(directory(source), "${dataFile(source, section).name}$BODY_SUFFIX").delete()
            File(directory(source), "${dataFile(source, section).name}$TEMP_SUFFIX").delete()
        }
    }

    /**
     * Drops the download moments but keeps the lines, so the next load goes to the provider while
     * a failed download can still fall back to what is on disk.
     */
    suspend fun expire(source: PlaylistSource) = withContext(Dispatchers.IO) {
        awaitStartSweep()
        withAllWriteLocks(source) {
            try {
                CatalogSection.entries.forEach { stampFile(source, it).delete() }
            } catch (error: Exception) {
                // Nothing sensible to do: a stamp that could not be removed only keeps a copy longer.
            }
        }
    }

    /** Removes everything stored for a profile, e.g. when it is deleted. */
    suspend fun clear(source: PlaylistSource) = withContext(Dispatchers.IO) {
        awaitStartSweep()
        withAllWriteLocks(source) {
            try {
                directory(source).deleteRecursively()
            } catch (error: Exception) {
                // A partly removed directory holds no usable catalog; the next write replaces it.
            }
        }
    }

    private fun directory(source: PlaylistSource): File =
        File(root, source.id.replace(SANITIZE, "_"))

    private fun dataFile(source: PlaylistSource, section: CatalogSection): File =
        File(directory(source), "${section.file}.tsv")

    private fun stampFile(source: PlaylistSource, section: CatalogSection): File =
        File(directory(source), "${section.file}.stamp")

    /** The 2.2.3 movie file kept as the offline fallback, or null when there is none. */
    private fun fallbackFile(source: PlaylistSource): File = File(directory(source), MOVIE_FALLBACK_NAME)

    private fun fallbackOf(directory: File): File? =
        File(directory, MOVIE_FALLBACK_NAME).takeIf { it.isFile }

    /** True when [file] holds a readable, credential-free format 2 movie catalog. */
    private fun isLegacyFallback(file: File): Boolean {
        val header = readHeader(file) as? CacheHeader.Current ?: return false
        return header.version == FALLBACK_VERSION
    }

    /** Deletes the fallback once the movie file on disk is a complete format 3 catalog. */
    private fun dropFallbackWhenComplete(directory: File) {
        val fallback = File(directory, MOVIE_FALLBACK_NAME)
        if (!fallback.isFile) return
        val data = File(directory, "${CatalogSection.MOVIES.file}$DATA_SUFFIX")
        val header = readHeader(data) as? CacheHeader.Current ?: return
        if (header.version != MOVIE_FORMAT_VERSION || header.truncated) return
        // Only a file whose rows are all present and readable may cost the viewer the fallback.
        // Only a file that passes the full check, checksum included, may cost the viewer the
        // fallback. A damaged or interrupted copy leaves the fallback where it is.
        if (verifyMovieFile(data)) runCatching { fallback.delete() }
    }

    /**
     * Reads a written movie file back and compares its row count with the list it came from.
     *
     * Streaming line by line keeps this check at constant memory: a second 217 000 row list is
     * exactly what the app cannot afford right after a download.
     */
    /** What a full pass over a movie file found in its body. */
    private data class MovieFileScan(val rows: Int, val checksum: Long)

    /**
     * Reads the body byte by byte: counts rows, checks twelve fields per row and computes CRC32.
     *
     * No String is created per row, so checking a 217 000 row file costs constant memory. The
     * header line is skipped: the checksum covers every byte after it.
     */
    private fun scanMovieRows(file: File, expectedFields: Int? = MOVIE_FIELDS): MovieFileScan? =
        try {
            file.inputStream().buffered(BUFFER_SIZE).use { input ->
                var inHeader = true
                var rows = 0
                var tabs = 0
                var broken = false
                var inRow = false
                var lineStart = false
                val checksum = CRC32()
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    for (index in 0 until read) {
                        val byte = buffer[index]
                        if (inHeader) {
                            if (byte == '\n'.code.toByte()) {
                                inHeader = false
                                lineStart = true
                            }
                            continue
                        }
                        checksum.update(byte.toInt() and 0xFF)
                        if (byte == '\n'.code.toByte()) {
                            if (inRow) {
                                rows++
                                // A real movie row always carries all twelve fields.
                                if (expectedFields != null && tabs != expectedFields) broken = true
                            }
                            inRow = false
                            tabs = 0
                            lineStart = true
                        } else {
                            if (inRow) {
                                if (byte == '\t'.code.toByte()) tabs++
                            } else if (lineStart && byte == 'I'.code.toByte()) {
                                inRow = true
                            }
                            lineStart = false
                        }
                    }
                }
                if (inRow) rows++
                if (broken || inHeader) null else MovieFileScan(rows, checksum.value)
            }
        } catch (error: Exception) {
            null
        }

    /** True only when the whole file matches its own header, including the CRC32. */
    private fun verifyMovieFile(
        file: File,
        source: PlaylistSource? = null,
        expectedRows: Int? = null,
        expectedFields: Int? = MOVIE_FIELDS,
    ): Boolean {
        return try {
            val line = file.bufferedReader(Charsets.UTF_8, BUFFER_SIZE).use { it.readLine() }
                ?: return false
            val header = parseHeader(line)
            if (header !is CacheHeader.Current ||
                header.version != MOVIE_FORMAT_VERSION ||
                header.rows == null ||
                header.checksum == null
            ) {
                return false
            }
            if (source != null && header.fingerprint != fingerprint(source)) return false
            if (expectedRows != null && header.rows != expectedRows) return false
            val scan = scanMovieRows(file, expectedFields) ?: return false
            scan.rows == header.rows && scan.checksum == header.checksum
        } catch (error: Exception) {
            false
        }
    }

    /** The moment of the last download, or null when the stamp is gone or unreadable. */
    private fun readStamp(source: PlaylistSource, section: CatalogSection): Long? =
        stampFile(source, section)
            .takeIf { it.isFile }
            ?.readText()
            ?.trim()
            ?.toLongOrNull()
            ?.takeIf { it > 0L }

    /**
     * What a cache file belongs to.
     *
     * The password is deliberately not part of it: the catalogs are identical for the same server
     * and user, and the secret has no business being on disk. The username identifies the account
     * but is stored only as a SHA-256 hash, so two accounts on the same panel never share a cache
     * while the name itself is not written in clear text.
     */
    private fun fingerprint(source: PlaylistSource): String =
        "${source.url.trim()}|${sha256(source.username.orEmpty().trim())}"

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .toHex()

    private fun decodeCategory(line: String): Category? {
        val values = fields(line)
        if (values.size < 3) return null
        val kind = StreamKind.entries.firstOrNull { it.name == values[2] } ?: return null
        if (values[0].isEmpty() || values[1].isEmpty()) return null
        return Category(id = values[0], name = values[1], kind = kind)
    }

    /**
     * Splits one row without copying the line first.
     *
     * `substringAfter` followed by `split` and `map` copies the whole line and builds two lists
     * for every row. A 250 000 row read-back then makes about 120 MB of avoidable garbage, which
     * is exactly what the update's memory budget cannot spare. This version walks the tabs, makes
     * one list of exactly the fields and unescapes in place.
     */
    private fun fields(line: String): List<String> = fields(line, ArrayList(MOVIE_FIELDS))

    private fun fields(line: String, parts: ArrayList<String>): List<String> {
        parts.clear()
        var start = line.indexOf('\t')
        if (start < 0) return parts
        start++
        while (true) {
            val tab = line.indexOf('\t', start)
            if (tab < 0) {
                parts.add(unescape(line.substring(start)))
                return parts
            }
            parts.add(unescape(line.substring(start, tab)))
            start = tab + 1
        }
    }

    private companion object {
        /**
         * Format 2 (8.1): `#northstream<TAB>2<TAB><fingerprint>`, where a row stores the provider's
         * stream id instead of a URL. Format 1 had no version number and stored the authenticated
         * stream URLs, so it is recognised and deleted rather than read.
         */
        const val HEADER_PREFIX = "#northstream\t"
        const val FORMAT_VERSION = "2"

        /** Movie rows without plot and without stream URL (see `encodeMovie`). */
        const val MOVIE_FORMAT_VERSION = "3"

        /** id, name, reference, category, logo, extension, rating, duration, year, genre, added, source. */
        const val MOVIE_FIELDS = 12

        /** CRC32 is written as eight lower-case hex digits. */
        const val CHECKSUM_HEX_LENGTH = 8

        /** 2.2.3's movie format: same row plus a plot column, which the fallback decoder skips. */
        const val FALLBACK_VERSION = "2"
        const val MOVIE_FALLBACK_NAME = "movies.v2.tsv"
        const val DATA_SUFFIX = ".tsv"
        const val STAMP_SUFFIX = ".stamp"
        const val TEMP_SUFFIX = ".tmp"

        /** Rows of an interrupted write; removed by the start-up sweep. */
        const val BODY_SUFFIX = ".body"
        const val BUFFER_SIZE = 1 shl 16
        val SANITIZE = Regex("[^A-Za-z0-9._-]")
    }
}

/** What the first line of a stored catalog says about the file. */
private sealed interface CacheHeader {
    /** Written by 8.1 and later: no URLs, and the username only as a hash. */
    data class Current(
        val version: String,
        val fingerprint: String,
        /** Set for the movie file: the provider published more titles than the app keeps. */
        val truncated: Boolean = false,
        /** Row count written with a format 3 movie file; null for headers without it. */
        val rows: Int? = null,
        /** CRC32 of every byte after the header line; null for headers without it. */
        val checksum: Long? = null,
    ) : CacheHeader

    /** Written before 8.1; it holds authenticated URLs and is deleted as soon as it is seen. */
    object Legacy : CacheHeader

    /** Another provider's file, a corrupt header, or a format this version does not know. */
    object Foreign : CacheHeader
}

/** Escapes the separators so a title with a tab or a line break survives a round trip. */
internal fun escape(value: String?): String =
    value
        ?.replace("\\", "\\\\")
        ?.replace("\t", "\\t")
        ?.replace("\n", "\\n")
        ?.replace("\r", "")
        ?: ""

internal fun unescape(value: String): String {
    if (!value.contains('\\')) return value
    val out = StringBuilder(value.length)
    var index = 0
    while (index < value.length) {
        val char = value[index]
        if (char == '\\' && index + 1 < value.length) {
            when (value[index + 1]) {
                't' -> {
                    out.append('\t')
                    index += 2
                    continue
                }
                'n' -> {
                    out.append('\n')
                    index += 2
                    continue
                }
                '\\' -> {
                    out.append('\\')
                    index += 2
                    continue
                }
            }
        }
        out.append(char)
        index++
    }
    return out.toString()
}

/**
 * Installs a verified temp file with one atomic rename.
 *
 * A failed rename never deletes or replaces the old catalog. The temp file is removed and the
 * error reaches the caller, which serves the stored catalog or reports a clear failure.
 */
private fun installVerifiedFile(temp: File, target: File) {
    if (temp.renameTo(target)) return
    temp.delete()
    throw IOException("Kunde inte installera ${target.name}")
}
