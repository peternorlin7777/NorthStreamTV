package com.northstream.tv.data.local

import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.StreamKind
import java.io.File
import java.io.IOException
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
 */
class CatalogCache(private val root: File) {

    /** When [section] of [source] was downloaded, or null when nothing usable is stored. */
    suspend fun lastFetchedAt(source: PlaylistSource, section: CatalogSection): Long? =
        withContext(Dispatchers.IO) {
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

    /** True when the stored lines were written for this provider and account. */
    private fun belongsTo(source: PlaylistSource, section: CatalogSection): Boolean {
        val file = dataFile(source, section)
        if (!file.isFile) return false
        val header = runCatching { file.bufferedReader().use { it.readLine() } }.getOrNull() ?: return false
        return unescape(header.removePrefix(HEADER_PREFIX)) == fingerprint(source)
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
        runCatching {
            val file = dataFile(source, section)
            if (!file.isFile) return@runCatching null

            val categories = ArrayList<Category>()
            val items = ArrayList<T>()
            var ownFile = false
            file.bufferedReader(Charsets.UTF_8, BUFFER_SIZE).use { reader ->
                reader.forEachLine { line ->
                    when {
                        line.startsWith(HEADER_PREFIX) -> {
                            ownFile = unescape(line.removePrefix(HEADER_PREFIX)) == fingerprint(source)
                        }
                        !ownFile -> Unit
                        line.startsWith("K\t") -> decodeCategory(line)?.let { categories += it }
                        line.startsWith("I\t") -> decode(fields(line))?.let { items += it }
                    }
                }
            }
            if (!ownFile) return@runCatching null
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
        runCatching {
            if (catalog.items.isEmpty()) return@runCatching
            val directory = directory(source).apply { mkdirs() }
            val target = dataFile(source, section)
            val temp = File(directory, "${target.name}.tmp")

            temp.bufferedWriter(Charsets.UTF_8, BUFFER_SIZE).use { out ->
                out.append(HEADER_PREFIX)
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
        runCatching { CatalogSection.entries.forEach { stampFile(source, it).delete() } }
        Unit
    }

    /** Removes everything stored for a profile, e.g. when it is deleted. */
    suspend fun clear(source: PlaylistSource) = withContext(Dispatchers.IO) {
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
     * What a cache file belongs to. The password is deliberately not part of it: the catalogs are
     * identical for the same server and user, and the secret has no business being on disk.
     */
    private fun fingerprint(source: PlaylistSource): String =
        "${source.url.trim()}|${source.username.orEmpty().trim()}"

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
        const val HEADER_PREFIX = "#northstream\t"
        const val BUFFER_SIZE = 1 shl 16
        val SANITIZE = Regex("[^A-Za-z0-9._-]")
    }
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
