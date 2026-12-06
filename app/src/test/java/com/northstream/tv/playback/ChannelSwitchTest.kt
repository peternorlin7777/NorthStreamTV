package com.northstream.tv.playback

import android.os.Looper
import androidx.media3.common.Player
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.internal.ExoPlaybackEngine
import com.northstream.tv.ui.RecordingPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Channel switching at the engine level: one player for every zap, the last channel wins, the buffer
 * profile follows the stream, and a stream that is left behind cannot touch its replacement.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ChannelSwitchTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val movieA = Movie(
        id = "vod_1",
        name = "Film ett",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mp4",
        groupTitle = "Action",
    )

    private val movieB = Movie(
        id = "vod_2",
        name = "Film två",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/2.mp4",
        groupTitle = "Action",
    )

    private fun channel(number: Int) = Channel(
        id = "xt_$number",
        name = "Kanal $number",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/$number.m3u8",
        groupTitle = "Sport",
        sourceId = "xt",
        providerId = "$number",
    )

    private var factoryCalls = 0

    private fun engineWith(player: Player): ExoPlaybackEngine {
        factoryCalls = 0
        return ExoPlaybackEngine(
            RuntimeEnvironment.getApplication(),
            playerFactory = {
                factoryCalls++
                player
            },
        )
    }

    @Test
    fun `a channel change replaces the item on the same player`() {
        val player = RecordingPlayer(Looper.getMainLooper())
        val engine = engineWith(player)

        engine.prepare(PlaybackRequests.live(source, channel(1)), 0L)
        engine.prepare(PlaybackRequests.live(source, channel(2)), 0L)

        assertEquals("the player must never be rebuilt for a zap", 1, factoryCalls)
        assertEquals(2, player.setMediaItemCalls)
        assertEquals(
            listOf(channel(1).streamUrl, channel(2).streamUrl),
            player.mediaUris,
        )
        assertNull(engine.state.value.failure)
    }

    @Test
    fun `rapid channel changes end on the last channel`() {
        val player = RecordingPlayer(Looper.getMainLooper())
        val engine = engineWith(player)
        val channels = (1..6).map(::channel)

        channels.forEach { engine.prepare(PlaybackRequests.live(source, it), 0L) }

        assertEquals(1, factoryCalls)
        assertEquals(channels.size, player.setMediaItemCalls)
        assertEquals(channels.last().streamUrl, player.mediaUris.last())
        assertNull(engine.state.value.failure)
    }

    @Test
    fun `the buffer profile follows the stream on the same player`() {
        val player = RecordingPlayer(Looper.getMainLooper())
        val engine = engineWith(player)

        engine.prepare(PlaybackRequests.live(source, channel(1)), 0L)

        assertEquals(PlaybackProfile.ZAP, engine.loadControl.profile)

        engine.prepare(PlaybackRequests.movie(movieA), 0L)

        assertEquals("a movie must not inherit the zap buffer", PlaybackProfile.STABLE, engine.loadControl.profile)
        assertEquals(1, factoryCalls)
    }

    @Test
    fun `the previous stream's position is never applied to the next one`() {
        val player = RecordingPlayer(Looper.getMainLooper())
        val engine = engineWith(player)

        engine.prepare(PlaybackRequests.movie(movieA), 60_000L)
        engine.prepare(PlaybackRequests.movie(movieB), 5_000L)

        assertEquals(
            "the old resume position may be applied once, for the old stream only",
            1,
            player.seekPositions.count { it == 60_000L },
        )
    }

    @Test
    fun `a released engine ignores everything that arrives afterwards`() {
        val player = RecordingPlayer(Looper.getMainLooper())
        val engine = engineWith(player)
        engine.prepare(PlaybackRequests.live(source, channel(1)), 0L)

        engine.release()
        engine.prepare(PlaybackRequests.live(source, channel(2)), 0L)

        assertEquals(1, player.setMediaItemCalls)
        assertEquals(true, player.releaseCalled)
    }
}
