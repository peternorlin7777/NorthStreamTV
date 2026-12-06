package com.northstream.tv.data.m3u

import com.northstream.tv.R
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class M3uPlaylistRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: M3uPlaylistRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = M3uPlaylistRepository(
            http = com.northstream.tv.data.http.HttpFetcher(),
            assetReader = AssetReader { name -> readDemoAsset(name) },
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    /** The shipped demo playlist must stay valid; this guards requirement "open test data only". */
    @Test
    fun `bundled demo playlist parses into playable channels`() = runTest {
        val playlist = repository.loadPlaylist(demoSource())

        assertEquals(5, playlist.channels.size)
        assertEquals(2, playlist.categories.size)
        assertTrue(playlist.channels.all { it.streamUrl.startsWith("https://") })
        assertTrue(playlist.channels.all { it.sourceId == "demo" })
    }

    @Test
    fun `loads a playlist over http`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                #EXTM3U
                #EXTINF:-1 group-title="Test",Kanal 1
                https://example.com/1.m3u8
                """.trimIndent(),
            ),
        )
        val source = PlaylistSource(
            id = "remote",
            name = "Remote",
            type = SourceType.M3U,
            url = server.url("/playlist.m3u").toString(),
        )

        val playlist = repository.loadPlaylist(source)

        assertEquals("Kanal 1", playlist.channels.single().name)
        assertEquals("/playlist.m3u", server.takeRequest().path)
    }

    @Test(expected = IOException::class)
    fun `http errors surface as io exceptions`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        val source = PlaylistSource(
            id = "remote",
            name = "Remote",
            type = SourceType.M3U,
            url = server.url("/missing.m3u").toString(),
        )
        repository.loadPlaylist(source)
    }

    @Test(expected = IllegalStateException::class)
    fun `playlist without channels is rejected`() = runTest {
        server.enqueue(MockResponse().setBody("#EXTM3U\n"))
        val source = PlaylistSource(
            id = "empty",
            name = "Empty",
            type = SourceType.M3U,
            url = server.url("/empty.m3u").toString(),
        )
        repository.loadPlaylist(source)
    }

    @Test
    fun `an address that is not a url is refused before anything is fetched`() = runTest {
        val source = PlaylistSource(
            id = "bad",
            name = "Bad",
            type = SourceType.M3U,
            url = "hej",
        )

        val error = runCatching { repository.loadPlaylist(source) }.exceptionOrNull()

        assertTrue(error is PlaylistReadException)
        assertEquals(R.string.error_url_invalid, (error as PlaylistReadException).userMessage.resId)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a non http scheme is refused before anything is fetched`() = runTest {
        val source = PlaylistSource(
            id = "ftp",
            name = "Ftp",
            type = SourceType.M3U,
            url = "ftp://example.com/list.m3u",
        )

        val error = runCatching { repository.loadPlaylist(source) }.exceptionOrNull()

        assertTrue(error is PlaylistReadException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `an address with a port, path and query parameters is fetched unchanged`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                #EXTM3U
                #EXTINF:-1,Kanal 1
                https://example.com/1.m3u8
                """.trimIndent(),
            ),
        )
        // Surrounding whitespace can only come from a hand-edited store; the boundary trims it
        // instead of sending a request OkHttp would reject.
        val address = server.url("/get.php?username=qa&password=secret&type=m3u_plus&output=ts")
            .toString()
        val source = PlaylistSource(
            id = "provider",
            name = "Provider",
            type = SourceType.M3U,
            url = "  $address  ",
        )

        val playlist = repository.loadPlaylist(source)

        assertEquals("Kanal 1", playlist.channels.single().name)
        assertEquals(
            "/get.php?username=qa&password=secret&type=m3u_plus&output=ts",
            server.takeRequest().path,
        )
    }

    private fun demoSource() = PlaylistSource(
        id = "demo",
        name = "Demokanaler",
        type = SourceType.M3U,
        url = PlaylistDefaults.ASSET_SCHEME + "demo_playlist.m3u",
    )
}

private fun readDemoAsset(name: String): String {
    val candidates = listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name"))
    val file = candidates.firstOrNull { it.isFile }
        ?: error("Demo asset $name not found from ${File(".").absolutePath}")
    return file.readText()
}
