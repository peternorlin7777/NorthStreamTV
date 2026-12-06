package com.northstream.tv.data.local

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts the password stored for a profile. */
interface CredentialCipher {
    fun encrypt(plain: String): String

    /** Returns `null` when the stored value cannot be decrypted (e.g. the keystore was reset). */
    fun decrypt(stored: String): String?
}

/**
 * AES/GCM encryption with a key that never leaves the Android Keystore.
 *
 * Stored format: `v1:<hex iv>:<hex ciphertext>`. The key is created on first use and is
 * hardware-backed where the device supports it. Nothing is written in clear text.
 */
class KeystoreCredentialCipher : CredentialCipher {

    override fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return "$PREFIX:${cipher.iv.toHex()}:${ciphertext.toHex()}"
    }

    override fun decrypt(stored: String): String? {
        if (stored.isEmpty()) return ""
        if (!stored.startsWith("$PREFIX:")) return null
        return runCatching {
            val parts = stored.split(':')
            require(parts.size == 3)
            val iv = parts[1].hexToBytes()
            val ciphertext = parts[2].hexToBytes()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    /**
     * The key behind [KEY_ALIAS], generated on first use.
     *
     * Reading the alias and generating the key when it is missing happens under one process-wide
     * lock. Without it two threads that both found no key would generate two keys for the same
     * alias; the Keystore keeps only the last one, and the first thread's ciphertext would silently
     * stop decrypting. The lock is on the companion, not the instance, because more than one cipher
     * can exist (the app builds one, tests build their own) and all of them share the same alias.
     *
     * The key itself is not cached: the Keystore is the single source of truth, so a key that was
     * removed or replaced there is noticed immediately instead of being served from memory.
     */
    private fun secretKey(): SecretKey = synchronized(KEY_LOCK) {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generator.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "northstream_credentials_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PREFIX = "v1"

        /** Process-wide: every cipher instance shares the one alias. */
        private val KEY_LOCK = Any()
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { byte ->
    "%02x".format(byte.toInt() and 0xFF)
}

internal fun String.hexToBytes(): ByteArray {
    require(length % 2 == 0) { "Invalid hex length" }
    return ByteArray(length / 2) { index ->
        substring(index * 2, index * 2 + 2).toInt(16).toByte()
    }
}
