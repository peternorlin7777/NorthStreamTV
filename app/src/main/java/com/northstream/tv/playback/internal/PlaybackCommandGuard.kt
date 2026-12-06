package com.northstream.tv.playback.internal

import android.content.Intent
import android.view.KeyEvent
import androidx.core.content.IntentCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionResult
import com.northstream.tv.playback.AppForeground

/**
 * The background guard: which commands from Android's media system may actually run, and which of
 * them the viewer made on purpose.
 *
 * The app plays inside its own activity, so a media button pressed while the app is in the
 * background must never be able to start audio that nothing on screen can stop. Every command from
 * a controller - the lock screen, an assistant, a Bluetooth remote - passes through
 * [MediaSession.Callback.onPlayerCommandRequest], and a command whose result is not
 * [SessionResult.RESULT_SUCCESS] is dropped by Media3 *before* it reaches the player. That is what
 * makes a rejected play leave `playWhenReady` untouched: nothing is queued that could fire later.
 *
 * The same callback cannot tell a pause from a play, though: Media3 reports `play()`, `pause()` and
 * `setPlayWhenReady()` as the one [Player.COMMAND_PLAY_PAUSE] command. A media *button* press is
 * different - [MediaSession.Callback.onMediaButtonEvent] arrives first, with the real key code - so
 * that is where an unambiguous pause is recognised. Both paths feed [onViewerPause], which is what
 * stops the controller from resuming a pause the viewer made outside the app.
 *
 * @param player the engine's existing player, read only for `playWhenReady`.
 * @param isAppForeground the app's real lifecycle state. Production reads [AppForeground]; tests
 * hand in their own answer.
 * @param onViewerPause called once for every pause the viewer asked for outside the app.
 */
internal class PlaybackCommandGuard(
    private val player: Player,
    private val isAppForeground: () -> Boolean = { AppForeground.isForeground },
    private val onViewerPause: () -> Unit = {},
) : MediaSession.Callback {

    // Media3 1.4.1 still routes every controller command through this callback and honours its
    // result, but marks it deprecated in favour of `MediaSession.setAvailableCommands`. The phase
    // asks for this callback specifically, so the deprecation is acknowledged here instead of
    // silently ignored; a later step can move the same policy into per-controller commands.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onPlayerCommandRequest(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        playerCommand: Int,
    ): Int {
        val playWhenReady = player.playWhenReady
        if (!MediaSessionCommandPolicy.isAllowed(playerCommand, isAppForeground(), playWhenReady)) {
            return SessionResult.RESULT_ERROR_PERMISSION_DENIED
        }
        // A play-pause request that finds the player already set to play can only pause it, and a
        // pause is always the viewer's own decision.
        if (MediaSessionCommandPolicy.isPauseRequest(playerCommand, playWhenReady)) onViewerPause()
        return SessionResult.RESULT_SUCCESS
    }

    override fun onMediaButtonEvent(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        intent: Intent,
    ): Boolean {
        // The key code says what the button means, which the command below cannot. Nothing is
        // consumed here: Media3 resolves the key exactly as before, and the command policy above
        // still refuses a play in the background.
        if (MediaSessionCommandPolicy.isPauseKeyEvent(intent, player.playWhenReady)) onViewerPause()
        return false
    }
}

/**
 * The command policy of the background guard.
 *
 * In the foreground every command the session offers is allowed: the viewer is in the app, and the
 * player's own rules (audio focus, live streams, the closing path) are unchanged.
 *
 * In the background only two things are allowed:
 *
 * - **a pause**, always. The viewer must be able to stop playback from a lock screen or a headset
 *   even when the app is not open.
 * - **commands that cannot start or resume playback**: seeking and volume. They move the stream or
 *   the output, but they never turn a paused player into a playing one.
 *
 * Everything else - prepare, changing the playlist, anything Media3 adds later - is denied.
 *
 * Media3 reports `play()`, `pause()` and `setPlayWhenReady()` as the *same* command,
 * [Player.COMMAND_PLAY_PAUSE] (see `MediaSessionLegacyStub`, which resolves a media-button press
 * the same way). They are therefore told apart by the state the request finds the player in: a
 * request that arrives while `playWhenReady` is already true can only pause, while one that arrives
 * with `playWhenReady` false is a request to start playback and is refused in the background.
 */
internal object MediaSessionCommandPolicy {

    /**
     * Commands allowed in the background because they cannot start playback.
     *
     * Seeking never changes `playWhenReady`; volume never touches playback at all. `STOP` only ever
     * removes playback, so it is safe in either state. The next/previous commands are not in this
     * list because [OFFERED_COMMANDS] never offers them.
     */
    private val HARMLESS_IN_BACKGROUND = setOf(
        Player.COMMAND_STOP,
        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
        Player.COMMAND_SEEK_BACK,
        Player.COMMAND_SEEK_FORWARD,
        Player.COMMAND_SET_VOLUME,
    )

    /**
     * What a media controller is offered: everything the player supports, minus skipping to the
     * previous or next item.
     *
     * The app plays one stream at a time and has no "next channel" the player could switch to, so
     * Android would otherwise draw previous/next buttons in the lock screen and the quick-settings
     * media player that look like they work and do nothing. Play/pause and the seeks that really do
     * work stay exactly as they were.
     *
     * Only the controllers are restricted: the player itself keeps every command it has, so the
     * app's own UI and the engine are untouched.
     */
    val OFFERED_COMMANDS: Player.Commands = Player.Commands.Builder()
        .addAllCommands()
        .removeAll(
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        )
        .build()

    /**
     * Whether a controller command may run.
     *
     * @param command the `Player.Command` Media3 reported for the request.
     * @param appInForeground whether the app is actually on screen.
     * @param playWhenReady the player's play intent *before* the request is applied, which is how a
     * pause is told apart from a play.
     */
    fun isAllowed(command: Int, appInForeground: Boolean, playWhenReady: Boolean): Boolean {
        if (appInForeground) return true
        if (command == Player.COMMAND_PLAY_PAUSE) return playWhenReady
        return command in HARMLESS_IN_BACKGROUND
    }

    /**
     * Whether a command that was allowed is a pause rather than a play.
     *
     * Only ever true for [Player.COMMAND_PLAY_PAUSE] on a player that was already set to play.
     */
    fun isPauseRequest(command: Int, playWhenReady: Boolean): Boolean =
        command == Player.COMMAND_PLAY_PAUSE && playWhenReady

    /**
     * Whether a media button press asks for a pause.
     *
     * `KEYCODE_MEDIA_PAUSE` means a pause whatever the player is doing - it is the one button a
     * viewer presses on a lock screen or a headset to stop the sound. `KEYCODE_MEDIA_PLAY_PAUSE`
     * (and the single headset button, which Android treats the same way) is a toggle: it is a pause
     * only while the player is already set to play, and a play otherwise.
     */
    fun isPauseKeyEvent(intent: Intent, playWhenReady: Boolean): Boolean {
        if (intent.action != Intent.ACTION_MEDIA_BUTTON) return false
        val event = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            ?: return false
        // Media3 acts on the press, not on the release.
        if (event.action != KeyEvent.ACTION_DOWN) return false
        return when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PAUSE -> true
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> playWhenReady
            else -> false
        }
    }
}
