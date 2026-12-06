package com.northstream.tv.playback

import com.northstream.tv.data.playback.PlaybackRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The controller's rules for absolute seeking (phase 10.14).
 *
 * The rail may only ever ask a VOD stream with a known duration to seek, the target may never leave
 * the media, and a target close to the end must stop short of it. These tests talk to a stub engine
 * so they assert the rule itself, not ExoPlayer.
 */
class PlaybackSeekTest {

    private class StubEngine(
        private val duration: Long,
        position: Long = 0L,
    ) : PlaybackEngine {

        private val mutable = MutableStateFlow(
            PlaybackState(status = PlaybackStatus.READY, isPlaying = true),
        )
        override val state: StateFlow<PlaybackState> = mutable
        override var positionMs: Long = position
        override val durationMs: Long get() = duration

        val seeks = mutableListOf<Long>()
        var released = false

        override fun prepare(request: PlaybackRequest, startPositionMs: Long) = Unit
        override fun play() = Unit
        override fun pause() = Unit

        override fun seekTo(positionMs: Long) {
            seeks += positionMs
            this.positionMs = positionMs
        }

        override fun selectAudioTrack(trackId: String) = Unit
        override fun selectTextTrack(trackId: String?) = Unit
        override fun onNetworkStatusChanged(availability: NetworkAvailability) = Unit
        override fun retry() = Unit
        override fun clearNotice() = Unit

        override fun release() {
            released = true
        }
    }

    private fun controller(duration: Long, position: Long = 0L): Pair<PlaybackController, StubEngine> {
        val engine = StubEngine(duration, position)
        return PlaybackController(engine) to engine
    }

    @Test
    fun `an absolute seek reaches the engine once`() {
        val (controller, engine) = controller(duration = 7_200_000L, position = 60_000L)

        assertTrue(controller.seekTo(90_000L))

        assertEquals(listOf(90_000L), engine.seeks)
    }

    @Test
    fun `a seek to the very start is allowed`() {
        val (controller, engine) = controller(duration = 7_200_000L, position = 600_000L)

        assertTrue(controller.seekTo(0L))

        assertEquals(listOf(0L), engine.seeks)
    }

    @Test
    fun `a seek past the end stops one second before it`() {
        val (controller, engine) = controller(duration = 7_200_000L)

        assertTrue(controller.seekTo(9_999_999L))

        assertEquals(
            "the film must not be finished by a seek to the edge",
            listOf(7_199_000L),
            engine.seeks,
        )
    }

    @Test
    fun `a negative seek is clamped to the start`() {
        val (controller, engine) = controller(duration = 7_200_000L, position = 120_000L)

        assertTrue(controller.seekTo(-5_000L))

        assertEquals(listOf(0L), engine.seeks)
    }

    @Test
    fun `a stream with no known length is refused without touching the engine`() {
        val (controller, engine) = controller(duration = 0L)

        assertFalse(controller.seekTo(60_000L))

        assertTrue("a live stream must never be seeked", engine.seeks.isEmpty())
    }

    @Test
    fun `a negative duration is refused without touching the engine`() {
        val (controller, engine) = controller(duration = -1L)

        assertFalse(controller.seekTo(60_000L))

        assertTrue(engine.seeks.isEmpty())
    }

    @Test
    fun `repeated seeks keep their order and never accumulate`() {
        val (controller, engine) = controller(duration = 7_200_000L)
        val targets = listOf(10_000L, 20_000L, 30_000L, 40_000L, 50_000L, 60_000L, 70_000L, 80_000L, 90_000L, 100_000L)

        targets.forEach { controller.seekTo(it) }

        assertEquals(targets, engine.seeks)
    }

    @Test
    fun `a closed controller seeks nothing`() {
        val (controller, engine) = controller(duration = 7_200_000L)
        controller.close(isLive = false) { _, _ -> }

        assertFalse(controller.seekTo(60_000L))

        assertTrue(engine.seeks.isEmpty())
        assertTrue(engine.released)
    }
}
