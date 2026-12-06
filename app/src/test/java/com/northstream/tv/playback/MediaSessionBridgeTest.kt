package com.northstream.tv.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.northstream.tv.MainActivity
import com.northstream.tv.playback.internal.ExoPlaybackEngine
import com.northstream.tv.playback.internal.MediaSessionBridge
import com.northstream.tv.ui.RecordingPlayer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/**
 * The session that couples the existing player to Android's media system: one session per player,
 * around the same player instance, released first when the player screen closes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MediaSessionBridgeTest {

    private val context = RuntimeEnvironment.getApplication()

    /**
     * Media3 allows one session per package and id (the default id is empty), and keeps it
     * registered until it is released. Every session a test creates is released afterwards, so one
     * test can never leave a session that makes the next one fail.
     */
    private val created = mutableListOf<MediaSessionBridge>()

    @After
    fun releaseSessions() {
        created.forEach { it.release() }
    }

    /**
     * [foreground] is spelled out instead of using the production default: these tests are about the
     * session itself and must not depend on the process lifecycle.
     */
    private fun bridge(
        player: Player,
        sessionActivity: PendingIntent? = null,
        foreground: () -> Boolean = { true },
    ): MediaSessionBridge =
        MediaSessionBridge(context, player, sessionActivity, foreground).also { created += it }

    private fun player(): RecordingPlayer = RecordingPlayer(Looper.getMainLooper())

    private fun engineWith(
        player: RecordingPlayer,
        bridges: MutableList<MediaSessionBridge>,
    ): ExoPlaybackEngine = ExoPlaybackEngine(
        context,
        playerFactory = { player },
        sessionFactory = { p ->
            bridge(p).also { bridges += it }
        },
    )

    @Test
    fun `the session plays through exactly the engine's player`() {
        val player = player()

        val bridge = bridge(player)

        // The session wraps a view of the engine's player, so a play asked of the session must
        // arrive at that player - a second player would take the audio and the surface away.
        bridge.session.player.play()
        assertEquals(listOf(true), player.playWhenReadyCalls)
        assertNotNull("the session must be created", bridge.session.getId())
        assertFalse(bridge.isReleased)
    }

    @Test
    fun `the engine creates one session around its own player`() {
        val player = player()
        val bridges = mutableListOf<MediaSessionBridge>()

        engineWith(player, bridges)

        assertEquals(1, bridges.size)
        bridges.single().session.player.play()
        assertEquals("the session must drive the engine's player", listOf(true), player.playWhenReadyCalls)
    }

    @Test
    fun `the session opens the app when it is tapped`() {
        val player = player()
        val activity = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )

        val bridge = bridge(player, activity)

        assertEquals(activity, bridge.session.sessionActivity)
    }

    @Test
    fun `play and pause from the system reach the same player`() {
        val player = player()
        val bridge = bridge(player)
        val controller = connect(bridge)

        controller.play()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("a system play must start the existing player", true, player.playWhenReadyCalls.last())

        controller.pause()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("a system pause must pause the existing player", false, player.playWhenReadyCalls.last())

        controller.release()
    }

    @Test
    fun `the engine releases the session before it stops the player`() {
        val player = player()
        val bridges = mutableListOf<MediaSessionBridge>()
        val engine = engineWith(player, bridges)
        val bridge = bridges.single()
        var sessionReleasedWhenPlayerStops: Boolean? = null
        player.onStop = { sessionReleasedWhenPlayerStops = bridge.isReleased }

        engine.release()

        assertEquals("the session must go first", true, sessionReleasedWhenPlayerStops)
        assertTrue(bridge.isReleased)
        assertTrue(player.releaseCalled)
    }

    @Test
    fun `a double release is harmless`() {
        val player = player()
        val bridges = mutableListOf<MediaSessionBridge>()
        val engine = engineWith(player, bridges)
        val bridge = bridges.single()

        engine.release()
        engine.release()
        bridge.release()

        assertTrue(bridge.isReleased)
        assertEquals("the player must be stopped and released exactly once", 1, player.releaseCalls)
    }

    @Test
    fun `no session is left behind when the player screen closes`() {
        val player = player()
        val bridges = mutableListOf<MediaSessionBridge>()
        val engine = engineWith(player, bridges)
        val closed = bridges.single()

        engine.release()

        assertTrue("the closed session must be released", closed.isReleased)
        // A fresh player screen gets a session of its own; the closed one is not reused.
        val fresh = player()
        val freshBridges = mutableListOf<MediaSessionBridge>()
        engineWith(fresh, freshBridges)
        assertFalse(freshBridges.single().isReleased)
        freshBridges.single().session.player.play()
        assertEquals("the new session must drive the new engine's player", listOf(true), fresh.playWhenReadyCalls)
        assertFalse(closed === freshBridges.single())
        freshBridges.single().release()
    }

    /** A real controller, connected to the session the way Android's own media controls connect. */
    private fun connect(bridge: MediaSessionBridge): MediaController {
        val future = MediaController.Builder(context, bridge.session.token).buildAsync()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("the controller must connect to the session", future.isDone)
        return future.get(1, TimeUnit.SECONDS)
    }
}
