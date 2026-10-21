package com.northstream.tv.data.xtream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XtreamUrlsTest {

    @Test
    fun `normalizes hosts without scheme and strips trailing slash`() {
        assertEquals("http://panel.example:8080", XtreamUrls.normalizeHost("panel.example:8080"))
        assertEquals("http://panel.example:8080", XtreamUrls.normalizeHost("  panel.example:8080/  "))
        assertEquals("https://panel.example", XtreamUrls.normalizeHost("https://panel.example/"))
        assertEquals("", XtreamUrls.normalizeHost("   "))
    }

    @Test
    fun `builds the player api url with encoded credentials`() {
        val url = XtreamUrls.apiUrl(
            host = "panel.example:8080",
            username = "user name",
            password = "p@ss word",
            action = "get_live_streams",
        )

        assertTrue(url.startsWith("http://panel.example:8080/player_api.php?"))
        assertTrue(url.contains("username=user%20name"))
        assertTrue(url.contains("password=p%40ss%20word"))
        assertTrue(url.contains("action=get_live_streams"))
    }

    @Test
    fun `builds live, movie and series stream urls`() {
        assertEquals(
            "http://panel.example:8080/live/user/pass/101.m3u8",
            XtreamUrls.liveStreamUrl("panel.example:8080", "user", "pass", "101"),
        )
        assertEquals(
            "https://panel.example/movie/user/pass/55.mp4",
            XtreamUrls.movieStreamUrl("https://panel.example", "user", "pass", "55"),
        )
        assertEquals(
            "https://panel.example/series/user/pass/77.mkv",
            XtreamUrls.seriesStreamUrl("https://panel.example/", "user", "pass", "77", ".mkv"),
        )
    }

    @Test
    fun `encodes credentials in stream urls`() {
        assertEquals(
            "http://panel.example/live/a%20b/c%2Fd/1.m3u8",
            XtreamUrls.liveStreamUrl("panel.example", "a b", "c/d", "1"),
        )
    }
}
