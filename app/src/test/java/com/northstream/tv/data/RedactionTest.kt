package com.northstream.tv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RedactionTest {

    @Test
    fun `hides credentials in stream paths`() {
        val redacted = Redaction.url(
            "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
        )

        assertEquals("http://panel.example:8080/live/***/***/101.m3u8", redacted)
        assertFalse(redacted.contains("testuser"))
        assertFalse(redacted.contains("synthetic-pass"))
    }

    @Test
    fun `hides credentials in movie and series paths`() {
        assertEquals(
            "https://panel.example/movie/***/***/501.mp4",
            Redaction.url("https://panel.example/movie/user/pass/501.mp4"),
        )
        assertEquals(
            "https://panel.example/series/***/***/7001.mkv",
            Redaction.url("https://panel.example/series/user/pass/7001.mkv"),
        )
    }

    @Test
    fun `hides query parameters`() {
        assertEquals(
            "http://panel.example/player_api.php?username=***&password=***&action=get_series",
            Redaction.url(
                "http://panel.example/player_api.php?username=user&password=secret&action=get_series",
            ),
        )
    }

    @Test
    fun `leaves plain urls alone`() {
        assertEquals(
            "https://example.com/stream.m3u8",
            Redaction.url("https://example.com/stream.m3u8"),
        )
    }
}
