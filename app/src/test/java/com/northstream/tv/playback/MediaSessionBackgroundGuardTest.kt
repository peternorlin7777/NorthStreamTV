package com.northstream.tv.playback

import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.playback.internal.ExoPlaybackEngine
import com.northstream.tv.playback.internal.MediaSessionBridge
import com.northstream.tv.playback.internal.MediaSessionCommandPolicy
import com.northstream.tv.playback.internal.PlaybackCommandGuard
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
 * The background guard: what Android's media system may do while the app is not on screen, and which
 * of those actions were the viewer's own.
 *
 * The app plays inside its own activity, so a system command that arrives in the background must be
 * able to pause but never to start audio nothing on screen can stop. A pause the viewer made out
 * there is their own pause, and returning to the app must not undo it - while a plain system pause
 * (leaving the app) keeps resuming exactly as before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MediaSessionBackgroundGuardTest {

    private val context = RuntimeEnvironment.getApplication()

    /** The app's lifecycle state, flipped by a test exactly as the platform would flip it. */
    private var foreground = true

    /** What the session tells the controller when the viewer pauses outside the app. */
    private val pauses = ViewerPauseRequests()

    private val created = mutableListOf<MediaSessionBridge>()

    private val movie = Movie(
        id = "vod_501",
        name = "Testfilm",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/501.mp4",
        groupTitle = "Action",
    )

    @After
    fun releaseSessions() {
        created.forEach { it.release() }
    }

    /** A session with the guard in front of exactly this player. */
    private fun bridge(player: Player): MediaSessionBridge =
        MediaSessionBridge(
            context = context,
            player = player,
            sessionActivity = null,
            isAppForeground = { foreground },
            onViewerPause = { pauses.record() },
        ).also { created += it }

    private fun player(): RecordingPlayer = RecordingPlayer(Looper.getMainLooper())

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** A real controller, connected the way Android's own media controls connect. */
    private fun connect(bridge: MediaSessionBridge): MediaController {
        val future = MediaController.Builder(context, bridge.session.token).buildAsync()
        idle()
        assertTrue("the controller must connect to the session", future.isDone)
        return future.get(1, TimeUnit.SECONDS)
    }

    private fun engineWith(
        player: RecordingPlayer,
        bridges: MutableList<MediaSessionBridge>,
    ): ExoPlaybackEngine = ExoPlaybackEngine(
        context,
        playerFactory = { player },
        sessionFactory = { p -> bridge(p).also { bridges += it } },
    )

    /** An engine, its controller and the system controller, with the stream already playing. */
    private fun playingScreen(player: RecordingPlayer): Pair<PlaybackController, MediaController> {
        val bridges = mutableListOf<MediaSessionBridge>()
        val engine = engineWith(player, bridges)
        val controller = PlaybackController(engine, pauses)
        controller.start(PlaybackRequests.movie(movie), 0L)
        idle()
        return controller to connect(bridges.single())
    }

    /** A media-button press, exactly as the platform hands it to the session. */
    private fun button(keyCode: Int, action: Int = KeyEvent.ACTION_DOWN): Intent =
        Intent(Intent.ACTION_MEDIA_BUTTON)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(action, keyCode))

    @Test
    fun `play from the system reaches the player while the app is in the foreground`() {
        val player = player()
        val controller = connect(bridge(player))

        controller.play()
        idle()

        assertEquals(
            "a system play must reach the existing player while the viewer is in the app",
            true,
            player.playWhenReadyCalls.lastOrNull(),
        )
        assertTrue(player.playWhenReady)
    }

    @Test
    fun `play from the system is refused while the app is in the background`() {
        val player = player()
        val controller = connect(bridge(player))
        foreground = false

        controller.play()
        idle()

        assertTrue(
            "a refused command must never reach the player",
            player.playWhenReadyCalls.isEmpty(),
        )
        assertFalse("audio must not start in the background", player.playWhenReady)
    }

    @Test
    fun `a refused play leaves playWhenReady exactly as it was`() {
        val player = player()
        val controller = connect(bridge(player))
        val before = player.playWhenReady
        foreground = false

        controller.play()
        idle()

        assertEquals("nothing may be queued that could start later", before, player.playWhenReady)
        assertTrue(player.playWhenReadyCalls.isEmpty())
    }

    @Test
    fun `pause from the system works while the app is in the background`() {
        val player = player()
        val controller = connect(bridge(player))
        controller.play()
        idle()

        foreground = false
        controller.pause()
        idle()

        assertEquals(
            "a pause must still reach the player in the background",
            listOf(true, false),
            player.playWhenReadyCalls,
        )
        assertFalse(player.playWhenReady)
    }

    @Test
    fun `a pause from the media controls while playing is recorded`() {
        val player = player()
        val (_, systemController) = playingScreen(player)
        foreground = false

        systemController.pause()
        idle()

        assertEquals("the viewer's pause must be remembered", 1, pauses.count)
        assertFalse(player.playWhenReady)
    }

    @Test
    fun `the pause key counts as a viewer pause, a play-pause key only while playing`() {
        assertTrue(
            "the pause button always means a pause",
            MediaSessionCommandPolicy.isPauseKeyEvent(button(KeyEvent.KEYCODE_MEDIA_PAUSE), false),
        )
        assertTrue(
            "the toggle pauses a player that is playing",
            MediaSessionCommandPolicy.isPauseKeyEvent(button(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), true),
        )
        assertFalse(
            "the toggle on a paused player asks to play, and must not count as a pause",
            MediaSessionCommandPolicy.isPauseKeyEvent(button(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), false),
        )
        assertFalse(
            "a play button is never a pause",
            MediaSessionCommandPolicy.isPauseKeyEvent(button(KeyEvent.KEYCODE_MEDIA_PLAY), true),
        )
        assertFalse(
            "only the press is acted on",
            MediaSessionCommandPolicy.isPauseKeyEvent(
                button(KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.ACTION_UP),
                false,
            ),
        )
    }

    @Test
    fun `a pause key press is recorded and still handed to Media3`() {
        val player = player()
        val session = bridge(player)
        val controller = connect(session)
        val guard = PlaybackCommandGuard(
            player = player,
            isAppForeground = { false },
            onViewerPause = { pauses.record() },
        )

        val handled = guard.onMediaButtonEvent(
            session.session,
            session.session.connectedControllers.first(),
            button(KeyEvent.KEYCODE_MEDIA_PAUSE),
        )

        assertFalse("the guard only observes, it does not consume the key", handled)
        assertEquals("the pause must be remembered", 1, pauses.count)
        controller.release()
    }

    @Test
    fun `the background policy names exactly what may run`() {
        val refusedInBackground = listOf(
            Player.COMMAND_PREPARE,
            Player.COMMAND_SET_MEDIA_ITEM,
            Player.COMMAND_CHANGE_MEDIA_ITEMS,
            Player.COMMAND_SET_SPEED_AND_PITCH,
        )
        val allowedInBackground = listOf(
            Player.COMMAND_STOP,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SET_VOLUME,
        )

        refusedInBackground.forEach {
            assertFalse("command $it must not run in the background", MediaSessionCommandPolicy.isAllowed(it, false, false))
        }
        allowedInBackground.forEach {
            assertTrue("command $it cannot start playback", MediaSessionCommandPolicy.isAllowed(it, false, false))
        }
        // In the foreground the guard adds nothing: the session offers what it always did.
        (refusedInBackground + allowedInBackground + Player.COMMAND_PLAY_PAUSE).forEach {
            assertTrue("command $it must run in the foreground", MediaSessionCommandPolicy.isAllowed(it, true, false))
        }
    }

    @Test
    fun `returning to the app does not start a playback the viewer paused`() {
        val player = player()
        val (controller, systemController) = playingScreen(player)

        // The viewer pauses in the app, leaves, a system play is refused, the viewer comes back.
        controller.togglePlay()
        idle()
        assertEquals("the tap should pause", false, player.playWhenReadyCalls.last())

        controller.onBackground()
        foreground = false
        systemController.play()
        idle()
        controller.onForeground()
        idle()

        assertFalse("a viewer pause must never be undone", player.playWhenReady)
        assertEquals(false, player.playWhenReadyCalls.last())
    }

    @Test
    fun `a pause the system caused still resumes when the app comes back`() {
        val player = player()
        val (controller, systemController) = playingScreen(player)

        // Leaving the app pauses playback exactly as before; the refused play must not change that.
        controller.onBackground()
        foreground = false
        systemController.play()
        idle()

        assertFalse("audio must stay off in the background", player.playWhenReady)
        assertEquals(false, player.playWhenReadyCalls.last())

        foreground = true
        controller.onForeground()
        idle()

        assertEquals("the system pause keeps working as it always did", true, player.playWhenReady)
    }

    @Test
    fun `a viewer pause from the media controls is not undone by returning`() {
        val player = player()
        val (controller, _) = playingScreen(player)

        // HOME: the app pauses playback itself, exactly as before.
        controller.onBackground()
        foreground = false
        idle()
        assertEquals(false, player.playWhenReadyCalls.last())

        // Then the viewer presses pause on the lock screen. The player is already paused, so nothing
        // changes - but the request is theirs, and it outranks the automatic resume. The key itself
        // is recognised by `a pause key press is recorded and still handed to Media3`; here the
        // bookkeeping the controller reads is what is under test.
        pauses.record()
        idle()

        foreground = true
        controller.onForeground()
        idle()

        assertFalse("the viewer's own pause must survive returning", player.playWhenReady)
        assertEquals(false, player.playWhenReadyCalls.last())
    }

    @Test
    fun `a viewer pause that arrives before the app stops is not undone either`() {
        val player = player()
        val (controller, systemController) = playingScreen(player)

        // The activity is paused (another app is on screen) but ON_STOP has not reached the
        // controller yet, so this pause still finds a playing player and really pauses it.
        foreground = false
        systemController.pause()
        idle()
        assertFalse(player.playWhenReady)
        assertEquals("the pause is the viewer's", 1, pauses.count)

        controller.onBackground()
        idle()

        foreground = true
        controller.onForeground()
        idle()

        assertFalse("nothing may start playback on return", player.playWhenReady)
        assertEquals(false, player.playWhenReadyCalls.last())
    }
}
