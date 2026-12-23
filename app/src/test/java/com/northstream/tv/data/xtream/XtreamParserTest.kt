package com.northstream.tv.data.xtream

import com.northstream.tv.R
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class XtreamParserTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Xtream",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "user",
        password = "pass",
    )

    private fun fixture(name: String): String =
        checkNotNull(javaClass.classLoader?.getResource(name)) { "Missing fixture $name" }
            .readText()

    @Test
    fun `parses categories and drops blank names`() {
        val categories = XtreamParser.parseCategories(fixture("xtream_live_categories.json"))

        assertEquals(listOf("Sport", "Nyheter"), categories.map { it.name })
        assertEquals(listOf("1", "2"), categories.map { it.id })
    }

    @Test
    fun `parses live streams with numeric and string ids`() {
        val categories = XtreamParser.parseCategories(fixture("xtream_live_categories.json"))
        val channels = XtreamParser.parseLiveStreams(
            body = fixture("xtream_live_streams.json"),
            source = source,
            categories = categories,
        )

        assertEquals(4, channels.size)

        val sport = channels.first { it.name == "Sport One" }
        assertEquals("http://panel.example:8080/live/user/pass/101.m3u8", sport.streamUrl)
        assertEquals("Sport", sport.groupTitle)
        assertEquals("https://example.com/logo1.png", sport.logoUrl)
        assertEquals("sport1.se", sport.epgChannelId)
        assertEquals("xt_101", sport.id)

        val news = channels.first { it.name == "Nyheter 24" }
        assertEquals("Nyheter", news.groupTitle)
        assertEquals("http://panel.example:8080/live/user/pass/102.m3u8", news.streamUrl)
        assertNull(news.logoUrl)

        // A blank name falls back to the provider's own stream id, never to invented copy.
        val unnamed = channels.first { it.id == "xt_103" }
        assertEquals("103", unnamed.name)
        assertEquals(PlaylistDefaults.UNCATEGORIZED_GROUP, unnamed.groupTitle)
        assertEquals(
            PlaylistDefaults.UNCATEGORIZED_GROUP,
            channels.first { it.name == "Okänd kategori" }.groupTitle,
        )

        // Streams without an id cannot be played and are dropped.
        assertTrue(channels.none { it.name == "Ogiltig kanal utan id" })
    }

    @Test
    fun `a real empty array is empty while a blank body is an error`() {
        assertTrue(XtreamParser.parseLiveStreams("[]", source, emptyList()).isEmpty())
        try {
            XtreamParser.parseCategories("")
            fail("a blank HTTP 200 body must not be an empty catalog")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_empty_response_for, expected.userMessage.resId)
        }
    }

    @Test
    fun `failed authentication produces a readable error`() {
        try {
            XtreamParser.parseCategories("""{"user_info":{"auth":0,"status":"Disabled"}}""")
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_login_failed, expected.userMessage.resId)
        }
    }

    @Test
    fun `unexpected response produces a readable error`() {
        try {
            XtreamParser.parseCategories("""{"something":"else"}""")
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_unexpected_payload, expected.userMessage.resId)
        }
    }
}
