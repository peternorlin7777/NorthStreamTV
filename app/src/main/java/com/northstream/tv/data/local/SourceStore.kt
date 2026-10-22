package com.northstream.tv.data.local

import android.content.Context
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Stores the user's profiles on the device (SharedPreferences).
 *
 * Passwords are encrypted with [CredentialCipher] (Android Keystore) before they are written;
 * older plain-text entries are migrated automatically the first time they are read. Usernames
 * and server addresses are kept as-is because they are needed to render the profile list.
 */
class SourceStore(
    context: Context,
    private val cipher: CredentialCipher = KeystoreCredentialCipher(),
) {

    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): List<PlaylistSource> {
        val stored = loadStored()
        val migrated = migrateLegacyPasswords(stored)
        return migrated.map { it.toDomain() }
    }

    fun save(source: PlaylistSource): List<PlaylistSource> {
        val encrypted = if (source.password.isNullOrEmpty()) {
            ""
        } else {
            cipher.encrypt(source.password)
        }

        val updated = loadStored().filterNot { it.id == source.id } + StoredSource(
            id = source.id,
            name = source.name,
            type = source.type,
            url = source.url,
            username = source.username,
            encryptedPassword = encrypted,
            outputFormats = source.outputFormats,
        )
        persist(updated)
        return updated.map { it.toDomain() }
    }

    fun delete(sourceId: String): List<PlaylistSource> {
        val updated = loadStored().filterNot { it.id == sourceId }
        persist(updated)
        return updated.map { it.toDomain() }
    }

    private fun loadStored(): List<StoredSource> {
        val raw = preferences.getString(KEY_SOURCES, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(StoredSource.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    /**
     * Encrypts passwords written by app versions that stored them in plain text, then rewrites
     * the list. Returns the (possibly migrated) entries.
     */
    private fun migrateLegacyPasswords(stored: List<StoredSource>): List<StoredSource> {
        if (stored.none { it.encryptedPassword.isNullOrEmpty() && !it.password.isNullOrEmpty() }) {
            return stored
        }
        val migrated = stored.map { entry ->
            if (entry.encryptedPassword.isNullOrEmpty() && !entry.password.isNullOrEmpty()) {
                val encrypted = runCatching { cipher.encrypt(entry.password) }.getOrNull()
                    ?: return@map entry
                entry.copy(password = null, encryptedPassword = encrypted)
            } else {
                entry
            }
        }
        runCatching { persist(migrated) }
        return migrated
    }

    private fun persist(sources: List<StoredSource>) {
        preferences.edit()
            .putString(
                KEY_SOURCES,
                json.encodeToString(ListSerializer(StoredSource.serializer()), sources),
            )
            .apply()
    }

    private fun StoredSource.toDomain(): PlaylistSource = PlaylistSource(
        id = id,
        name = name,
        type = type,
        url = url,
        username = username,
        // Falls back to the legacy field if migration could not run (e.g. keystore unavailable).
        password = encryptedPassword?.takeIf { it.isNotEmpty() }?.let { cipher.decrypt(it) }
            ?: password?.takeIf { it.isNotEmpty() },
        outputFormats = outputFormats,
    )

    @Serializable
    private data class StoredSource(
        val id: String,
        val name: String,
        val type: SourceType,
        val url: String,
        val username: String? = null,
        /** Legacy field from versions that stored the password in clear text. */
        val password: String? = null,
        val encryptedPassword: String? = null,
        val outputFormats: List<String> = emptyList(),
    )

    private companion object {
        const val PREFERENCES_NAME = "northstream_sources"
        const val KEY_SOURCES = "sources_json"
    }
}
