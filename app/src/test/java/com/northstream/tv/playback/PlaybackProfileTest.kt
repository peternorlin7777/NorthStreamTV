package com.northstream.tv.playback

import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.internal.ProfileLoadControl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which buffer policy a stream gets, and that a policy can change without a new allocator. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackProfileTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val channel = Channel(
        id = "xt_101",
        name = "Sportkanalen",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
        groupTitle = "Sport",
        sourceId = "xt",
        providerId = "101",
    )

    private val movie = Movie(
        id = "vod_501",
        name = "Testfilm",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
        groupTitle = "Action",
    )

    @Test
    fun `live streams are zapped with the fast profile`() {
        assertEquals(
            PlaybackProfile.ZAP,
            PlaybackRequests.live(source, channel).playbackProfile(),
        )
    }

    @Test
    fun `movies keep the stable profile`() {
        assertEquals(
            PlaybackProfile.STABLE,
            PlaybackRequests.movie(movie).playbackProfile(),
        )
    }

    @Test
    fun `a profile change keeps the same allocator`() {
        val control = ProfileLoadControl()
        val allocator = control.getAllocator()
        assertSame(allocator, control.getAllocator())

        control.profile = PlaybackProfile.ZAP

        assertEquals(PlaybackProfile.ZAP, control.profile)
        assertSame("the buffer memory must survive a profile change", allocator, control.getAllocator())

        control.profile = PlaybackProfile.STABLE

        assertEquals(PlaybackProfile.STABLE, control.profile)
        assertSame(allocator, control.getAllocator())
    }

    @Test
    fun `the zap profile starts before the stable one does`() {
        // The whole point of the zap profile: less media is required before the first frame.
        assertEquals(
            true,
            PlaybackProfile.ZAP.bufferForPlaybackMs < PlaybackProfile.STABLE.bufferForPlaybackMs,
        )
        assertEquals(
            true,
            PlaybackProfile.ZAP.minBufferMs < PlaybackProfile.STABLE.minBufferMs,
        )
        assertEquals(
            true,
            PlaybackProfile.ZAP.minBufferMs >= PlaybackProfile.ZAP.bufferForPlaybackMs,
        )
        assertEquals(
            true,
            PlaybackProfile.ZAP.maxBufferMs >= PlaybackProfile.ZAP.minBufferMs,
        )
    }
}
