package com.northstream.tv.playback.internal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.PlaybackController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Mute on a real Media3 player: the controller must drive the ExoPlayer volume itself, not the
 * phone's audio stream, and a new stream on the same player must keep the chosen mute state.
 *
 * ExoPlayer requires every call (and reads of its properties) on the thread that built it, which
 * in the app is the main thread. The test therefore does all player work through runOnMainSync.
 */
@RunWith(AndroidJUnit4::class)
class MytvMuteInstrumentedTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val source = PlaylistSource(
        id = "xt_mute_device",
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
        sourceId = "xt_mute_device",
    )

    private fun onMain(block: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
    }

    private fun <T> onMainResult(block: () -> T): T {
        var result: T? = null
        var failure: Throwable? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            try {
                result = block()
            } catch (error: Throwable) {
                failure = error
            }
        }
        failure?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun volumeOnMain(engine: ExoPlaybackEngine): Float =
        onMainResult { engine.player.volume }

    @Test
    fun muteChangesTheRealPlayerVolumeAndRestoresIt() {
        val engine = onMainResult { ExoPlaybackEngine(context) }
        try {
            val controller = PlaybackController(engine)
            assertFalse(controller.muted.value)
            assertEquals(1f, volumeOnMain(engine), 0f)

            onMain { controller.setMuted(true) }
            assertTrue(controller.muted.value)
            assertEquals("muted must silence the player itself", 0f, volumeOnMain(engine), 0f)

            onMain { controller.setMuted(false) }
            assertFalse(controller.muted.value)
            assertEquals("unmute must restore full player volume", 1f, volumeOnMain(engine), 0f)
        } finally {
            onMain { engine.release() }
        }
    }

    @Test
    fun muteSurvivesTheNextStreamOnTheSamePlayer() {
        val engine = onMainResult { ExoPlaybackEngine(context) }
        try {
            val controller = PlaybackController(engine)
            onMain { controller.setMuted(true) }
            onMain { controller.start(PlaybackRequests.live(source, channel), resumePositionMs = 0L) }

            assertTrue("a channel change must not unmute the viewer", controller.muted.value)
            assertEquals(0f, volumeOnMain(engine), 0f)
        } finally {
            onMain { engine.release() }
        }
    }
}
