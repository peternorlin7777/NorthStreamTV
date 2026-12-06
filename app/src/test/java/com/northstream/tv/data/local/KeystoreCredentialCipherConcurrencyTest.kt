package com.northstream.tv.data.local

import java.security.KeyStore
import java.security.Provider
import java.security.SecureRandom
import java.security.spec.AlgorithmParameterSpec
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.SecretKey
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Concurrency of [KeystoreCredentialCipher].
 *
 * Robolectric has no `AndroidKeyStore` (the provider simply does not exist on the JVM, which
 * [aMissingAndroidKeyStoreIsReportedAsNoPassword] checks), so a JVM test cannot use the real one.
 * This test therefore registers a provider *named* `AndroidKeyStore` that implements the same two
 * services the cipher uses - a `KeyStore` holding the key by alias, and an AES `KeyGenerator` that
 * overwrites whatever the alias already holds, exactly like the real Keystore does when a key is
 * generated for an existing alias. The production class is used unchanged: the same `secretKey()`,
 * the same per-call `Cipher`, the same stored `v1:<iv>:<ciphertext>` format.
 *
 * What this pins down:
 *
 * - once the key exists, concurrent `encrypt`/`decrypt` are safe: every `Cipher` is created per
 *   call, every encryption gets its own IV, and a value written by one thread decrypts on another,
 * - if the key behind an alias changes (a re-generated key, or a Keystore that was reset), the old
 *   ciphertext decrypts to `null` instead of throwing: the app loses the password, not the profile
 *   list.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KeystoreCredentialCipherConcurrencyTest {

    private val providerName = "AndroidKeyStore"

    @Before
    fun installFakeKeystore() {
        FakeAndroidKeyStore.reset()
        // The cipher asks for these names, not for a specific provider, so the name must match.
        java.security.Security.insertProviderAt(FakeAndroidKeyStore.provider(), 1)
    }

    @After
    fun removeFakeKeystore() {
        java.security.Security.removeProvider(providerName)
        FakeAndroidKeyStore.reset()
    }

    @Test
    fun `concurrent first use generates the key exactly once and every value decrypts`() {
        // A slower generation widens the window in which an unsynchronised cipher would generate
        // twice; with the lock in place it simply serialises.
        FakeAndroidKeyStore.generationDelayMillis = 5
        val threads = 8
        val start = CountDownLatch(1)
        val stored = ConcurrentHashMap<Int, String>()
        val executor = Executors.newFixedThreadPool(threads)
        try {
            repeat(threads) { index ->
                executor.execute {
                    start.await()
                    // One cipher per thread on purpose: an instance lock would not protect the alias.
                    stored[index] = KeystoreCredentialCipher().encrypt("pw-$index")
                }
            }
            start.countDown()
            executor.shutdown()
            assertTrue("threads did not finish", executor.awaitTermination(60, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
            FakeAndroidKeyStore.generationDelayMillis = 0
        }

        assertEquals("every thread must have written a value", threads, stored.size)
        assertEquals(
            "the key must be generated exactly once, not once per thread",
            1,
            FakeAndroidKeyStore.generationCount(),
        )
        stored.forEach { (index, value) ->
            assertEquals(
                "a value from a concurrent first use must stay decryptable",
                "pw-$index",
                KeystoreCredentialCipher().decrypt(value),
            )
        }
    }

    @Test
    fun `concurrent encrypt and decrypt round trip and never share an IV`() {
        // First use generates the key; it happens before the threads start so this test is about
        // concurrent use of an existing key, not about first-generation (see the class comment).
        KeystoreCredentialCipher().encrypt("warm-up")

        val cipher = KeystoreCredentialCipher()
        val threads = 8
        val perThread = 25
        val start = CountDownLatch(1)
        val failures = AtomicInteger()
        val ciphertexts = ConcurrentHashMap.newKeySet<String>()
        val executor = Executors.newFixedThreadPool(threads)
        try {
            repeat(threads) { index ->
                executor.execute {
                    start.await()
                    repeat(perThread) { round ->
                        val plain = "pw-$index-$round"
                        val stored = cipher.encrypt(plain)
                        ciphertexts += stored
                        // A fresh instance decrypts what another thread's instance wrote.
                        val decrypted = KeystoreCredentialCipher().decrypt(stored)
                        if (decrypted != plain) failures.incrementAndGet()
                    }
                }
            }
            start.countDown()
            executor.shutdown()
            assertTrue("threads did not finish", executor.awaitTermination(60, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }

        assertEquals("every value must decrypt to its own plaintext", 0, failures.get())
        assertEquals("an IV must never be reused", threads * perThread, ciphertexts.size)
        assertTrue(
            "the stored format is unchanged",
            ciphertexts.all { it.startsWith("v1:") && it.split(':').size == 3 },
        )
    }

    @Test
    fun `a re-generated key makes old ciphertext decrypt to null instead of throwing`() {
        val cipher = KeystoreCredentialCipher()
        val stored = cipher.encrypt("synthetic-pass")
        assertEquals("synthetic-pass", cipher.decrypt(stored))

        // What a Keystore reset (or a key generated again into the same alias) does.
        FakeAndroidKeyStore.reset()

        assertEquals(null, cipher.decrypt(stored))
    }

    @Test
    fun `a missing AndroidKeyStore is reported as no password`() {
        java.security.Security.removeProvider(providerName)

        val error = runCatching {
            KeyStore.getInstance(providerName).load(null)
        }.exceptionOrNull()

        assertTrue(
            "without the keystore the cipher must not hand out plaintext it cannot protect",
            error is java.security.KeyStoreException,
        )
        assertFalse(
            "a value that cannot be decrypted must never be treated as a password",
            KeystoreCredentialCipher().decrypt("v1:00:00") != null,
        )
    }
}

/** Minimal stand-in for the device keystore: one AES key per alias, overwritten on generation. */
private object FakeAndroidKeyStore {

    internal const val ALIAS = "northstream_credentials_v1"

    private val keys = ConcurrentHashMap<String, SecretKey>()
    private val generations = AtomicInteger()

    /** Slows key generation down so a missing lock would show up as two generations. */
    @Volatile
    var generationDelayMillis: Long = 0

    fun reset() {
        keys.clear()
        generations.set(0)
        generationDelayMillis = 0
    }

    fun generationCount(): Int = generations.get()

    fun countGeneration() {
        generations.incrementAndGet()
    }

    fun provider(): Provider = object : Provider("AndroidKeyStore", 1.0, "Fake AndroidKeyStore") {
        init {
            put("KeyStore.AndroidKeyStore", FakeKeyStoreSpi::class.java.name)
            put("KeyGenerator.AES", FakeAesKeyGeneratorSpi::class.java.name)
        }
    }

    fun keyFor(alias: String): SecretKey? = keys[alias]

    fun store(alias: String, key: SecretKey) {
        keys[alias] = key
    }
}

class FakeKeyStoreSpi : java.security.KeyStoreSpi() {

    override fun engineLoad(stream: java.io.InputStream?, password: CharArray?) = Unit

    override fun engineGetKey(alias: String, password: CharArray?): java.security.Key? =
        FakeAndroidKeyStore.keyFor(alias)

    override fun engineContainsAlias(alias: String): Boolean =
        FakeAndroidKeyStore.keyFor(alias) != null

    override fun engineSize(): Int = if (FakeAndroidKeyStore.keyFor(FakeAndroidKeyStore.ALIAS) == null) 0 else 1

    override fun engineAliases(): java.util.Enumeration<String> =
        java.util.Collections.enumeration(
            if (FakeAndroidKeyStore.keyFor(FakeAndroidKeyStore.ALIAS) == null) emptyList() else listOf(
                FakeAndroidKeyStore.ALIAS,
            ),
        )

    override fun engineGetCertificate(alias: String): java.security.cert.Certificate? = null

    override fun engineGetCertificateChain(alias: String): Array<java.security.cert.Certificate>? = null

    override fun engineGetCreationDate(alias: String): java.util.Date? = null

    override fun engineSetKeyEntry(alias: String, key: java.security.Key, password: CharArray?, chain: Array<java.security.cert.Certificate>?) {
        (key as? SecretKey)?.let { FakeAndroidKeyStore.store(alias, it) }
    }

    override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<java.security.cert.Certificate>?) = Unit

    override fun engineSetCertificateEntry(alias: String, cert: java.security.cert.Certificate?) = Unit

    override fun engineDeleteEntry(alias: String) = FakeAndroidKeyStore.reset()

    override fun engineIsKeyEntry(alias: String): Boolean = FakeAndroidKeyStore.keyFor(alias) != null

    override fun engineIsCertificateEntry(alias: String): Boolean = false

    override fun engineGetCertificateAlias(cert: java.security.cert.Certificate?): String? = null

    override fun engineStore(stream: java.io.OutputStream?, password: CharArray?) = Unit
}

class FakeAesKeyGeneratorSpi : javax.crypto.KeyGeneratorSpi() {

    private var random: SecureRandom = SecureRandom()

    override fun engineInit(random: SecureRandom) {
        this.random = random
    }

    override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom) {
        this.random = random
    }

    override fun engineInit(keysize: Int, random: SecureRandom) {
        this.random = random
    }

    override fun engineGenerateKey(): SecretKey {
        // Built from raw bytes on purpose: `KeyGenerator.getInstance("AES")` would resolve to this
        // very provider and recurse for ever.
        val delay = FakeAndroidKeyStore.generationDelayMillis
        if (delay > 0) Thread.sleep(delay)
        val bytes = ByteArray(32).also { random.nextBytes(it) }
        val key = javax.crypto.spec.SecretKeySpec(bytes, "AES")
        // The real Keystore replaces the entry when a key is generated for an existing alias.
        FakeAndroidKeyStore.store(FakeAndroidKeyStore.ALIAS, key)
        FakeAndroidKeyStore.countGeneration()
        return key
    }
}
