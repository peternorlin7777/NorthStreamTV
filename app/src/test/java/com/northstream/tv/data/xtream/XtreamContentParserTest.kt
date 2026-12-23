package com.northstream.tv.data.xtream

import com.northstream.tv.R
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class XtreamContentParserTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Xtream",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val liveCategories = XtreamParser.parseCategories(
        fixture("xtream_live_categories.json"),
    )
    private val vodCategories = XtreamParser.parseCategories(
        fixture("xtream_vod_categories.json"),
        com.northstream.tv.data.model.StreamKind.MOVIE,
    )
    private val seriesCategories = XtreamParser.parseCategories(
        fixture("xtream_series_categories.json"),
        com.northstream.tv.data.model.StreamKind.SERIES,
    )

    private fun fixture(name: String): String =
        checkNotNull(javaClass.classLoader?.getResource(name)) { "Missing fixture $name" }
            .readText()

    // ---------------------------------------------------------------- account

    @Test
    fun `parses an active account with expiry, limits and formats`() {
        val account = XtreamParser.parseAccount(fixture("xtream_account_active.json"))

        assertEquals("testuser", account.username)
        assertEquals("Active", account.status)
        assertTrue(account.isActive)
        assertFalse(account.isTrial)
        assertEquals(1790000000L * 1000, account.expiresAtMillis)
        assertEquals(2, account.maxConnections)
        assertEquals(1, account.activeConnections)
        assertEquals(listOf("m3u8", "ts"), account.allowedOutputFormats)
        assertEquals("Europe/Stockholm", account.timezone)
        assertEquals("http", account.serverProtocol)
        assertTrue(account.summary.any { it.resId == R.string.account_active })
        assertTrue(
            account.summary.any {
                it.resId == R.string.account_connections && it.args == listOf(1, 2)
            },
        )
    }

    @Test
    fun `parses an expired trial account as inactive`() {
        val account = XtreamParser.parseAccount(fixture("xtream_account_expired.json"))

        assertFalse(account.isActive)
        assertTrue(account.isTrial)
        assertEquals(listOf("ts"), account.allowedOutputFormats)
        assertTrue(account.summary.any { it.resId == R.string.account_inactive_status })
        assertTrue(account.summary.any { it.resId == R.string.account_trial })
    }

    @Test
    fun `rejected authentication produces a readable error`() {
        try {
            XtreamParser.parseAccount(fixture("xtream_account_disabled.json"))
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_login_failed, expected.userMessage.resId)
        }
    }

    @Test
    fun `account response without user_info is rejected`() {
        try {
            XtreamParser.parseAccount("""{"server_info":{"url":"panel.example"}}""")
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_no_account_info, expected.userMessage.resId)
        }
    }

    // ----------------------------------------------------------------- movies

    @Test
    fun `parses vod categories and movies`() {
        val movies = XtreamParser.parseMovies(
            body = fixture("xtream_vod_streams.json"),
            source = source,
            categories = vodCategories,
        )

        assertEquals(listOf("Action", "Komedi"), vodCategories.map { it.name })
        assertEquals(2, movies.size)

        val first = movies.first { it.name == "Testfilm Ett" }
        assertEquals("vod_501", first.id)
        assertEquals("Action", first.groupTitle)
        assertEquals("mp4", first.containerExtension)
        assertEquals("7.1", first.rating)
        // A catalog row keeps the provider's id, not an authenticated URL.
        assertEquals("501", first.providerId)
        assertTrue("the catalog row keeps no stream URL", first.streamUrl.isEmpty())

        val second = movies.first { it.name == "Testfilm Två" }
        assertEquals("mkv", second.containerExtension)
        assertEquals("Komedi", second.groupTitle)
        assertEquals("8", second.rating)
        assertEquals("502", second.providerId)
        assertTrue("the catalog row keeps no stream URL", second.streamUrl.isEmpty())

        // Movies without a stream id cannot be played and are dropped.
        assertTrue(movies.none { it.name == "Film utan id" })
    }

    @Test
    fun `movie metadata is parsed and missing values stay empty`() {
        val body = """[
            {"stream_id":7,"name":"Metafilm","category_id":"10","container_extension":"mp4",
             "year":"2021","genre":"Drama","plot":"Handling","duration":"01:32:00","rating":"7.5"},
            {"stream_id":8,"name":"Utan metadata","category_id":"10"}
        ]"""

        val movies = XtreamParser.parseMovies(body, source, vodCategories)

        val withMetadata = movies.first { it.name == "Metafilm" }
        assertEquals("2021", withMetadata.year)
        assertEquals("Drama", withMetadata.genre)
        // The light row keeps neither the plot nor the stream URL: both are fetched later.
        assertTrue(withMetadata.streamUrl.isEmpty())
        assertEquals("7", withMetadata.providerId)
        assertEquals("Handling", XtreamParser.parseMoviePlot("""{"info":{"plot":"Handling"}}"""))
        assertEquals("01:32:00", withMetadata.duration)
        assertEquals("7.5", withMetadata.rating)

        // Nothing is invented when the panel sends no metadata.
        val bare = movies.first { it.name == "Utan metadata" }
        assertNull(bare.year)
        assertNull(bare.genre)
        assertNull(bare.duration)
        assertNull(bare.rating)
    }

    @Test
    fun `movie without container extension falls back to mp4`() {
        val body = """[{"stream_id":7,"name":"Testfilm","category_id":"999"}]"""
        val movie = XtreamParser.parseMovies(body, source, vodCategories).single()

        assertEquals("mp4", movie.containerExtension)
        assertEquals("7", movie.providerId)
        assertTrue("a catalog row carries no stream URL", movie.streamUrl.isEmpty())
        assertEquals(PlaylistDefaults.UNCATEGORIZED_GROUP, movie.groupTitle)
    }

    // ----------------------------------------------------------------- series

    @Test
    fun `parses series with provider id and metadata`() {
        val series = XtreamParser.parseSeries(
            body = fixture("xtream_series.json"),
            source = source,
            categories = seriesCategories,
        )

        assertEquals(1, series.size)
        val item = series.single()
        assertEquals("series_900", item.id)
        assertEquals("900", item.providerId)
        assertEquals("Testserie", item.name)
        assertEquals("Drama", item.groupTitle)
        assertEquals("2020", item.year)
        assertEquals("8.2", item.rating)
        assertEquals("https://example.com/series1.jpg", item.coverUrl)
    }

    @Test
    fun `parses seasons and episodes including seasons only present in the episode map`() {
        val detail = XtreamParser.parseSeriesDetail(
            body = fixture("xtream_series_info.json"),
            source = source,
            seriesId = "900",
        )

        assertEquals("series_900", detail.id)
        assertEquals("900", detail.providerId)
        assertEquals("Testserie", detail.name)
        assertEquals("En påhittad serie för tester.", detail.plot)
        assertEquals(2, detail.seasons.size)
        assertEquals(3, detail.episodeCount)

        val firstSeason = detail.seasons.first()
        assertEquals(1, firstSeason.number)
        assertEquals("Säsong 1", firstSeason.name)
        assertEquals(2, firstSeason.episodes.size)

        val firstEpisode = firstSeason.episodes.first()
        assertEquals("Första avsnittet", firstEpisode.title)
        assertEquals(1, firstEpisode.number)
        assertEquals("00:42:00", firstEpisode.duration)
        assertEquals("Avsnittets handling.", firstEpisode.plot)
        assertEquals(
            "http://panel.example:8080/series/testuser/synthetic-pass/7001.mp4",
            firstEpisode.streamUrl,
        )

        val secondEpisode = firstSeason.episodes[1]
        assertEquals("mkv", secondEpisode.containerExtension)
        assertTrue(secondEpisode.streamUrl.endsWith("/7002.mkv"))

        // Season 2 has no entry in `seasons`, so the provider's season number is used.
        assertEquals("2", detail.seasons[1].name)
        assertEquals(1, detail.seasons[1].episodes.size)
    }

    @Test
    fun `series without episodes yields an empty season list`() {
        val detail = XtreamParser.parseSeriesDetail(
            body = """{"info":{"name":"Tom serie"},"episodes":{}}""",
            source = source,
            seriesId = "1",
            fallbackName = "Fallback",
        )

        assertTrue(detail.seasons.isEmpty())
        assertEquals("Tom serie", detail.name)
    }

    // -------------------------------------------------------------------- EPG

    @Test
    fun `parses epg listings and decodes base64 titles`() {
        val entries = XtreamParser.parseEpg(fixture("xtream_epg.json"), "sport1.se")

        assertEquals(2, entries.size)
        val first = entries.first()
        assertEquals("Testprogram", first.title)
        assertEquals("Beskrivning av programmet", first.description)
        assertEquals(1710000000L * 1000, first.startMillis)
        assertEquals(1710003600L * 1000, first.endMillis)
        assertTrue(first.nowPlaying)
        assertFalse(first.hasArchive)
        assertEquals("sport1.se", first.channelId)

        val second = entries[1]
        assertEquals("Vanlig titel", second.title)
        assertFalse(second.nowPlaying)
        assertTrue(second.hasArchive)
    }

    @Test
    fun `plain text is never mistaken for base64`() {
        assertEquals("Vanlig titel", XtreamParser.decodeEpgText("Vanlig titel"))
        assertEquals("Test", XtreamParser.decodeEpgText("Test"))
        assertEquals("", XtreamParser.decodeEpgText(null))
        assertEquals("Nyheter", XtreamParser.decodeEpgText("Nyheter"))
    }

    @Test
    fun `empty epg payload yields an empty list`() {
        assertTrue(XtreamParser.parseEpg(fixture("xtream_epg_empty.json"), "1").isEmpty())
        assertTrue(XtreamParser.parseEpg("{}", "1").isEmpty())
        assertTrue(XtreamParser.parseEpg("", "1").isEmpty())
    }

    @Test
    fun `html response is reported as a wrong server address`() {
        try {
            XtreamParser.parseAccount("<!DOCTYPE html><html><body>login</body></html>")
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_html_response, expected.userMessage.resId)
        }
    }

    @Test
    fun `unexpected json for a list endpoint is rejected`() {
        try {
            XtreamParser.parseMovies("""{"status":"error"}""", source, vodCategories)
            fail("Expected XtreamException")
        } catch (expected: XtreamException) {
            assertEquals(R.string.error_unexpected_payload, expected.userMessage.resId)
        }
    }

    @Test
    fun `live channels keep their provider id for epg lookups`() {
        val channels = XtreamParser.parseLiveStreams(
            body = fixture("xtream_live_streams.json"),
            source = source,
            categories = liveCategories,
        )

        assertEquals("101", channels.first { it.name == "Sport One" }.providerId)
        assertNull(channels.first { it.name == "Nyheter 24" }.epgChannelId)
        // The provider's `num` becomes the displayed channel number.
        assertEquals(1, channels.first { it.name == "Sport One" }.number)
        assertEquals(2, channels.first { it.name == "Nyheter 24" }.number)
    }
}
