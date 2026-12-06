package com.northstream.tv.data.local

import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.StreamKind
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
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
 * never race the deletion of an old file or of a half written `.tmp`.
 */
class CatalogCache(
    private val root: File,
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

    /** When [section] of [source] was downloaded, or null when nothing usable is stored. */
    suspend fun lastFetchedAt(source: PlaylistSource, section: CatalogSection): Long? =
        withContext(Dispatchers.IO) {
            awaitStartSweep()
            runCatching {
                if (!belongsTo(source, section)) return@runCatching null
                stampFile(source, section)
                    .takeIf { it.isFile }
                    ?.readText()
                    ?.trim()
                    ?.toLongOrNull()
                    ?.takeIf { it > 0L }
            }.getOrNull()
        }

    /** True when the stored lines were written for this provider and account in the current format. */
    private fun belongsTo(source: PlaylistSource, section: CatalogSection): Boolean {
        val file = dataFile(source, section)
        if (!file.isFile) return false
        return when (val header = readHeader(file)) {
            is CacheHeader.Current -> header.fingerprint == fingerprint(source)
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
        runCatching {
            var removed = 0
            root.listFiles().orEmpty().filter { it.isDirectory }.forEach { directory ->
                directory.listFiles().orEmpty()
                    .filter { it.isFile && (it.name.endsWith(DATA_SUFFIX) || it.name.endsWith(TEMP_SUFFIX)) }
                    .forEach { file ->
                        val current = file.name.endsWith(DATA_SUFFIX) &&
                            readHeader(file) is CacheHeader.Current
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
                        if (!data.isFile) runCatching { stamp.delete() }
                    }
            }
            removed
        }.getOrDefault(0)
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
            parts.size >= 2 && parts[0] == FORMAT_VERSION -> CacheHeader.Current(unescape(parts[1]))
            else -> CacheHeader.Foreign
        }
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
    ): CachedCatalog<T>? = withContext(Dispatchers.IO) {
        awaitStartSweep()
        runCatching {
            val file = dataFile(source, section)
            if (!file.isFile) return@runCatching null

            val categories = ArrayList<Category>()
            val items = ArrayList<T>()
            file.bufferedReader(Charsets.UTF_8, BUFFER_SIZE).use { reader ->
                when (val header = parseHeader(reader.readLine() ?: return@runCatching null)) {
                    is CacheHeader.Current ->
                        if (header.fingerprint != fingerprint(source)) return@runCatching null
                    // Written by a version that kept the credentials on disk: remove it at once.
                    CacheHeader.Legacy -> {
                        discard(source, section)
                        return@runCatching null
                    }
                    CacheHeader.Foreign -> return@runCatching null
                }
                reader.forEachLine { line ->
                    when {
                        line.startsWith("K\t") -> decodeCategory(line)?.let { categories += it }
                        line.startsWith("I\t") -> decode(fields(line))?.let { items += it }
                    }
                }
            }
            CachedCatalog(Catalog(categories, items), lastFetchedAt(source, section) ?: 0L)
        }.getOrNull()
    }

    /**
     * Stores one section. An empty item list is not written: that is far more often a panel having
     * a bad day than a real empty catalogue, and caching it would hide the content for three days.
     */
    suspend fun <T> write(
        source: PlaylistSource,
        section: CatalogSection,
        catalog: Catalog<T>,
        fetchedAtMillis: Long,
        encode: (T) -> List<String?>,
    ) = withContext(Dispatchers.IO) {
        awaitStartSweep()
        runCatching {
            if (catalog.items.isEmpty()) return@runCatching
            val directory = directory(source).apply { mkdirs() }
            val target = dataFile(source, section)
            val temp = File(directory, "${target.name}.tmp")

            temp.bufferedWriter(Charsets.UTF_8, BUFFER_SIZE).use { out ->
                out.append(HEADER_PREFIX)
                out.append(FORMAT_VERSION)
                out.append('\t')
                out.append(escape(fingerprint(source)))
                out.append('\n')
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
                    encode(item).forEach { field ->
                        out.append('\t')
                        out.append(escape(field))
                    }
                    out.append('\n')
                }
            }

            if (target.exists() && !target.delete()) {
                throw IOException("Kunde inte ersatta ${target.name}")
            }
            if (!temp.renameTo(target)) throw IOException("Kunde inte spara ${target.name}")
            stampFile(source, section).writeText(fetchedAtMillis.toString())
            Unit
        }
    }

    /**
     * Drops the download moments but keeps the lines, so the next load goes to the provider while
     * a failed download can still fall back to what is on disk.
     */
    suspend fun expire(source: PlaylistSource) = withContext(Dispatchers.IO) {
        awaitStartSweep()
        runCatching { CatalogSection.entries.forEach { stampFile(source, it).delete() } }
        Unit
    }

    /** Removes everything stored for a profile, e.g. when it is deleted. */
    suspend fun clear(source: PlaylistSource) = withContext(Dispatchers.IO) {
        awaitStartSweep()
        runCatching { directory(source).deleteRecursively() }
        Unit
    }

    private fun directory(source: PlaylistSource): File =
        File(root, source.id.replace(SANITIZE, "_"))

    private fun dataFile(source: PlaylistSource, section: CatalogSection): File =
        File(directory(source), "${section.file}.tsv")

    private fun stampFile(source: PlaylistSource, section: CatalogSection): File =
        File(directory(source), "${section.file}.stamp")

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

    private fun fields(line: String): List<String> =
        line.substringAfter('\t').split('\t').map(::unescape)

    private companion object {
        /**
         * Format 2 (8.1): `#northstream<TAB>2<TAB><fingerprint>`, where a row stores the provider's
         * stream id instead of a URL. Format 1 had no version number and stored the authenticated
         * stream URLs, so it is recognised and deleted rather than read.
         */
        const val HEADER_PREFIX = "#northstream\t"
        const val FORMAT_VERSION = "2"
        const val DATA_SUFFIX = ".tsv"
        const val STAMP_SUFFIX = ".stamp"
        const val TEMP_SUFFIX = ".tmp"
        const val BUFFER_SIZE = 1 shl 16
        val SANITIZE = Regex("[^A-Za-z0-9._-]")
    }
}

/** What the first line of a stored catalog says about the file. */
private sealed interface CacheHeader {
    /** Written by 8.1 and later: no URLs, and the username only as a hash. */
    data class Current(val fingerprint: String) : CacheHeader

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
