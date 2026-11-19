package com.northstream.tv.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay

/**
 * Fullscreen Media3/ExoPlayer playback.
 *
 * The request carries ordered candidates (the provider's format first, then fallbacks). When a
 * format fails the player tries the next one and only shows the error panel after every
 * candidate failed, so a panel that serves `.ts` instead of `.m3u8` still plays.
 *
 * Closing has one implementation: [closePlayer] saves the position, stops and releases the only
 * player instance, then returns to the previous screen. The X button, the system back gesture
 * and the error panel's "Tillbaka" all use it, so no audio can keep playing after leaving.
 */
@Composable
fun PlayerScreen(
    request: PlaybackRequest,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    resumePositionMs: Long = 0L,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onZap: ((direction: Int) -> Unit)? = null,
    playerFactory: (Context) -> Player = { context -> ExoPlayer.Builder(context).build() },
    videoSurface: @Composable BoxScope.(Player) -> Unit = { player -> DefaultVideoSurface(player) },
    /**
     * Phone playback has no remote: a tap on the video is what brings the overlay back, so the
     * overlay hides itself and the whole screen can be video only. On TV the remote does that.
     */
    touchFirst: Boolean = false,
) {
    val context = LocalContext.current
    // One player for the whole screen: switching channels replaces the media item instead of
    // building a second ExoPlayer, so zapping never leaks a stream or an audio track.
    val currentRequest by rememberUpdatedState(request)
    val currentResumePosition by rememberUpdatedState(resumePositionMs)
    val currentZap by rememberUpdatedState(onZap)

    var candidateIndex by remember { mutableIntStateOf(0) }
    var retryToken by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var buffering by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionToken by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var released by remember { mutableStateOf(false) }
    var resumeApplied by remember { mutableStateOf(false) }

    val closeFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }

    val progressSink by rememberUpdatedState(onProgress)
    val factory by rememberUpdatedState(playerFactory)
    val player = remember { factory(context) }

    /** Stores the resume position; never sends URLs, only a content key handled by the caller. */
    fun reportProgress() {
        if (currentRequest.isLive || released) return
        val duration = player.duration
        val position = player.currentPosition
        if (duration > 0 && position > 0) progressSink(position, duration)
    }

    /** Single closing path for the X button, the back gesture and the error panel. */
    fun closePlayer() {
        reportProgress()
        if (!released) {
            released = true
            player.stop()
            player.release()
        }
        onBack()
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val active = currentRequest
                val next = candidateIndex + 1
                if (next < active.sources.size) {
                    candidateIndex = next
                    statusMessage = context.getString(R.string.player_trying_next)
                } else {
                    buffering = false
                    errorMessage = buildString {
                        append(context.getString(R.string.player_error_title, active.title))
                        append("\n")
                        append(
                            if (active.sources.size > 1) {
                                context.getString(
                                    R.string.player_error_all_formats,
                                    active.sources.size,
                                )
                            } else {
                                context.getString(R.string.player_error_stream)
                            },
                        )
                        append("\n")
                        append(friendlyReason(error, context))
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
                when (playbackState) {
                    Player.STATE_READY -> {
                        statusMessage = null
                        errorMessage = null
                        durationMs = player.duration.coerceAtLeast(0)
                        if (!resumeApplied) {
                            resumeApplied = true
                            val duration = player.duration
                            val resume = currentResumePosition
                            val target = if (duration > 0) {
                                min(resume, duration - RESUME_GUARD_MS)
                            } else {
                                resume
                            }
                            if (!currentRequest.isLive && target > RESUME_MIN_MS) {
                                player.seekTo(target)
                                statusMessage = context.getString(
                                    R.string.player_resume_from,
                                    formatClock(target),
                                )
                            }
                        }
                    }

                    Player.STATE_ENDED -> {
                        // A finished VOD item must not be offered as "continue watching" again.
                        reportProgress()
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }

        player.addListener(listener)

        onDispose {
            player.removeListener(listener)
            if (!released) {
                reportProgress()
                released = true
                player.release()
            }
        }
    }

    // A new request (a channel change) resets this screen's per-stream state before the stream is
    // loaded, so a previous channel's error or candidate index can never leak into the new one.
    LaunchedEffect(request) {
        candidateIndex = 0
        errorMessage = null
        statusMessage = null
        resumeApplied = false
        buffering = true
        positionMs = 0L
        durationMs = 0L
        interactionToken++
    }

    LaunchedEffect(request, candidateIndex, retryToken) {
        val active = request
        val candidate = active.sources.getOrNull(candidateIndex) ?: return@LaunchedEffect
        errorMessage = null
        val mediaItem = MediaItem.Builder()
            .setUri(candidate.url)
            .apply { candidate.mimeType?.let { setMimeType(it) } }
            .build()
        player.setMediaItem(mediaItem)
        player.prepare()
        player.play()
    }

    // Auto-hide the overlay after a few seconds. A remote key brings it back on TV; on a phone a
    // tap on the video does the same through [toggleControls].
    LaunchedEffect(interactionToken, touchFirst) {
        controlsVisible = true
        delay(CONTROLS_HIDE_MS)
        controlsVisible = false
    }

    // A tap anywhere on the video hides the overlay, and the next tap shows it again.
    fun toggleControls() {
        val show = !controlsVisible
        controlsVisible = show
        if (show) interactionToken++
    }

    LaunchedEffect(request.title) {
        delay(1_500)
        statusMessage = null
    }

    // The X button is always reachable with the remote as soon as playback starts.
    LaunchedEffect(Unit) {
        closeFocus.requestFocusWhenReady()
    }

    LaunchedEffect(player, controlsVisible) {
        while (controlsVisible) {
            positionMs = player.currentPosition
            durationMs = player.duration.coerceAtLeast(0)
            delay(1_000)
        }
    }

    // Keep a position even when the app is closed without pressing anything.
    LaunchedEffect(player) {
        while (true) {
            delay(PROGRESS_SAVE_INTERVAL_MS)
            if (player.isPlaying) reportProgress()
        }
    }

    LaunchedEffect(errorMessage) {
        if (errorMessage != null) {
            controlsVisible = true
            retryFocus.requestFocusWhenReady()
        }
    }

    KeepScreenOn()
    BackHandler(onBack = { closePlayer() })

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("player_surface")
            .pointerInput(touchFirst) {
                if (!touchFirst) return@pointerInput
                detectTapGestures {
                    if (errorMessage == null) toggleControls()
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                interactionToken++
                // Remote channel keys change the live channel on the same player instance.
                val zap = currentZap
                when {
                    zap == null -> false
                    event.key == Key.ChannelUp || event.key == Key.PageUp -> {
                        zap(-1)
                        true
                    }
                    event.key == Key.ChannelDown || event.key == Key.PageDown -> {
                        zap(1)
                        true
                    }
                    else -> false
                }
            },
    ) {
        videoSurface(player)

        // Title block follows the same visibility rules as the rest of the overlay.
        OverlayAlpha(visible = controlsVisible) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 24.dp, top = 18.dp, end = 120.dp)
                    .background(Color(0xB3000000), RoundedCornerShape(10.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = request.title,
                    style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                )
                Text(
                    text = if (request.seasonNumber != null && request.episodeNumber != null) {
                        stringResource(
                            R.string.playback_episode_subtitle,
                            request.seasonNumber!!,
                            request.episodeNumber!!,
                            request.subtitle,
                        )
                    } else {
                        request.subtitle
                    },
                    style = TextStyle(fontSize = 12.sp, color = TextMuted),
                )
            }
        }

        // The X follows the overlay on a phone so the video can play clean; on TV it stays
        // visible for the remote.
        OverlayAlpha(visible = controlsVisible || !touchFirst) {
            CloseButton(
                onClick = { closePlayer() },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 16.dp, end = 20.dp)
                    .focusRequester(closeFocus)
                    .then(if (errorMessage == null) Modifier.focusProperties { down = playFocus } else Modifier)
                    .testTag("btn_close_player"),
            )
        }

        if (buffering && errorMessage == null) {
            Text(
                text = stringResource(R.string.player_buffering),
                style = TextStyle(fontSize = 13.sp, color = TextMuted),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp),
            )
        }

        statusMessage?.let { message ->
            Text(
                text = message,
                style = TextStyle(fontSize = 13.sp, color = Accent),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 24.dp, bottom = 96.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }

        if (errorMessage == null) {
            OverlayAlpha(visible = controlsVisible) {
                PlayerControls(
                    playing = playing,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    onZap = currentZap,
                    onTogglePlay = {
                        if (player.isPlaying) player.pause() else player.play()
                        interactionToken++
                    },
                    onSeekBack = {
                        player.seekTo(max(0L, player.currentPosition - SKIP_MS))
                        interactionToken++
                    },
                    onSeekForward = {
                        val duration = player.duration
                        val target = player.currentPosition + SKIP_MS
                        player.seekTo(if (duration > 0) min(target, duration) else target)
                        interactionToken++
                    },
                    playFocus = playFocus,
                    closeFocus = closeFocus,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                )
            }
        }

        errorMessage?.let { message ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xF2000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(40.dp),
                ) {
                    Text(
                        text = stringResource(R.string.player_failed),
                        style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                    )
                    Text(
                        text = message,
                        style = TextStyle(fontSize = 14.sp, color = Color(0xFFFF8A80)),
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.player_tip),
                        style = TextStyle(fontSize = 12.sp, color = TextMuted),
                        textAlign = TextAlign.Center,
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TvButton(
                            label = stringResource(R.string.retry),
                            onClick = {
                                errorMessage = null
                                candidateIndex = 0
                                retryToken++
                                buffering = true
                            },
                            modifier = Modifier
                                .focusRequester(retryFocus)
                                .testTag("btn_retry_playback"),
                        )
                        TvButton(
                            label = stringResource(R.string.back),
                            onClick = { closePlayer() },
                            modifier = Modifier.testTag("btn_playback_back"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayAlpha(visible: Boolean, content: @Composable BoxScope.() -> Unit) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        label = "playerOverlayAlpha",
    )
    // A fully transparent overlay must not stay in the tree: its buttons would still be touch
    // targets on a hidden phone overlay.
    if (alpha > 0.01f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha },
            content = content,
        )
    }
}

