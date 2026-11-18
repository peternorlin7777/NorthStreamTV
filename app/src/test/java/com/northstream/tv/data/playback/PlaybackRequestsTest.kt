package com.northstream.tv.data.playback

import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Episode
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRequestsTest {

    private fun xtream(formats: List<String> = emptyList()) = PlaylistSource(
        id = "xt",
        name = "Panel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
        outputFormats = formats,
    )

    private fun channel(url: String = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8") =
        Channel(
            id = "xt_101",
            name = "Testkanal",
            streamUrl = url,
            groupTitle = "Sport",
            sourceId = "xt",
            providerId = "101",
        )

    @Test
    fun `live playback follows the provider format order`() {
        val request = PlaybackRequests.live(xtream(listOf("ts")), channel())

        assertEquals(2, request.sources.size)
        assertTrue(request.sources[0].url.endsWith("/101.ts"))
        assertTrue(request.sources[1].url.endsWith("/101.m3u8"))
        assertEquals("Testkanal", request.title)
        assertEquals("Sport", request.subtitle)
    }

    @Test
    fun `live playback defaults to hls then transport stream`() {
        val request = PlaybackRequests.live(xtream(), channel())

        assertEquals(
            listOf(
                "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
                "http://panel.example:8080/live/testuser/synthetic-pass/101.ts",
            ),
            request.sources.map { it.url },
        )
        assertEquals("application/x-mpegURL", request.sources.first().mimeType)
    }

    @Test
    fun `m3u and demo channels play the playlist url verbatim`() {
        val m3u = PlaylistSource(
            id = "demo",
            name = "Demo",
            type = SourceType.M3U,
            url = "asset://demo_playlist.m3u",
        )
        val request = PlaybackRequests.live(
            m3u,
            channel("https://example.com/stream.m3u8"),
        )

        assertEquals(1, request.sources.size)
        assertEquals("https://example.com/stream.m3u8", request.sources.single().url)
    }

    @Test
    fun `movie playback uses container extension with fallbacks`() {
        val movie = Movie(
            id = "vod_501",
            name = "Testfilm",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mkv",
            groupTitle = "Action",
            containerExtension = "mkv",
        )
        val request = PlaybackRequests.movie(movie)

        assertEquals(
            listOf(
                "http://panel.example:8080/movie/testuser/synthetic-pass/501.mkv",
                "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
                "http://panel.example:8080/movie/testuser/synthetic-pass/501.avi",
            ),
            request.sources.map { it.url },
        )
    }

    @Test
    fun `episode playback carries season and episode labels`() {
        val detail = SeriesDetail(
            id = "series_900",
            name = "Testserie",
            seasons = emptyList(),
        )
        val episode = Episode(
            id = "xt_1_7001",
            title = "Första avsnittet",
            season = 2,
            number = 3,
            streamUrl = "http://panel.example:8080/series/testuser/synthetic-pass/7001.mp4",
        )

        val request = PlaybackRequests.episode(detail, episode)

        assertEquals("Testserie", request.title)
        // The screen adds the localised S2 E3 prefix from the carried season/episode numbers.
        assertEquals("Första avsnittet", request.subtitle)
        assertEquals("video/mp4", request.sources.first().mimeType)
    }

    @Test
    fun `urls with query strings are never rewritten`() {
        val signed = "https://example.com/live/list.m3u8?token=abc.def&user=1"

        val request = PlaybackRequests.live(xtream(), channel(signed))

        assertEquals(listOf(signed), request.sources.map { it.url })
    }

    @Test
    fun `blank urls produce no candidates`() {
        assertTrue(PlaybackRequests.candidatesFrom("  ", listOf("m3u8")).isEmpty())
    }
}
