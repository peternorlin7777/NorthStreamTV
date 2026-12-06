package com.northstream.tv.playback.internal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import coil.ImageLoader
import coil.imageLoader
import coil.request.ImageRequest
import com.google.common.util.concurrent.MoreExecutors
import com.northstream.tv.R

/**
 * Android's media notification for the session this app already has.
 *
 * Android puts a [Notification.MediaStyle][android.app.Notification.MediaStyle] notification on the
 * lock screen and in the quick-settings media player, and it builds both from the notification's
 * media-session token. Media3 ships a provider that posts exactly that notification - but only from
 * a `MediaSessionService`, which this app deliberately does not have. So the notification is posted
 * here instead, from the app's own process, with Media3's MediaStyle helper
 * ([MediaStyleNotificationHelper.MediaStyle]) attaching the session token. No service, no
 * foreground service, no receiver in the manifest.
 *
 * Media notifications are exempt from the `POST_NOTIFICATIONS` permission on Android 13 and later
 * (the platform treats them as part of the media session), so the app asks for no permission and
 * shows no dialog. Media3's own notification manager carries the same note next to its `notify`
 * call.
 *
 * The two controls are sent back through a [MediaController] connected to this same session, not
 * straight to the player: that is what makes the background guard apply to them as well. A play from
 * the notification while the app is in the background is refused there, and a pause is recorded
 * through the session's viewer-pause signal, so returning to the app cannot undo it.
 *
 * @param context posts the notification; it keeps no activity.
 * @param session the one session the app owns - the token Android's media controls read.
 * @param player the engine's existing player, read for state and metadata.
 * @param sessionActivity what tapping the notification opens.
 * @param onViewerPause the app's viewer-pause signal, used by the pause control.
 * @param artworkLoader loads the poster. Injected so tests never touch the network.
 */
