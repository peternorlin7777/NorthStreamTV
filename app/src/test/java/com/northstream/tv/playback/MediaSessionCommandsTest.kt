package com.northstream.tv.playback

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.northstream.tv.playback.internal.MediaSessionBridge
import com.northstream.tv.ui.RecordingPlayer
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * What Android's media controls are offered.
 *
 * The app plays one stream at a time and cannot skip to a previous or next item, so those commands
 * must never reach a controller: Android draws a button for every command it is offered, and a
 * previous/next button in the lock screen or the quick-settings player that does nothing is worse
 * than no button at all. Play/pause and the seeks that really work stay.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MediaSessionCommandsTest {

    private val context = RuntimeEnvironment.getApplication()

    private var foreground = true

    private val created = mutableListOf<MediaSessionBridge>()

    @After
    fun releaseSessions() {
        created.forEach { it.release() }
    }

    private fun player(): RecordingPlayer = RecordingPlayer(Looper.getMainLooper())

    private fun bridge(player: Player): MediaSessionBridge = MediaSessionBridge(
        context = context,
        player = player,
        sessionActivity = null,
        isAppForeground = { foreground },
        onViewerPause = {},
    ).also { created += it }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun connect(bridge: MediaSessionBridge): MediaController {
        val future = MediaController.Builder(context, bridge.session.token).buildAsync()
        idle()
        assertTrue("the controller must connect", future.isDone)
        return future.get(1, TimeUnit.SECONDS)
    }

    private fun RecordingPlayer.withStream() {
        setMediaItem(MediaItem.fromUri("http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4"))
        publishState()
    }

    @Test
    fun `a controller is not offered previous or next`() {
        val commands = connect(bridge(player())).availableCommands

        assertFalse("seekToNext", commands.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertFalse("seekToNextMediaItem", commands.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
        assertFalse("seekToPrevious", commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertFalse("seekToPreviousMediaItem", commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
    }

    @Test
    fun `only the session's view of the player is restricted`() {
        val player = player()
        val bridge = bridge(player)
        val sessionPlayer = bridge.session.player

        assertFalse(
            "the session must not report a next item",
            sessionPlayer.availableCommands.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM),
        )
        assertFalse(sessionPlayer.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))

        // The engine's player is untouched: the app's own UI and its channel keys keep working.
        assertTrue(player.availableCommands.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
        assertTrue(player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))
    }

    @Test
    fun `play, pause and the working seeks stay available`() {
        val commands = connect(bridge(player())).availableCommands

        assertTrue("play and pause are the one control the notification offers", commands.contains(Player.COMMAND_PLAY_PAUSE))
        assertTrue("seeking inside the stream works", commands.contains(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
        assertTrue(commands.contains(Player.COMMAND_SEEK_BACK))
        assertTrue(commands.contains(Player.COMMAND_SEEK_FORWARD))
        assertTrue(commands.contains(Player.COMMAND_SEEK_TO_DEFAULT_POSITION))
    }

    @Test
    fun `skipping never reaches the player`() {
        val player = player()
        val controller = connect(bridge(player))
        player.withStream()
        val seeksBefore = player.seekPositions.size

        // A controller can call these regardless; the session must not forward them.
        runCatching { controller.seekToNext() }
        runCatching { controller.seekToPrevious() }
        idle()

        assertEquals("the player may not be asked to skip", seeksBefore, player.seekPositions.size)
    }

    @Test
    fun `play and pause still work through the session`() {
        val player = player()
        val controller = connect(bridge(player))
        player.withStream()

        controller.play()
        idle()
        assertEquals(true, player.playWhenReadyCalls.lastOrNull())

        controller.pause()
        idle()
        assertEquals(false, player.playWhenReadyCalls.last())
    }

    @Test
    fun `the background guard still refuses a play`() {
        val player = player()
        val controller = connect(bridge(player))
        player.withStream()
        foreground = false
        val callsBefore = player.playWhenReadyCalls.size

        controller.play()
        idle()

        assertEquals(
            "a play in the background must not reach the player",
            callsBefore,
            player.playWhenReadyCalls.size,
        )
        assertFalse(player.playWhenReady)
    }
}
