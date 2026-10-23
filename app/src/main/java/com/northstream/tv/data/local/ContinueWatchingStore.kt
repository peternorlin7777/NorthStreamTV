package com.northstream.tv.data.local

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * One resumable playback position ("Fortsätt titta").
 *
 * Only provider-independent metadata and a content key are stored — never a stream URL, never
 * credentials. Playback is reconstructed from the catalog that is already loaded, so a resume
 * point can never leak an authenticated URL into plain-text preferences.
 */
@Serializable
data class ContinueWatchingEntry(
    /** Stable key, e.g. `vod:vod_501` or `series_ep:<episode id>`. */
    val key: String,
    val title: String,
    val subtitle: String = "",
    val imageUrl: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val updatedAtMillis: Long = 0,
    /**
     * Episode ownership, when the entry is a series episode. Storing the series id (not a URL)
     * lets "Fortsätt titta" reopen the right series and episode after a restart, and older
     * entries without these fields keep loading unchanged.
     */
    val seriesProviderId: String? = null,
    val seriesName: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
) {
    val progress: Float
        get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    /** Considered watched when less than a minute is left. */
    val isFinished: Boolean
        get() = durationMs > 0 && positionMs >= durationMs - FINISHED_THRESHOLD_MS

    /** True when this entry points at a series episode (with enough metadata to reopen it). */
    val isEpisode: Boolean
        get() = key.startsWith("series_ep:") && !seriesProviderId.isNullOrBlank()

    companion object {
        private const val FINISHED_THRESHOLD_MS = 60_000L
    }
}

/**
 * Persists playback positions per profile and exposes them to the home row.
 *
 * Bounded to [MAX_ENTRIES] entries per profile so the preferences file cannot grow without
 * limit, and tolerant of corrupted/older payloads (they simply read as empty).
 */
class ContinueWatchingStore(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun load(sourceId: String): List<ContinueWatchingEntry> =
        read(sourceId).sortedByDescending { it.updatedAtMillis }

    /** Entries that are worth showing as "continue watching" (not finished). */
    fun resumable(sourceId: String): List<ContinueWatchingEntry> =
        load(sourceId).filter { !it.isFinished && it.positionMs > 0 }

    fun positionFor(sourceId: String, key: String?): Long {
        if (key.isNullOrBlank()) return 0
        return read(sourceId).firstOrNull { it.key == key }?.positionMs ?: 0
    }

    /**
     * Records the current position. Finished items (less than a minute left) are forgotten
     * instead of being offered as "continue".
     */
    fun record(sourceId: String, entry: ContinueWatchingEntry): List<ContinueWatchingEntry> {
        if (entry.key.isBlank()) return load(sourceId)
        val existing = read(sourceId).filterNot { it.key == entry.key }
        if (entry.isFinished || entry.positionMs <= 0) {
            persist(sourceId, existing)
            return existing.sortedByDescending { it.updatedAtMillis }
        }
        val updated = existing + entry.copy(updatedAtMillis = clock())
        val bounded = updated.sortedByDescending { it.updatedAtMillis }.take(MAX_ENTRIES)
        persist(sourceId, bounded)
        return bounded
    }

    fun remove(sourceId: String, key: String): List<ContinueWatchingEntry> {
        val updated = read(sourceId).filterNot { it.key == key }
        persist(sourceId, updated)
        return updated.sortedByDescending { it.updatedAtMillis }
    }

    fun clear(sourceId: String): List<ContinueWatchingEntry> {
        preferences.edit().remove(key(sourceId)).apply()
        return emptyList()
    }

    private fun read(sourceId: String): List<ContinueWatchingEntry> {
        val raw = preferences.getString(key(sourceId), null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(ContinueWatchingEntry.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    private fun persist(sourceId: String, entries: List<ContinueWatchingEntry>) {
        preferences.edit()
            .putString(
                key(sourceId),
                json.encodeToString(ListSerializer(ContinueWatchingEntry.serializer()), entries),
            )
            .apply()
    }

    private fun key(sourceId: String): String = "continue_$sourceId"

    private companion object {
        const val PREFERENCES_NAME = "northstream_playback"
        const val MAX_ENTRIES = 20
    }
}