internal class PlaybackNotification(
    private val context: Context,
    private val session: MediaSession,
    private val player: Player,
    private val sessionActivity: PendingIntent?,
    private val onViewerPause: () -> Unit,
    private val artworkLoader: ArtworkLoader = CoilArtworkLoader(context),
) {

    private val manager: NotificationManager =
        context.getSystemService(NotificationManager::class.java)

    /**
     * The controls Android draws go through the session, exactly like a lock-screen button, which is
     * what keeps one policy for everything the system can ask the player to do.
     */
    private val controllerFuture = MediaController.Builder(context, session.token).buildAsync()

    /** The controller behind the notification's controls, once it has connected. */
    internal var controller: MediaController? = null
        private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onAction(intent.action)
    }

    private var released = false

    /** The poster currently shown, and the URL it belongs to, so a channel change cannot keep it. */
    private var artwork: Bitmap? = null
    private var artworkUrl: String? = null

    /**
     * Increments on every metadata change. A poster that arrives late for the previous stream is
     * dropped instead of replacing the picture of the one now playing.
     */
    private var artworkGeneration = 0

    private val listener = object : Player.Listener {

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = refresh()

        override fun onIsPlayingChanged(isPlaying: Boolean) = refresh()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = refresh()

        override fun onPlaybackStateChanged(playbackState: Int) = refresh()
    }

    init {
        createChannel()
        player.addListener(listener)
        // Runtime only, not exported: nothing outside the app can drive these controls, and the
        // manifest stays free of receivers.
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(ACTION_PLAY).apply { addAction(ACTION_PAUSE) },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        controllerFuture.addListener(
            { onControllerConnected(runCatching { controllerFuture.get() }.getOrNull()) },
            MoreExecutors.directExecutor(),
        )
        refresh()
    }

    /**
     * A controller has connected to the session.
     *
     * Connecting can finish after [release]: the notification is then already gone, so a controller
     * stored here would be one nobody ever releases. A controller that arrives too late is therefore
     * released on the spot instead of being kept.
     */
    internal fun onControllerConnected(connected: MediaController?) {
        if (connected == null) return
        if (released) connected.release() else controller = connected
    }

    /**
     * A control was pressed. Exposed to the tests through the same entry point the receiver uses.
     */
    internal fun onAction(action: String?) {
        if (released) return
        val controller = controller ?: return
        when (action) {
            ACTION_PLAY -> controller.play()
            ACTION_PAUSE -> {
                // The app's own viewer-pause signal, the one a lock-screen pause produces: returning
                // to the app must not undo a pause the viewer made here.
                onViewerPause()
                controller.pause()
            }
        }
    }

    /** Removes the notification and everything behind it. Called once, before the session goes. */
    fun release() {
        if (released) return
        released = true
        player.removeListener(listener)
        runCatching { context.unregisterReceiver(receiver) }
        controller?.release()
        controller = null
        artwork = null
        artworkUrl = null
        manager.cancel(NOTIFICATION_ID)
    }

    /**
     * Reposts the notification from the player's current state.
     *
     * Rebuilt from scratch every time rather than patched: a title, a subtitle, a poster and a
     * control that are always all of the current stream is what guarantees that nothing from the
     * previous one survives.
     */
    private fun refresh() {
        if (released) return
        if (!shouldShow()) {
            manager.cancel(NOTIFICATION_ID)
            return
        }
        ensureArtwork()
        manager.notify(NOTIFICATION_ID, build())
    }

    /**
     * A notification exists while there is a stream to come back to: loaded, playing or paused. A
     * finished film and a closed player have nothing to resume, so their notification goes.
     */
    private fun shouldShow(): Boolean {
        if (player.currentMediaItem == null) return false
        return when (player.playbackState) {
            Player.STATE_IDLE, Player.STATE_ENDED -> false
            else -> true
        }
    }

    private fun ensureArtwork() {
        val url = player.mediaMetadata.artworkUri?.toString()?.takeIf { it.isNotBlank() }
        if (url == artworkUrl) return
        artworkUrl = url
        artwork = null
        val generation = ++artworkGeneration
        if (url == null) return
        artworkLoader.load(url) { bitmap ->
            if (released || generation != artworkGeneration) return@load
            artwork = bitmap
            refresh()
        }
    }

    private fun build(): Notification {
        val metadata = player.mediaMetadata
        val title = metadata.title
            ?: metadata.displayTitle
            ?: context.getString(R.string.app_name)
        // An episode carries its series as the album, a film its category as the artist; either is
        // the line a viewer recognises under the title.
        val subtitle = metadata.artist?.takeIf { it.isNotBlank() }
            ?: metadata.albumTitle?.takeIf { it.isNotBlank() }
        val playing = player.playWhenReady || player.isPlaying

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_playback)
            .setContentTitle(title)
            .setContentIntent(sessionActivity)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            // A running stream cannot be swiped away; a paused one can, because it is only an
            // offer to come back.
            .setOngoing(playing)
            .addAction(control(playing))
            // The session token Android needs for the lock screen and the quick-settings player.
            .setStyle(MediaStyleNotificationHelper.MediaStyle(session).setShowActionsInCompactView(0))

        subtitle?.let { builder.setContentText(it) }
        artwork?.let { builder.setLargeIcon(it) }
        return builder.build()
    }

    /**
     * The one control the player can honour. There is no next/previous: the player holds a single
     * stream at a time, so those buttons would look like they work and do nothing.
     */
    private fun control(playing: Boolean): NotificationCompat.Action =
        if (playing) {
            NotificationCompat.Action(
                R.drawable.ic_playback_pause,
                context.getString(R.string.notification_action_pause),
                actionIntent(ACTION_PAUSE),
            )
        } else {
            NotificationCompat.Action(
                R.drawable.ic_playback_play,
                context.getString(R.string.notification_action_play),
                actionIntent(ACTION_PLAY),
            )
        }

    private fun actionIntent(action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(action).setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_playback),
            // Low: a media notification is part of the media session, not an alert.
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notification_channel_playback_description)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    internal companion object {
        /** One notification id: an update replaces the previous one, it never adds a second. */
        const val NOTIFICATION_ID = 7304

        const val CHANNEL_ID = "playback"

        const val ACTION_PLAY = "com.northstream.tv.action.PLAY"
        const val ACTION_PAUSE = "com.northstream.tv.action.PAUSE"
    }
}

/**
 * Loads a poster for the notification.
 *
 * An interface only so tests can answer without a network: the notification has to be verifiable
 * without a single byte leaving the process.
 */
internal fun interface ArtworkLoader {
    /** Calls [onLoaded] on the main thread, with `null` when there is nothing to show. */
    fun load(url: String, onLoaded: (Bitmap?) -> Unit)
}

/** Coil, which the app already uses for its posters, at notification-icon size. */
internal class CoilArtworkLoader(private val context: Context) : ArtworkLoader {

    private val imageLoader: ImageLoader by lazy { context.imageLoader }

    override fun load(url: String, onLoaded: (Bitmap?) -> Unit) {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(SIZE_PX)
            // Notifications are drawn by SystemUI from a plain bitmap.
            .allowHardware(false)
            .target(
                onError = { onLoaded(null) },
                onSuccess = { drawable ->
                    onLoaded(runCatching { drawable.toBitmap() }.getOrNull())
                },
            )
            .build()
        imageLoader.enqueue(request)
    }

    private companion object {
        const val SIZE_PX = 512
    }
}