@Composable
private fun PlayerControls(
    playing: Boolean,
    positionMs: Long,
    durationMs: Long,
    onZap: ((Int) -> Unit)?,
    onTogglePlay: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    playFocus: FocusRequester,
    closeFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(Color(0xCC000000), RoundedCornerShape(12.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvButton(
                label = stringResource(if (playing) R.string.player_pause else R.string.player_play),
                onClick = onTogglePlay,
                modifier = Modifier
                    .focusRequester(playFocus)
                    .focusProperties { up = closeFocus }
                    .testTag("btn_play_pause"),
            )
            TvButton(
                label = stringResource(R.string.player_seek_back),
                onClick = onSeekBack,
                modifier = Modifier.testTag("btn_seek_back"),
            )
            TvButton(
                label = stringResource(R.string.player_seek_forward),
                onClick = onSeekForward,
                modifier = Modifier.testTag("btn_seek_forward"),
            )
            if (onZap != null) {
                TvButton(
                    label = stringResource(R.string.player_channel_prev),
                    onClick = { onZap(-1) },
                    modifier = Modifier.testTag("btn_channel_prev"),
                )
                TvButton(
                    label = stringResource(R.string.player_channel_next),
                    onClick = { onZap(1) },
                    modifier = Modifier.testTag("btn_channel_next"),
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = stringResource(
                    R.string.player_time,
                    formatClock(positionMs),
                    if (durationMs > 0) {
                        formatClock(durationMs)
                    } else {
                        stringResource(R.string.player_live)
                    },
                ),
                style = TextStyle(fontSize = 12.sp, color = TextMuted),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0x55FFFFFF)),
        ) {
            if (durationMs > 0) {
                val fraction = (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .background(Accent),
                )
            }
        }
    }
}

