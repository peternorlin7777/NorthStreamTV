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
 *
 * [save] treats the password as a three-state value, because a profile whose password could not be
 * decrypted (a reset keystore) is a real case: `null` means "this update carries no password, keep
 * the stored one", `""` means "remove the stored password" and any other value replaces it. Saving
 * a null password therefore never destroys a credential by accident, and clearing one is an
 * explicit, deliberate call rather than a side effect of an unrelated edit.
 */
class SourceStore(
    context: Context,
    private val cipher: CredentialCipher = KeystoreCredentialCipher(),
) {

    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): List<PlaylistSource> = synchronized(STORE_LOCK) {
        val stored = loadStored()
        migrateLegacyPasswords(stored).map { it.toDomain() }
    }

    fun save(source: PlaylistSource): List<PlaylistSource> = synchronized(STORE_LOCK) {
        // Legacy clear-text entries are migrated before they are touched, so "keep the stored
        // password" below can never keep the old plain-text field by mistake.
        val stored = migrateLegacyPasswords(loadStored())
        val existing = stored.firstOrNull { it.id == source.id }
        val encrypted = when {
            source.password == null -> existing?.encryptedPassword.orEmpty()
            source.password.isEmpty() -> ""
            else -> cipher.encrypt(source.password)
        }

        val updated = stored.filterNot { it.id == source.id } + StoredSource(
            id = source.id,
            name = source.name,
            type = source.type,
            url = source.url,
            username = source.username,
            encryptedPassword = encrypted,
            outputFormats = source.outputFormats,
        )
        persist(updated)
        updated.map { it.toDomain() }
    }

    fun delete(sourceId: String): List<PlaylistSource> = synchronized(STORE_LOCK) {
        val updated = loadStored().filterNot { it.id == sourceId }
        persist(updated)
        updated.map { it.toDomain() }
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

        /**
         * One lock for every [SourceStore] instance.
         *
         * The list is stored as a single JSON string, so `save` and `delete` are read-modify-write
         * operations: without a shared lock two concurrent changes both start from the same list
         * and the last writer silently drops the other's profile. SharedPreferences is process-wide,
         * so the lock that guards it must be too, which is why it lives on the companion rather than
         * on the instance.
         */
        private val STORE_LOCK = Any()
    }
}
