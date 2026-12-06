package com.northstream.tv.playback.internal

import android.app.PendingIntent
import android.content.Context
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import com.northstream.tv.playback.AppForeground

/**
 * Android's media system, connected to the player this app already owns.
 *
 * It owns exactly **one** [MediaSession], built around the *same* [Player] the player screen
 * already plays through. It never creates a player: a second player would take the audio focus, the
 * surface and the position away from the one the overlay controls.
 *
 * The session's life is tied to the engine's own closing path: the engine releases the bridge
 * *before* it stops and releases the player, because Media3 requires the session to be released
 * first (releasing the session removes its listeners from the player but does not release the
 * player itself).
 *
 * The session accepts commands only while the app is on screen: [PlaybackCommandGuard] refuses a
 * request that would start playback when the app is in the background, and always lets a pause
 * through. Nothing about the player's own rules changes - audio focus, reconnects and the closing
 * path stay exactly as they were.
 *
 * The session's media notification ([PlaybackNotification]) lives here too, because its life is the
 * session's: posted while there is a stream, removed with the session. It reads the session token
 * from this very session, which is what puts it on the lock screen and in the quick-settings media
 * player.
 *
 * Deliberately not here, by design:
 *
 * - no `MediaSessionService` and no background service - playback stays inside the activity,
 * - no background playback: the guard refuses to start one.
 *
 * Media3 allows one session per package and id (its default id is empty) and keeps it
 * registered until it is released, so exactly one player screen may live at a time - which is
 * already true: the app never composes two players at once.
 *
 * @param context only used to register the session; the session keeps no reference to an activity.
 * @param player the existing player instance, never a new one.
 * @param sessionActivity what a lock-screen or assistant tap opens. `null` only in tests, because a
 * `PendingIntent` here would point at an activity the engine must not know about.
 * @param isAppForeground whether the app is on screen; see [PlaybackCommandGuard]. Production reads
 * the process lifecycle through [com.northstream.tv.playback.AppForeground].
 * @param onViewerPause called for every pause the viewer asked for outside the app, so returning to
 * the app cannot undo it.
 */
internal class MediaSessionBridge(
    context: Context,
    player: Player,
    sessionActivity: PendingIntent? = null,
    isAppForeground: () -> Boolean = { AppForeground.isForeground },
    onViewerPause: () -> Unit = {},
    artworkLoader: ArtworkLoader = CoilArtworkLoader(context),
) {

    /**
     * The player as the session sees it: the engine's own player, reporting a smaller command set.
     *
     * Media3 1.4.1 builds the `PlaybackStateCompat` that the lock screen and the quick-settings
     * media player draw their buttons from out of the *player's* commands - not out of what one
     * controller was granted - so the place to stop Android from drawing a previous/next button is
     * the player the session wraps. This is a view, not a change to the player: the engine keeps
     * every command it had, and so does the app's own UI, which never goes through the session.
     */
    private val sessionPlayer: Player = object : ForwardingPlayer(player) {
        override fun getAvailableCommands(): Player.Commands =
            MediaSessionCommandPolicy.OFFERED_COMMANDS

        override fun isCommandAvailable(command: Int): Boolean =
            MediaSessionCommandPolicy.OFFERED_COMMANDS.contains(command)
    }

    val session: MediaSession = MediaSession.Builder(context, sessionPlayer)
        .apply { sessionActivity?.let { setSessionActivity(it) } }
        .setCallback(PlaybackCommandGuard(player, isAppForeground, onViewerPause))
        .build()

    /** Android's media notification, tied to [session]; removed with it. */
    internal val notification = PlaybackNotification(
        context = context,
        session = session,
        player = player,
        sessionActivity = sessionActivity,
        onViewerPause = onViewerPause,
        artworkLoader = artworkLoader,
    )

    private var released = false

    /** True once [release] has run. Media3's own flag is not visible to the app. */
    internal val isReleased: Boolean get() = released

    /**
     * Releases the session exactly once and disconnects every connected controller.
     *
     * A second call is a no-op, exactly like the engine's own release: the X button, the back
     * gesture and leaving the composition must all be able to run the same closing path.
     */
    fun release() {
        if (released) return
        released = true
        // The notification goes first: it is what Android shows for the session, and it must not
        // outlive it.
        notification.release()
        session.release()
    }
}