/** Always-visible close button; also reachable with the D-pad (Down → play/pause). */
@Composable
private fun CloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = CircleShape
    val closeDescription = stringResource(R.string.player_close_description)
    Box(
        modifier = modifier
            .size(52.dp)
            .clip(shape)
            .background(Color(0xCC000000))
            .border(2.dp, Color(0x66FFFFFF), shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = closeDescription },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "✕",
            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White),
        )
    }
}

@Composable
private fun BoxScope.DefaultVideoSurface(player: Player) {
    AndroidView(
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                useController = false
                // The video view must not swallow taps: on a phone the tap on the video is what
                // toggles the overlay.
                isClickable = false
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
            }
        },
        update = { view -> view.player = player },
        modifier = Modifier.fillMaxSize(),
    )
}

internal fun formatClock(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

private fun friendlyReason(error: PlaybackException, context: Context): String = when (error.errorCode) {
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
    -> context.getString(R.string.player_reason_http)

    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    -> context.getString(R.string.player_reason_network)

    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> context.getString(R.string.player_reason_not_found)

    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
    -> context.getString(R.string.player_reason_parse)

    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    -> context.getString(R.string.player_reason_decoder)

    else -> context.getString(R.string.player_reason_code, error.errorCodeName)
}

@Composable
private fun KeepScreenOn() {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val CONTROLS_HIDE_MS = 6_000L
private const val RESUME_MIN_MS = 5_000L
private const val RESUME_GUARD_MS = 10_000L
private const val SKIP_MS = 10_000L
private const val PROGRESS_SAVE_INTERVAL_MS = 10_000L
