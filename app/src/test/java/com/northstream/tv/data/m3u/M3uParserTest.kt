package com.northstream.tv.data.m3u

import com.northstream.tv.data.model.PlaylistDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {

    @Test
    fun `parses attributes, groups and stream urls`() {
        val playlist = M3uParser.parse(
            content = """
                #EXTM3U
                #EXTINF:-1 tvg-id="svt1.se" tvg-name="SVT 1" tvg-logo="https://example.com/svt1.png" group-title="Sverige",SVT 1
                #EXTVLCOPT:http-user-agent=NorthStream
                https://example.com/svt1/index.m3u8
                #EXTINF:-1 group-title="Sverige",TV4
                https://example.com/tv4/index.m3u8
            """.trimIndent(),
            sourceId = "src1",
        )

        assertEquals(2, playlist.channels.size)
        val svt = playlist.channels.first()
        assertEquals("SVT 1", svt.name)
        assertEquals("https://example.com/svt1/index.m3u8", svt.streamUrl)
        assertEquals("Sverige", svt.groupTitle)
        assertEquals("https://example.com/svt1.png", svt.logoUrl)
        assertEquals("svt1.se", svt.epgChannelId)
        assertEquals("src1", svt.sourceId)

        assertEquals("TV4", playlist.channels[1].name)
        assertNull(playlist.channels[1].logoUrl)
        assertEquals(listOf("Sverige"), playlist.categories.map { it.name })
    }

    @Test
    fun `handles crlf, blank lines, comments and headers`() {
        val content = "\uFEFF#EXTM3U\r\n\r\n#EXTINF:-1,First\r\n" +
            "# a comment\r\nhttps://example.com/1.ts\r\n\r\nhttps://example.com/orphan.ts\r\n"

        val playlist = M3uParser.parse(content, sourceId = "src")

        assertEquals(2, playlist.channels.size)
        assertEquals("First", playlist.channels[0].name)
        assertEquals(PlaylistDefaults.UNCATEGORIZED_GROUP, playlist.channels[0].groupTitle)
        // A URL without a preceding #EXTINF is still a playable channel.
        assertEquals("https://example.com/orphan.ts", playlist.channels[1].streamUrl)
        assertTrue(playlist.channels[1].name.startsWith("Kanal"))
    }

    @Test
    fun `commas inside quoted attributes do not break the channel name`() {
        val playlist = M3uParser.parse(
            content = """
                #EXTM3U
                #EXTINF:-1 tvg-name="Sport, Live" group-title="Sport, extramaterial",Arena Sport
                https://example.com/arena.m3u8
            """.trimIndent(),
            sourceId = "src",
        )

        assertEquals("Arena Sport", playlist.channels.single().name)
        assertEquals("Sport, extramaterial", playlist.channels.single().groupTitle)
    }

    @Test
    fun `uses extgrp when group-title is missing`() {
        val playlist = M3uParser.parse(
            content = """
                #EXTM3U
                #EXTINF:-1,Filmkanal
                #EXTGRP:Film
                https://example.com/film.m3u8
            """.trimIndent(),
            sourceId = "src",
        )

        assertEquals("Film", playlist.channels.single().groupTitle)
        assertEquals("Filmkanal", playlist.channels.single().name)
    }

    @Test
    fun `empty playlist yields no channels`() {
        val playlist = M3uParser.parse("#EXTM3U\n", sourceId = "src")

        assertTrue(playlist.channels.isEmpty())
        assertTrue(playlist.categories.isEmpty())
    }

    @Test
    fun `keeps category order and removes duplicates`() {
        val playlist = M3uParser.parse(
            content = """
                #EXTM3U
                #EXTINF:-1 group-title="B",B1
                https://example.com/b1.m3u8
                #EXTINF:-1 group-title="A",A1
                https://example.com/a1.m3u8
                #EXTINF:-1 group-title="B",B2
                https://example.com/b2.m3u8
            """.trimIndent(),
            sourceId = "src",
        )

        assertEquals(listOf("B", "A"), playlist.categories.map { it.name })
        assertEquals(listOf("src_0", "src_1", "src_2"), playlist.channels.map { it.id })
    }
}
