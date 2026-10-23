package com.northstream.tv.ui

import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequests
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Live zapping keeps the provider's channel order and wraps at both ends. */
class PlaybackSessionTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val channels = listOf(
        Channel(
            id = "xt_101",
            name = "Ettan",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
            sourceId = "xt",
            providerId = "101",
        ),
        Channel(
            id = "xt_102",
            name = "Tvåan",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/102.m3u8",
            sourceId = "xt",
            providerId = "102",
        ),
        Channel(
            id = "xt_103",
            name = "Trea",
            streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/103.m3u8",
            sourceId = "xt",
            providerId = "103",
        ),
    )

    private fun session(index: Int) = PlaybackSession(
        request = PlaybackRequests.live(source, channels[index]),
        sourceId = "xt",
        liveSource = source,
        liveChannels = channels,
        liveIndex = index,
    )

    @Test
    fun `next and previous follow the provider order`() {
        assertEquals("Tvåan", session(0).channelAfter(1)?.name)
        assertEquals("Ettan", session(1).channelAfter(-1)?.name)
    }

    @Test
    fun `zapping wraps at both ends`() {
        assertEquals("Ettan", session(2).channelAfter(1)?.name)
        assertEquals("Trea", session(0).channelAfter(-1)?.name)
    }

    @Test
    fun `a session without a channel list cannot zap`() {
        val movieLike = PlaybackSession(
            request = PlaybackRequests.live(source, channels[0]),
            sourceId = "xt",
        )

        assertFalse(movieLike.canZap)
        assertNull(movieLike.channelAfter(1))
    }

    @Test
    fun `a single channel session is not treated as zappable`() {
        val single = PlaybackSession(
            request = PlaybackRequests.live(source, channels[0]),
            sourceId = "xt",
            liveSource = source,
            liveChannels = listOf(channels[0]),
            liveIndex = 0,
        )

        assertFalse(single.canZap)
        assertNull(single.channelAfter(1))
    }

    @Test
    fun `live requests carry the channel content key and no resume position`() {
        val request = PlaybackRequests.live(source, channels[1])

        assertTrue(request.isLive)
        assertEquals("live:xt_102", request.contentKey)
        assertNull(request.seriesProviderId)
    }
}
