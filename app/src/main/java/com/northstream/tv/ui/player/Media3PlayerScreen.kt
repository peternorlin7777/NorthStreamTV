package com.northstream.tv.ui.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.ViewGroup
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.northstream.tv.MainActivity
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.playback.PlaybackController
import com.northstream.tv.playback.VideoScale
import com.northstream.tv.playback.ViewerPauseRequests
import com.northstream.tv.playback.internal.AndroidNetworkMonitor
import com.northstream.tv.playback.internal.ExoPlaybackEngine
import com.northstream.tv.playback.internal.MediaSessionBridge

/**
 * Host that binds the Media3 engine to the engine-agnostic player overlay.
 *
 * This is the seam that makes the engine replaceable. Everything Media3-specific in the player
 * lives in four places: this host, [Media3VideoSurface], `MediaSessionBridge` and
 * `ExoPlaybackEngine`. A second engine
 * would come with its own host of the same shape (create engine → create controller → pass its
 * own surface), and [PlayerScreen] would not change at all.
 *
 * [playerFactory] exists so tests can inject a recording player, exactly as before.
 */
@Composable
fun Media3PlayerScreen(
    request: PlaybackRequest,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    resumePositionMs: Long = 0L,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onZap: ((direction: Int) -> Unit)? = null,
    touchFirst: Boolean = false,
    /** Draws the MYTVOnline+ player overlay instead of the classic touch overlay. */
    mytvStyle: Boolean = false,
    /** Tests inject a fake; production uses the engine's own player, built with the buffer profiles. */
    playerFactory: ((Context) -> Player)? = null,
    /** Tests pass an empty surface so no real `PlayerView` is inflated. */
    videoSurface: (@Composable BoxScope.() -> Unit)? = null,
    /** Passed straight to [PlayerScreen]; tests hand it a known padding. */
    safePadding: PaddingValues = rememberWindowSafePadding(),
) {
    val context = LocalContext.current
    // Pauses made from the lock screen or a headset reach the session, not the overlay. Handing the
    // same bookkeeping to both keeps such a pause from being undone when the app comes back.
    val viewerPauses = remember { ViewerPauseRequests() }
    // One engine for the whole screen: a channel change prepares a new media item on the same
    // instance instead of building a second player.
    val engine = remember {
        if (playerFactory == null) {
            // Production: the existing player is also advertised to the system's media controls.
            ExoPlaybackEngine(
                context,
                sessionFactory = { player ->
                    MediaSessionBridge(
                        context = context,
                        player = player,
                        sessionActivity = sessionActivity(context),
                        onViewerPause = { viewerPauses.record() },
                    )
                },
            )
        } else {
            // Tests inject their own player; a session around a fake would advertise nothing real.
            ExoPlaybackEngine(context, playerFactory = playerFactory)
        }
    }
    val controller = remember(engine) { PlaybackController(engine, viewerPauses) }

    // Production watches the device's network and tells the engine when it changes, so reconnect
    // waits through an outage and resumes once Android has validated the connection. Tests inject
    // their own player, which has no provider behind it: the machine's connectivity must not leak
    // into their results.
    val networkMonitor = remember(playerFactory) {
        if (playerFactory == null) AndroidNetworkMonitor(context) else null
    }
    DisposableEffect(networkMonitor) {
        onDispose { networkMonitor?.close() }
    }
    LaunchedEffect(controller, networkMonitor) {
        networkMonitor?.availability?.collect { controller.onNetworkStatusChanged(it) }
    }
    // The picture format is the one player setting the surface has to know about. Collecting it here
    // keeps it out of the overlay and out of the engine.
    val videoScale by controller.videoScale.collectAsState()

    PlayerScreen(
        request = request,
        onBack = onBack,
        controller = controller,
        videoSurface = videoSurface ?: {
            Media3VideoSurface(player = engine.player, scale = videoScale)
        },
        modifier = modifier,
        resumePositionMs = resumePositionMs,
        onProgress = onProgress,
        onZap = onZap,
        touchFirst = touchFirst,
        mytvStyle = mytvStyle,
        safePadding = safePadding,
    )
}

/**
 * What a lock-screen or assistant tap opens: the app that owns the player.
 *
 * Built here in the UI layer, so the engine and the bridge never depend on an activity: the
 * session activity is production wiring, and the tests pass none.
 */
private fun sessionActivity(context: Context): PendingIntent =
    PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

/**
 * Media3's own video view. Disabled controller and no buffering spinner: the overlay draws its
 * own controls, and taps must reach the Compose surface underneath on a phone.
 *
 * Scaling is a property of the view, not of playback, so changing [scale] only re-fits the picture:
 * nothing is re-prepared, re-buffered or re-seeked.
 */
@Composable
internal fun BoxScope.Media3VideoSurface(player: Player, scale: VideoScale) {
    AndroidView(
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                useController = false
                isClickable = false
                // The interop view must never take the focus: while it held it, no remote key
                // reached the Compose overlay at all, so the player could not be controlled.
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                resizeMode = scale.toResizeMode()
            }
        },
        update = { view ->
            view.player = player
            view.resizeMode = scale.toResizeMode()
        },
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * The three viewer-facing picture formats, expressed in Media3's own resize modes.
 *
 * Media3 has five modes; the extra two (`FIXED_WIDTH`, `FIXED_HEIGHT`) only make sense when a player
 * embeds video in a larger layout, and neither is a choice a viewer would recognise.
 */
internal fun VideoScale.toResizeMode(): Int = when (this) {
    VideoScale.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    VideoScale.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    VideoScale.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
}
