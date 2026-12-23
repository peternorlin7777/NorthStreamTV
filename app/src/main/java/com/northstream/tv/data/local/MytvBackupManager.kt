package com.northstream.tv.data.local

import android.content.Context
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Local backup of everything the viewer configured, written as one JSON file in the app's own
 * files folder (no permission needed, nothing leaves the device).
 *
 * Passwords are never written to the backup: an Xtream profile is restored without its password
 * field, and [SourceStore.save] then keeps the password already stored on the device for that
 * profile. A restored profile on a new install therefore asks for the password again instead of
 * spreading it in clear text.
 */
@Serializable
private data class MytvBackupFile(
    val version: Int = 1,
    val createdAtMillis: Long = 0,
    val sources: List<BackupSource> = emptyList(),
    val favorites: Map<String, List<String>> = emptyMap(),
    val continueWatching: Map<String, List<BackupContinue>> = emptyMap(),
    val refreshIntervalHours: Int? = null,
    val movieSort: String? = null,
    val seriesSort: String? = null,
    val liveSort: String? = null,
    val showContinue: Map<String, Boolean> = emptyMap(),
)

@Serializable
private data class BackupSource(
    val id: String,
    val name: String,
    val type: String,
    val url: String,
    val username: String? = null,
    val outputFormats: List<String> = emptyList(),
    val disabled: Boolean = false,
)

@Serializable
private data class BackupContinue(
    val entry: ContinueWatchingEntry,
)

private val backupJson = Json {
    ignoreUnknownKeys = true
    prettyPrint = true
}

/** Writes and reads the local backup file; separated from the screen so it can be tested. */
class MytvBackupManager(context: Context) {

    private val appContext = context.applicationContext

    fun backupFile(): File {
        val directory = File(
            appContext.getExternalFilesDir(null) ?: appContext.filesDir,
            "NorthStreamBackup",
        )
        return File(directory, "northstream-backup.json")
    }

    suspend fun backup(
        sources: List<PlaylistSource>,
        favoritesStore: FavoritesStore,
        continueWatchingStore: ContinueWatchingStore,
        catalogSettings: CatalogSettings,
        disabledSourceIds: Set<String>,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val file = MytvBackupFile(
                createdAtMillis = System.currentTimeMillis(),
                sources = sources.map { source ->
                    BackupSource(
                        id = source.id,
                        name = source.name,
                        type = source.type.name,
                        url = source.url,
                        username = source.username,
                        outputFormats = source.outputFormats,
                        disabled = source.id in disabledSourceIds,
                    )
                },
                favorites = sources.associate { source ->
                    source.id to favoritesStore.load(source.id).sorted()
                },
                continueWatching = sources.associate { source ->
                    source.id to continueWatchingStore.load(source.id).map(::BackupContinue)
                },
                refreshIntervalHours = catalogSettings.refreshIntervalHours,
                movieSort = catalogSettings.movieSort.name,
                seriesSort = catalogSettings.seriesSort.name,
                liveSort = catalogSettings.liveSort.name,
                showContinue = sources.associate { source ->
                    source.id to catalogSettings.showContinueWatching(source.id)
                },
            )
            val target = backupFile()
            target.parentFile?.mkdirs()
            target.writeText(backupJson.encodeToString(file))
            true
        }.getOrDefault(false)
    }

    /**
     * Restores sources (without passwords), favourites and positions. The disabled ids are
     * returned with the result, so the caller can apply them on the UI thread after the IO work.
     */
    suspend fun restore(
        sourceStore: SourceStore,
        favoritesStore: FavoritesStore,
        continueWatchingStore: ContinueWatchingStore,
        catalogSettings: CatalogSettings,
    ): MytvRestoreResult = restoreWith(
        saveSource = { source -> sourceStore.save(source) },
        favoritesStore = favoritesStore,
        continueWatchingStore = continueWatchingStore,
        catalogSettings = catalogSettings,
    )

    /** Same as [restore], with the source write injected so a failing save can be tested. */
    internal suspend fun restoreWith(
        saveSource: (PlaylistSource) -> Unit,
        favoritesStore: FavoritesStore,
        continueWatchingStore: ContinueWatchingStore,
        catalogSettings: CatalogSettings,
    ): MytvRestoreResult = withContext(Dispatchers.IO) {
        val target = backupFile()
        if (!target.isFile) return@withContext MytvRestoreResult.NoFile
        val parsed = runCatching { backupJson.decodeFromString<MytvBackupFile>(target.readText()) }
            .getOrNull() ?: return@withContext MytvRestoreResult.Invalid
        var restoredSources = 0
        val restoredDisabledIds = mutableSetOf<String>()
        parsed.sources.forEach { stored ->
            val type = runCatching { SourceType.valueOf(stored.type) }.getOrNull() ?: return@forEach
            val restored = PlaylistSource(
                id = stored.id,
                name = stored.name,
                type = type,
                url = stored.url,
                username = stored.username,
                // Never restore a password from disk: null keeps the one already on the device.
                password = null,
                outputFormats = stored.outputFormats,
            )
            val saved = runCatching { saveSource(restored) }.isSuccess
            if (!saved) return@forEach
            restoredSources++
            if (stored.disabled) restoredDisabledIds.add(stored.id)
            parsed.favorites[stored.id]?.let { keys ->
                val existing = favoritesStore.load(stored.id)
                keys.filterNot { it in existing }.forEach { key ->
                    favoritesStore.toggle(stored.id, key)
                }
            }
            parsed.continueWatching[stored.id]?.forEach { item ->
                runCatching { continueWatchingStore.record(stored.id, item.entry) }
            }
        }
        parsed.refreshIntervalHours?.let { catalogSettings.refreshIntervalHours = it }
        parsed.movieSort?.let { catalogSettings.movieSort = ContentSort.fromName(it) }
        parsed.seriesSort?.let { catalogSettings.seriesSort = ContentSort.fromName(it) }
        parsed.liveSort?.let { catalogSettings.liveSort = ContentSort.fromName(it) }
        parsed.showContinue.forEach { (id, visible) ->
            catalogSettings.setShowContinueWatching(id, visible)
        }
        MytvRestoreResult.Restored(
            sourceCount = restoredSources,
            disabledSourceIds = restoredDisabledIds,
        )
    }
}

sealed interface MytvRestoreResult {
    data object NoFile : MytvRestoreResult
    data object Invalid : MytvRestoreResult
    data class Restored(
        val sourceCount: Int,
        val disabledSourceIds: Set<String> = emptySet(),
    ) : MytvRestoreResult
}
