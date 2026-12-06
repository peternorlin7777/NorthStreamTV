package com.northstream.tv.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Storage is tested with a fake cipher; the Keystore itself only exists on a real device. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SourceStoreTest {

    private class FakeCipher : CredentialCipher {
        override fun encrypt(plain: String): String = "enc:" + plain.reversed()

        override fun decrypt(stored: String): String? =
            if (stored.startsWith("enc:")) stored.removePrefix("enc:").reversed() else null
    }

    private class BrokenCipher : CredentialCipher {
        override fun encrypt(plain: String): String = "broken:" + plain
        override fun decrypt(stored: String): String? = null
    }

    private lateinit var context: Context
    private lateinit var store: SourceStore

    private fun source(
        id: String = "profile-1",
        name: String = "Testpanel",
        password: String? = "synthetic-pass",
    ) = PlaylistSource(
        id = id,
        name = name,
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = password,
        outputFormats = listOf("m3u8", "ts"),
    )

    private fun rawSources(): String? = context
        .getSharedPreferences("northstream_sources", Context.MODE_PRIVATE)
        .getString("sources_json", null)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("northstream_sources", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("northstream_favorites", Context.MODE_PRIVATE)
            .edit().clear().commit()
        store = SourceStore(context, FakeCipher())
    }

    @Test
    fun `profiles survive a restart with the password encrypted on disk`() {
        store.save(source())

        val raw = rawSources().orEmpty()
        assertTrue(raw.contains("enc:"))
        assertFalse(raw.contains("synthetic-pass"))
        assertFalse(raw.contains("testuser") && raw.contains("synthetic-pass"))

        val reloaded = SourceStore(context, FakeCipher()).load().single()
        assertEquals("Testpanel", reloaded.name)
        assertEquals("http://panel.example:8080", reloaded.url)
        assertEquals("testuser", reloaded.username)
        assertEquals("synthetic-pass", reloaded.password)
        assertEquals(listOf("m3u8", "ts"), reloaded.outputFormats)
    }

    @Test
    fun `saving the same profile updates it instead of duplicating`() {
        store.save(source())
        store.save(source(name = "Nytt namn"))

        val all = SourceStore(context, FakeCipher()).load()
        assertEquals(1, all.size)
        assertEquals("Nytt namn", all.single().name)
    }

    @Test
    fun `deleting a profile removes it`() {
        store.save(source())
        store.delete("profile-1")

        assertTrue(SourceStore(context, FakeCipher()).load().isEmpty())
    }

    @Test
    fun `legacy plain text passwords are migrated on first read`() {
        val legacy = """[{"id":"old","name":"Gammal","type":"XTREAM",""" +
            """"url":"http://panel.example:8080","username":"testuser",""" +
            """"password":"legacy-secret"}]"""
        context.getSharedPreferences("northstream_sources", Context.MODE_PRIVATE)
            .edit().putString("sources_json", legacy).commit()

        val loaded = store.load().single()

        assertEquals("legacy-secret", loaded.password)
        assertEquals("old", loaded.id)
        val raw = rawSources().orEmpty()
        assertFalse(raw.contains("legacy-secret"))
        assertTrue(raw.contains("enc:"))
    }

    @Test
    fun `unreadable passwords degrade to a clear missing password instead of crashing`() {
        store.save(source())

        val loaded = SourceStore(context, BrokenCipher()).load().single()

        assertNull(loaded.password)
        assertEquals("testuser", loaded.username)
    }

    @Test
    fun `saving without a password keeps the stored one`() {
        store.save(source())

        // A profile whose password could not be decrypted loads with a null password; updating it
        // must not turn that into a deletion.
        store.save(source(password = null))

        val reloaded = SourceStore(context, FakeCipher()).load().single()
        assertEquals("synthetic-pass", reloaded.password)
    }

    @Test
    fun `an empty password removes the stored one`() {
        store.save(source())

        store.save(source(password = ""))

        assertNull(SourceStore(context, FakeCipher()).load().single().password)
        assertFalse(rawSources().orEmpty().contains("enc:"))
    }

    @Test
    fun `a new profile without a password stores no credential`() {
        store.save(
            PlaylistSource(
                id = "m3u-1",
                name = "Lista",
                type = SourceType.M3U,
                url = "https://example.com/list.m3u",
            ),
        )

        val stored = SourceStore(context, FakeCipher()).load().single()
        assertNull(stored.password)
        assertFalse(rawSources().orEmpty().contains("enc:"))
    }

    @Test
    fun `an update replaces the supplied password and leaves no old one behind`() {
        store.save(source())

        store.save(source(password = "new-pass"))

        val reloaded = SourceStore(context, FakeCipher()).load().single()
        assertEquals("new-pass", reloaded.password)
        val raw = rawSources().orEmpty()
        assertTrue(raw.contains("enc:" + "new-pass".reversed()))
        assertFalse(raw.contains("enc:" + "synthetic-pass".reversed()))
    }

    @Test
    fun `a legacy password survives an update that carries no password`() {
        val legacy = """[{"id":"profile-1","name":"Gammal","type":"XTREAM",""" +
            """"url":"http://panel.example:8080","username":"testuser",""" +
            """"password":"legacy-secret"}]"""
        context.getSharedPreferences("northstream_sources", Context.MODE_PRIVATE)
            .edit().putString("sources_json", legacy).commit()

        store.save(source(name = "Gammal", password = null))

        val reloaded = SourceStore(context, FakeCipher()).load().single()
        assertEquals("legacy-secret", reloaded.password)
        assertFalse(rawSources().orEmpty().contains("legacy-secret"))
    }

    @Test
    fun `favorites are stored and isolated per profile`() {
        val favorites = FavoritesStore(context)

        assertTrue(favorites.load("a").isEmpty())
        assertEquals(setOf("live:xt_1"), favorites.toggle("a", "live:xt_1"))
        assertEquals(setOf("live:xt_1", "vod:5"), favorites.toggle("a", "vod:5"))
        assertTrue(favorites.load("b").isEmpty())

        assertEquals(setOf("vod:5"), favorites.toggle("a", "live:xt_1"))
        assertEquals(2, favorites.toggle("a", "series:9").size)

        assertTrue(favorites.clear("a").isEmpty())
        assertTrue(favorites.load("a").isEmpty())
    }
}
