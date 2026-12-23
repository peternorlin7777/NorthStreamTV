package com.northstream.tv.playback

import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.data.playback.PlaybackRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mute belongs to the player, not to the phone: the controller forwards it to the engine's own
 * setMuted, keeps the state, ignores calls after close and never resets it when the next stream
 * starts on the same player.
 */
class MytvMuteControllerTest {

    private class FakeEngine : PlaybackEngine {
        override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
        override val positionMs: Long = 0L
        override val durationMs: Long = 0L
        val mutedCalls = mutableListOf<Boolean>()
        var released = false

        override fun prepare(request: PlaybackRequest, startPositionMs: Long) {}
        override fun play() {}
        override fun pause() {}
        override fun seekTo(positionMs: Long) {}
        override fun selectAudioTrack(trackId: String) {}
        override fun selectTextTrack(trackId: String?) {}
        override fun onNetworkStatusChanged(availability: NetworkAvailability) {}
        override fun setMuted(muted: Boolean) {
            mutedCalls += muted
        }

        override fun retry() {}
        override fun clearNotice() {}
        override fun release() {
            released = true
        }
    }

    private val source = PlaylistSource(
        id = "xt_mute",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val channel = Channel(
        id = "xt_101",
        name = "Kanal",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/101.m3u8",
        groupTitle = "Sport",
        sourceId = "xt_mute",
    )

    @Test
    fun `setMuted updates the state and forwards to the engine`() {
        val engine = FakeEngine()
        val controller = PlaybackController(engine)

        assertFalse(controller.muted.value)

        controller.setMuted(true)
        assertTrue(controller.muted.value)
        controller.setMuted(false)
        assertFalse(controller.muted.value)
        assertEquals(listOf(true, false), engine.mutedCalls)
    }

    @Test
    fun `the mute choice stays when the next channel starts on the same player`() {
        val engine = FakeEngine()
        val controller = PlaybackController(engine)

        controller.setMuted(true)
        controller.start(PlaybackRequests.live(source, channel), resumePositionMs = 0L)

        assertTrue("starting a stream must not unmute the player", controller.muted.value)
        assertEquals(listOf(true), engine.mutedCalls)
    }

    @Test
    fun `a closed controller ignores later mute changes and close does not unmute`() {
        val engine = FakeEngine()
        val controller = PlaybackController(engine)

        controller.setMuted(true)
        controller.close(isLive = false, sink = { _, _ -> })
        assertTrue(engine.released)

        controller.setMuted(false)
        assertTrue("the player is gone; its mute state is not toggled after close", controller.muted.value)
        assertEquals("close must not send an unmute to the engine", listOf(true), engine.mutedCalls)
    }
}
