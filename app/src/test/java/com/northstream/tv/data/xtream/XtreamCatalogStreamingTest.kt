package com.northstream.tv.data.xtream

import com.northstream.tv.R
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.xtream.XtreamJson.text
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The movie catalog is the only Xtream answer without a practical size limit, so it is parsed
 * straight from the response stream. These tests cover that path: a catalog far larger than the
 * old in-memory JSON tree could hold, lazy element-by-element consumption, and the error cases
 * the UI relies on.
 */
class XtreamCatalogStreamingTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Xtream",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private fun movies(body: String) = XtreamParser.parseMovies(
        ByteArrayInputStream(body.toByteArray(Charsets.UTF_8)),
        source,
        SyntheticCatalog.categories,
    )

    @Test
    fun `the reader stops at the ceiling instead of decoding the rest`() {
        val body = buildString {
            append('[')
            repeat(5_000) { index ->
                if (index > 0) append(',')
                append("""{"stream_id":"$index","name":"Testfilm $index","container_extension":"mp4"}""")
            }
            append(']')
        }
        val bytes = body.toByteArray(Charsets.UTF_8)

        val capped = ByteArrayInputStream(bytes)
        val result = XtreamParser.parseMovieCatalog(capped, source, SyntheticCatalog.categories, limit = 10)
        assertEquals(10, result.movies.size)
        assertTrue(result.truncated)
        assertTrue(
            "the rest of a 5 000 title answer must stay unread once the ceiling is reached",
            capped.available() > 0,
        )

        // Control: without a ceiling the same answer is read to its end.
        val whole = ByteArrayInputStream(bytes)
        val full = XtreamParser.parseMovieCatalog(whole, source, SyntheticCatalog.categories, limit = 5_000)
        assertEquals(5_000, full.movies.size)
        assertEquals(0, whole.available())
    }

    // ------------------------------------------------------------ large catalogs

    @Test
    fun `parses a large catalog from a file stream`() {
        val count = 15_000
        val file = File.createTempFile("xtream-vod", ".json")
        try {
            SyntheticCatalog.write(file, count)
            assertTrue("fixture should be several megabytes", file.length() > 2_000_000)

            val movies = FileInputStream(file).use { input ->
                XtreamParser.parseMovies(input, source, SyntheticCatalog.categories)
            }

            assertEquals(count, movies.size)
            assertEquals("No movie lost its name", count, movies.count { it.name.isNotBlank() })

            val first = movies.first()
            assertEquals("vod_1", first.id)
            assertEquals("Testfilm 1", first.name)
            assertEquals("Action", first.groupTitle)
            assertEquals("mp4", first.containerExtension)
            assertEquals("8", first.rating)
            assertEquals("http://panel.example:8080/images/1.jpg", first.logoUrl)
            // The light row keeps the provider's id; the URL is built at playback.
            assertEquals("1", first.providerId)
            assertTrue(first.streamUrl.isEmpty())

            // Numeric and quoted stream ids, container extensions and categories all survive.
            val seventh = movies.first { it.name == "Testfilm 7" }
            assertEquals("vod_7", seventh.id)
            assertEquals("mkv", seventh.containerExtension)
            assertEquals("7", seventh.providerId)
            assertTrue(seventh.streamUrl.isEmpty())

            assertEquals("Komedi", movies.first { it.name == "Testfilm 4" }.groupTitle)
            assertEquals("Action", movies.first { it.name == "Testfilm 5" }.groupTitle)

            val last = movies.last()
            assertEquals("vod_15000", last.id)
            assertEquals("Testfilm 15000", last.name)
            // 15000 is not a multiple of 7, so the last entry uses the panel's mp4 default.
            assertEquals("mp4", last.containerExtension)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `elements are consumed lazily instead of reading the whole answer first`() {
        val payload = SyntheticCatalog.asText(10_000)
        val bytes = payload.toByteArray(Charsets.UTF_8)
        val counting = CountingInputStream(ByteArrayInputStream(bytes))

        val firstThree = XtreamJson.objectSequence(counting, R.string.data_movies).take(3).toList()

        assertEquals(3, firstThree.size)
        assertEquals(listOf("1", "2", "3"), firstThree.map { it.text("stream_id") })
        // Only one small buffer plus the requested elements may be read; reading everything would
        // mean the parser buffers the entire catalog again.
        assertTrue(
            "read ${counting.bytesRead} of ${bytes.size} bytes for three elements",
            counting.bytesRead < bytes.size / 4,
        )
    }

    // --------------------------------------------------------------- error cases

    @Test
    fun `an empty array means no movies while a blank answer is an error`() {
        assertTrue(movies("[]").isEmpty())
        for (blank in listOf("", "   \n\t ")) {
            try {
                movies(blank)
                fail("a blank HTTP 200 body must not be an empty catalog")
            } catch (expected: XtreamException) {
                assertEquals(R.string.error_empty_response_for, expected.userMessage.resId)
            }
        }
    }

    @Test
    fun `byte order mark and surrounding whitespace are handled`() {
        val movies = movies("\uFEFF  \n[{\"stream_id\":1,\"name\":\"Film\"}]\n")

        assertEquals(1, movies.size)
        assertEquals("Film", movies.single().name)
    }

    @Test
    fun `incomplete answer is reported as unreadable json`() {
        try {
            movies("""[{"stream_id":1,"name":"Film","category_id":"17"},""")
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_parse_payload, expected.userMessage.resId)
        }
    }

    @Test
    fun `entries that are not objects are skipped`() {
        val movies = movies("""[1,"text",null,{"stream_id":5,"name":"Riktig","category_id":"17"}]""")

        assertEquals(1, movies.size)
        assertEquals("Riktig", movies.single().name)
    }

    @Test
    fun `movies without a stream id are dropped and missing names get a fallback`() {
        val movies = movies(
            """[{"name":"Inget id"},{"stream_id":2,"name":"Riktig"},{"stream_id":3}]""",
        )

        assertEquals(2, movies.size)
        assertEquals("Riktig", movies[0].name)
        assertEquals("3", movies[1].name)
        assertEquals("mp4", movies[1].containerExtension)
        assertEquals(PlaylistDefaults.UNCATEGORIZED_GROUP, movies[1].groupTitle)
        assertNull(movies[1].logoUrl)
        assertNull(movies[1].rating)
    }

    @Test
    fun `rejected login in a movie answer is reported as a login failure`() {
        try {
            movies("""{"user_info":{"auth":0},"server_info":{}}""")
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_login_failed, expected.userMessage.resId)
        }
    }

    @Test
    fun `object answer is reported as unexpected`() {
        try {
            movies("""{"status":"error"}""")
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_unexpected_payload, expected.userMessage.resId)
        }
    }

    @Test
    fun `html answer is reported as a wrong server address`() {
        try {
            movies("<!DOCTYPE html><html><body>login</body></html>")
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_html_response, expected.userMessage.resId)
        }
    }

    @Test
    fun `out of memory is reported as such, not disguised as invalid json`() {
        val exhausted = object : InputStream() {
            override fun read(): Int = throw OutOfMemoryError("simulated heap exhaustion")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                throw OutOfMemoryError("simulated heap exhaustion")
        }

        // The movie catalog is read with a recoverable memory guard: a real OutOfMemoryError ends
        // the loop and comes back as an incomplete, flagged catalog. It is never rethrown as a
        // parse error, and the caller (CachedContentRepository) keeps a working cache.
        val parsed = XtreamParser.parseMovieCatalog(exhausted, source, SyntheticCatalog.categories)

        assertTrue("the read must say the heap ran out", parsed.outOfMemory)
        assertTrue("a partial read must be flagged as incomplete", parsed.truncated)
        assertTrue(parsed.movies.isEmpty())
    }

    private class CountingInputStream(private val delegate: ByteArrayInputStream) : InputStream() {
        var bytesRead: Long = 0
            private set

        override fun read(): Int = delegate.read().also { if (it >= 0) bytesRead++ }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            delegate.read(buffer, offset, length).also { if (it > 0) bytesRead += it }
    }
}
