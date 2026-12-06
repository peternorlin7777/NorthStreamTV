package com.northstream.tv.playback

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.northstream.tv.R
import com.northstream.tv.playback.internal.ArtworkLoader
import com.northstream.tv.playback.internal.MediaSessionBridge
import com.northstream.tv.playback.internal.PlaybackNotification
import androidx.media3.session.MediaStyleNotificationHelper
import com.northstream.tv.ui.RecordingPlayer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/**
 * Android's media notification: what it shows, how it follows playback, and that it is one
 * notification that goes away with the session.
 *
 * The notification is posted by the app itself (there is no service), tied to the real session, and
 * its controls go back through that session - so the background guard applies to them exactly as it
 * does to a lock-screen button.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MediaSessionNotificationTest {

    private val context = RuntimeEnvironment.getApplication()

    private val manager: NotificationManager =
        context.getSystemService(NotificationManager::class.java)

    private val posted = shadowOf(manager)

    /** The app's state, flipped by a test as the platform would flip it. */
    private var foreground = true

    private val pauses = ViewerPauseRequests()

    private val artwork = FakeArtworkLoader()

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
        onViewerPause = { pauses.record() },
        artworkLoader = artwork,
    ).also { created += it }

    private fun notification(): Notification? = posted.getNotification(PlaybackNotification.NOTIFICATION_ID)

    /** A stream with the metadata the engine puts on the player. */
    private fun mediaItem(title: String, subtitle: String, poster: String? = null): MediaItem =
        MediaItem.Builder()
            .setMediaId(title)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(subtitle)
                    .apply { poster?.let { setArtworkUri(Uri.parse(it)) } }
                    .build(),
            )
            .build()

    private fun RecordingPlayer.show(item: MediaItem) {
        setMediaItem(item)
        play()
        publishState()
    }

    private fun text(notification: Notification, key: String): String =
        notification.extras.getCharSequence(key).toString()

    /**
     * The poster a notification carries. It travels in the extras - the bitmap SystemUI draws - and
     * `getLargeIcon()` does not surface it under Robolectric.
     */
    private fun bigIcon(notification: Notification): Any? =
        notification.extras.get(Notification.EXTRA_LARGE_ICON)

    @Test
    fun `a notification appears when playback starts`() {
        val player = player()
        bridge(player)
        assertNull("nothing is playing yet", notification())

        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))

        assertNotNull("starting a stream must post the media notification", notification())
    }

    @Test
    fun `the notification shows the stream's title and subtitle`() {
        val player = player()
        bridge(player)

        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))

        val notification = notification()!!
        assertEquals("Big Buck Bunny", text(notification, Notification.EXTRA_TITLE))
        assertEquals("Demo – HLS", text(notification, Notification.EXTRA_TEXT))
    }

    @Test
    fun `the notification carries the session's token for the lock screen`() {
        val player = player()
        val bridge = bridge(player)
        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))

        // What Android reads to attach the notification to a media session - the same token the
        // quick-settings player and the lock screen use.
        val token = MediaStyleNotificationHelper.MediaStyle.getSessionToken(notification()!!)

        assertEquals("the notification must point at this app's session", bridge.session.token, token)
    }

    @Test
    fun `pause and play change the notification's control`() {
        val player = player()
        bridge(player)
        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))
        assertEquals(
            context.getString(R.string.notification_action_pause),
            notification()!!.actions.single().title.toString(),
        )

        player.pause()
        player.publishState()
        assertEquals(
            "a paused stream offers to resume",
            context.getString(R.string.notification_action_play),
            notification()!!.actions.single().title.toString(),
        )

        player.play()
        player.publishState()
        assertEquals(
            context.getString(R.string.notification_action_pause),
            notification()!!.actions.single().title.toString(),
        )
    }

    @Test
    fun `a content change replaces the metadata and drops the old poster`() {
        artwork.bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val player = player()
        bridge(player)

        player.show(mediaItem("Film A", "Action", poster = "https://panel.example/a.jpg"))
        val first = notification()!!
        assertEquals("Film A", text(first, Notification.EXTRA_TITLE))
        assertEquals(listOf("https://panel.example/a.jpg"), artwork.requested)
        assertNotNull("the poster of the first film is shown", bigIcon(first))

        player.show(mediaItem("Film B", "Drama"))
        val second = notification()!!
        assertEquals("Film B", text(second, Notification.EXTRA_TITLE))
        assertEquals("Drama", text(second, Notification.EXTRA_TEXT))
        assertNull("no poster of the previous film may survive", bigIcon(second))
    }

    @Test
    fun `a stream without a poster is shown without one`() {
        val player = player()
        bridge(player)

        player.show(mediaItem("Film ohne poster", "Action"))

        val notification = notification()!!
        assertNull(bigIcon(notification))
        assertTrue("nothing may be loaded for a missing poster", artwork.requested.isEmpty())
    }

    @Test
    fun `the notification is removed when the player closes`() {
        val player = player()
        val bridge = bridge(player)
        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))
        assertNotNull(notification())

        bridge.release()

        assertNull("a closed player must leave no notification", notification())
    }

    @Test
    fun `a paused stream keeps its notification but a finished one does not`() {
        val player = player()
        bridge(player)
        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))

        player.pause()
        player.publishState()
        assertNotNull("a paused notification must stay so the viewer can resume", notification())

        player.finish()
        assertNull("a finished film has nothing to resume", notification())
    }

    @Test
    fun `repeated updates and a release leave exactly one then none`() {
        val player = player()
        val bridge = bridge(player)
        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))

        repeat(5) { player.publishState() }

        assertEquals("one notification id, never a second", 1, posted.size())

        bridge.release()

        assertEquals(0, posted.size())
    }

    @Test
    fun `the notification's pause is the viewer's pause`() {
        val player = player()
        val bridge = bridge(player)
        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))
        shadowOf(Looper.getMainLooper()).idle()

        bridge.notification.onAction(PlaybackNotification.ACTION_PAUSE)
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(player.playWhenReady)
        assertTrue("the pause must be recorded as the viewer's", pauses.count >= 1)
    }

    @Test
    fun `the background guard covers the notification's play`() {
        val player = player()
        val bridge = bridge(player)
        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))
        shadowOf(Looper.getMainLooper()).idle()

        bridge.notification.onAction(PlaybackNotification.ACTION_PAUSE)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(player.playWhenReady)

        foreground = false
        val callsBefore = player.playWhenReadyCalls.size
        bridge.notification.onAction(PlaybackNotification.ACTION_PLAY)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            "a play from the notification must be refused in the background",
            callsBefore,
            player.playWhenReadyCalls.size,
        )
        assertFalse(player.playWhenReady)
    }

    @Test
    fun `a control press arrives from the notification's own broadcast`() {
        val player = player()
        val bridge = bridge(player)
        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))
        shadowOf(Looper.getMainLooper()).idle()

        context.sendBroadcast(
            Intent(PlaybackNotification.ACTION_PAUSE).setPackage(context.packageName),
        )
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse("the broadcast control must reach the session", player.playWhenReady)
        assertTrue(bridge.isReleased.not())
    }

    @Test
    fun `a release before the controller connects keeps nothing`() {
        val bridge = bridge(player())

        // The player screen closes while the connection to the session is still in flight. The
        // callback that arrives afterwards must not resurrect a controller for a notification that
        // is already gone.
        bridge.release()
        shadowOf(Looper.getMainLooper()).idle()

        assertNull("a released notification must not keep a controller", bridge.notification.controller)
    }

    @Test
    fun `a controller that connects after the release is released at once`() {
        val player = player()
        val bridge = bridge(player)
        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull("the notification's own controller connects normally", bridge.notification.controller)

        // A controller that is alive when the notification goes away and is handed over afterwards.
        val future = MediaController.Builder(context, bridge.session.token).buildAsync()
        shadowOf(Looper.getMainLooper()).idle()
        val late = future.get(1, TimeUnit.SECONDS)
        assertTrue("the late controller must be connected first", late.isConnected)

        bridge.notification.release()
        assertNull(bridge.notification.controller)
        bridge.notification.onControllerConnected(late)

        assertFalse(
            "a controller that arrives after the release must be released on the spot",
            late.isConnected,
        )
        assertNull("and it must not be kept", bridge.notification.controller)
    }

    @Test
    fun `an ordinary connection is kept and released with the notification`() {
        val player = player()
        val bridge = bridge(player)
        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))
        shadowOf(Looper.getMainLooper()).idle()

        val connected = bridge.notification.controller
        assertNotNull("a control needs a connected controller", connected)
        assertTrue(connected!!.isConnected)

        bridge.release()
        shadowOf(Looper.getMainLooper()).idle()

        assertNull("the release must clear the controller", bridge.notification.controller)
        assertFalse("and release it", connected.isConnected)
    }

    @Test
    fun `repeated release calls stay safe`() {
        val player = player()
        val bridge = bridge(player)
        player.show(mediaItem("Big Buck Bunny", "Demo – HLS"))
        shadowOf(Looper.getMainLooper()).idle()

        bridge.notification.release()
        bridge.notification.release()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(bridge.notification.controller)

        val future = MediaController.Builder(context, bridge.session.token).buildAsync()
        shadowOf(Looper.getMainLooper()).idle()
        val late = future.get(1, TimeUnit.SECONDS)
        bridge.notification.onControllerConnected(late)
        bridge.notification.onControllerConnected(late)

        assertFalse("a doubly handed-over controller is released too", late.isConnected)
        assertNull(bridge.notification.controller)
    }

    private class FakeArtworkLoader : ArtworkLoader {
        val requested = mutableListOf<String>()
        var bitmap: Bitmap? = null

        override fun load(url: String, onLoaded: (Bitmap?) -> Unit) {
            requested += url
            onLoaded(bitmap)
        }
    }
}
