package com.northstream.tv.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Concurrent profile changes through [SourceStore].
 *
 * The profile list is stored as one JSON string in SharedPreferences, so `save` and `delete` are
 * read-modify-write operations. Each thread here builds **its own** store instance (the app builds
 * one, tests and future screens may build others), which is why the guard has to be shared rather
 * than per instance: with separate locks two instances would still overwrite each other's list.
 *
 * The cipher is a fake: this class is about the list, not about the Keystore (which is covered by
 * `KeystoreCredentialCipherConcurrencyTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SourceStoreConcurrencyTest {

    private class FakeCipher : CredentialCipher {
        override fun encrypt(plain: String): String = "enc:" + plain.reversed()
        override fun decrypt(stored: String): String? =
            if (stored.startsWith("enc:")) stored.removePrefix("enc:").reversed() else null
    }

    private lateinit var context: Context

    private fun store() = SourceStore(context, FakeCipher())

    private fun source(id: String, name: String = "Profil $id", password: String? = "pw-$id") =
        PlaylistSource(
            id = id,
            name = name,
            type = SourceType.XTREAM,
            url = "http://panel.example:8080",
            username = "user-$id",
            password = password,
            outputFormats = listOf("m3u8", "ts"),
        )

    private fun rawSources(): String? = context
        .getSharedPreferences("northstream_sources", Context.MODE_PRIVATE)
        .getString("sources_json", null)

    /** Runs [block] on [threads] threads that start at the same instant, and waits for all of them. */
    private fun runTogether(threads: Int, block: (Int) -> Unit): Boolean {
        val start = CountDownLatch(1)
        val failures = ConcurrentHashMap.newKeySet<Int>()
        val executor = Executors.newFixedThreadPool(threads)
        try {
            repeat(threads) { index ->
                executor.execute {
                    try {
                        start.await()
                        block(index)
                    } catch (error: Throwable) {
                        failures += index
                    }
                }
            }
            start.countDown()
            executor.shutdown()
            assertTrue("threads did not finish", executor.awaitTermination(60, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
        return failures.isEmpty()
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("northstream_sources", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun `concurrent saves from separate instances keep every profile`() {
        val threads = 8

        assertTrue(
            "no thread may fail",
            runTogether(threads) { index -> store().save(source("p$index")) },
        )

        val saved = store().load()
        assertEquals("every saved profile must still be there", threads, saved.size)
        assertEquals(
            "no profile may be overwritten by another thread's copy of the list",
            (0 until threads).map { "p$it" }.toSet(),
            saved.map { it.id }.toSet(),
        )
        saved.forEach { assertEquals("pw-${it.id}", it.password) }
    }

    @Test
    fun `a save and a delete that run together keep both changes`() {
        (0 until 6).forEach { index -> store().save(source("p$index")) }

        assertTrue(
            "no thread may fail",
            runTogether(4) { index ->
                when (index) {
                    0 -> store().save(source("p6"))
                    1 -> store().save(source("p7"))
                    2 -> store().delete("p0")
                    3 -> store().delete("p1")
                }
            },
        )

        val ids = store().load().map { it.id }.toSet()
        assertEquals("deleted and added profiles must all be reflected", setOf("p2", "p3", "p4", "p5", "p6", "p7"), ids)
    }

    @Test
    fun `legacy plain text entries migrate even when several instances read at once`() {
        val legacy = """[{"id":"old-1","name":"Gammal ett","type":"XTREAM",""" +
            """"url":"http://panel.example:8080","username":"user-old-1","password":"legacy-1"},""" +
            """{"id":"old-2","name":"Gammal två","type":"XTREAM",""" +
            """"url":"http://panel.example:8081","username":"user-old-2","password":"legacy-2"}]"""
        context.getSharedPreferences("northstream_sources", Context.MODE_PRIVATE)
            .edit().putString("sources_json", legacy).commit()

        val seen = ConcurrentHashMap<Int, List<PlaylistSource>>()
        assertTrue(
            "no thread may fail",
            runTogether(8) { index ->
                if (index < 6) {
                    seen[index] = store().load()
                } else {
                    store().save(source("new-$index"))
                }
            },
        )

        assertEquals("every reader must have seen the legacy profiles", 6, seen.size)
        seen.values.forEach { profiles ->
            // A reader may also see a profile another thread saved at the same moment; what it
            // must never lose is a legacy profile or its password.
            val byId = profiles.associate { it.id to it.password }
            assertEquals("old-1 must still be readable while migrating", "legacy-1", byId["old-1"])
            assertEquals("old-2 must still be readable while migrating", "legacy-2", byId["old-2"])
        }

        val raw = rawSources().orEmpty()
        assertFalse("the plain text password must not survive the migration", raw.contains("legacy-1"))
        assertFalse("the plain text password must not survive the migration", raw.contains("legacy-2"))
        assertTrue("the stored copy is encrypted", raw.contains("enc:"))

        val final = store().load().associateBy { it.id }
        assertEquals("both legacy profiles and both new ones must be there", 4, final.size)
        assertEquals("legacy-1", final.getValue("old-1").password)
        assertEquals("legacy-2", final.getValue("old-2").password)
        assertEquals("pw-new-6", final.getValue("new-6").password)
        assertEquals("pw-new-7", final.getValue("new-7").password)
    }

    @Test
    fun `stored profiles from an earlier version still load unchanged`() {
        // The exact shape the app has always written: encrypted password, no legacy field.
        val stored = """[{"id":"p1","name":"Kvar","type":"XTREAM","url":"http://panel.example:8080",""" +
            """"username":"user-p1","encryptedPassword":"enc:1p-wp","outputFormats":["m3u8"]}]"""
        context.getSharedPreferences("northstream_sources", Context.MODE_PRIVATE)
            .edit().putString("sources_json", stored).commit()

        val loaded = store().load().single()

        assertEquals("p1", loaded.id)
        assertEquals("Kvar", loaded.name)
        assertEquals("user-p1", loaded.username)
        assertEquals("pw-p1", loaded.password)
        assertEquals(listOf("m3u8"), loaded.outputFormats)
    }
}
