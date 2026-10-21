package com.northstream.tv.data.local

import android.content.Context
import com.northstream.tv.data.model.PlaylistSource
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Stores the user's own sources on the device (SharedPreferences).
 *
 * Credentials stay on the device. They are not encrypted; move this to
 * EncryptedSharedPreferences/DataStore if the app ever syncs sources to a server.
 */
class SourceStore(context: Context) {

    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): List<PlaylistSource> {
        val raw = preferences.getString(KEY_SOURCES, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(PlaylistSource.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    fun save(source: PlaylistSource): List<PlaylistSource> {
        val updated = load().filterNot { it.id == source.id } + source
        persist(updated)
        return updated
    }

    fun delete(sourceId: String): List<PlaylistSource> {
        val updated = load().filterNot { it.id == sourceId }
        persist(updated)
        return updated
    }

    private fun persist(sources: List<PlaylistSource>) {
        preferences.edit()
            .putString(KEY_SOURCES, json.encodeToString(ListSerializer(PlaylistSource.serializer()), sources))
            .apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "northstream_sources"
        const val KEY_SOURCES = "sources_json"
    }
}
