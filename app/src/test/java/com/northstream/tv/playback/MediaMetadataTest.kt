package com.northstream.tv.playback

import android.net.Uri
import android.os.Looper
import androidx.media3.common.Player
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Episode
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.internal.ExoPlaybackEngine
import com.northstream.tv.ui.RecordingPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The metadata a stream advertises to the platform: what a lock screen, a Bluetooth device or an
 * assistant shows when this app is the one playing.
 *
 * The engine must stay free of Android resources, so an episode carries its season and episode as
 * numbers (disc/track) instead of a pre-composed "S1 · E2" label.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MediaMetadataTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private fun engineWith(player: Player): ExoPlaybackEngine =
        ExoPlaybackEngine(
            RuntimeEnvironment.getApplication(),
            playerFactory = { player },
        )

    private fun player(): RecordingPlayer = RecordingPlayer(Looper.getMainLooper())

    @Test
    fun `a movie carries its title, group and artwork`() {
        val player = player()
        val engine = engineWith(player)
        val movie = Movie(
            id = "vod_1",
            name = "Film ett",
            streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mp4",
            groupTitle = "Action",
            logoUrl = "http://panel.example:8080/images/1.jpg",
        )

        engine.prepare(PlaybackRequests.movie(movie), 0L)

        val metadata = player.mediaMetadatas.single()
        assertEquals("Film ett", metadata?.title?.toString())
        assertEquals("Film ett", metadata?.displayTitle?.toString())
        assertEquals("Action", metadata?.artist?.toString())
        assertEquals(
            Uri.parse("http://panel.example:8080/images/1.jpg"),
            metadata?.artworkUri,
        )
        assertTrue("a stream is playable", metadata?.isPlayable == true)
        assertFalse("a single stream is not browsable", metadata?.isBrowsable == true)
        assertNull("a movie is not an episode", metadata?.albumTitle)
        assertNull(metadata?.trackNumber)
        assertNull(metadata?.discNumber)
    }

    @Test
    fun `a live channel carries its name, group and logo`() {
        val player = player()
        val engine = engineWith(player)
        val channel = Channel(
            id = "xt_7",
            name = "Nyhetskanalen",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/7.m3u8",
            groupTitle = "Nyheter",
            logoUrl = "http://panel.example:8080/logos/7.png",
            sourceId = "xt",
            providerId = "7",
        )

        engine.prepare(PlaybackRequests.live(source, channel), 0L)

        val metadata = player.mediaMetadatas.single()
        assertEquals("Nyhetskanalen", metadata?.title?.toString())
        assertEquals("Nyheter", metadata?.artist?.toString())
        assertEquals(Uri.parse("http://panel.example:8080/logos/7.png"), metadata?.artworkUri)
    }

    @Test
    fun `an episode carries its series, season and episode number`() {
        val player = player()
        val engine = engineWith(player)
        val series = SeriesDetail(
            id = "series_9",
            providerId = "9",
            name = "Norrsken",
            coverUrl = "http://panel.example:8080/covers/9.jpg",
        )
        val episode = Episode(
            id = "ep_9_2_5",
            title = "Femte avsnittet",
            season = 2,
            number = 5,
            streamUrl = "http://panel.example:8080/series/testuser/synthetic-pass/9_2_5.mp4",
        )

        engine.prepare(PlaybackRequests.episode(series, episode), 0L)

        val metadata = player.mediaMetadatas.single()
        // The overlay shows "S2 · E5 · Femte avsnittet"; the engine keeps the numbers apart so the
        // label can stay localised wherever it is rendered.
        assertEquals("Norrsken", metadata?.title?.toString())
        assertEquals("Femte avsnittet", metadata?.artist?.toString())
        assertEquals("Norrsken", metadata?.albumTitle?.toString())
        assertEquals(2, metadata?.discNumber)
        assertEquals(5, metadata?.trackNumber)
        assertEquals(Uri.parse("http://panel.example:8080/covers/9.jpg"), metadata?.artworkUri)
    }

    @Test
    fun `a stream without artwork or category carries neither`() {
        val player = player()
        val engine = engineWith(player)
        val channel = Channel(
            id = "xt_8",
            name = "Kanal utan logo",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/8.m3u8",
            sourceId = "xt",
        )

        engine.prepare(PlaybackRequests.live(source, channel), 0L)

        val metadata = player.mediaMetadatas.single()
        assertEquals("Kanal utan logo", metadata?.title?.toString())
        assertNull("the provider's \"no category\" placeholder must not become an artist", metadata?.artist)
        assertNull(metadata?.artworkUri)
    }

    @Test
    fun `every loaded stream replaces the metadata of the previous one`() {
        val player = player()
        val engine = engineWith(player)

        engine.prepare(PlaybackRequests.live(source, channel(1)), 0L)
        engine.prepare(PlaybackRequests.live(source, channel(2)), 0L)

        assertEquals(2, player.mediaMetadatas.size)
        assertEquals("Kanal 1", player.mediaMetadatas.first()?.title?.toString())
        assertEquals("Kanal 2", player.mediaMetadatas.last()?.title?.toString())
    }

    private fun channel(number: Int) = Channel(
        id = "xt_$number",
        name = "Kanal $number",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/$number.m3u8",
        groupTitle = "Sport",
        sourceId = "xt",
        providerId = "$number",
    )
}
