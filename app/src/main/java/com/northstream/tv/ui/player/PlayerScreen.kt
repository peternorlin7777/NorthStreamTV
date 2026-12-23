package com.northstream.tv.ui.player

import android.content.Context
import android.graphics.Rect
import android.view.WindowManager
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.northstream.tv.R
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.playback.PlaybackController
import com.northstream.tv.playback.PlaybackFailure
import com.northstream.tv.playback.PlaybackFailureReason
import com.northstream.tv.playback.PlaybackNotice
import com.northstream.tv.playback.PlaybackStatus
import com.northstream.tv.playback.SEEK_END_GUARD_MS
import com.northstream.tv.ui.DeviceForm
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.deviceForm
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.AccentSoft
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type
import kotlin.math.abs
import kotlinx.coroutines.delay

/**
 * Fullscreen playback overlay.
 *
 * This composable is deliberately **presentation and input only**: it renders
 * [PlaybackController.state], turns a [PlaybackFailure] into localised text, and forwards the
 * viewer's actions. It never touches `ExoPlayer`, never builds a media item and never decides
 * which format to try — that belongs to the engine behind [PlaybackController].
 *
 * Closing has one implementation: [closePlayer] saves the position, stops and releases the only
 * engine instance, then returns to the previous screen. The X button, the system back gesture and
 * the error panel's "Tillbaka" all use it, so no audio can keep playing after leaving.
 *
 * The video surface is supplied by the host ([Media3PlayerScreen]), because only the engine-host
 * pair knows how to render video. That is what allows a different engine to be dropped in later
 * without touching this file.
 */
@Composable
fun PlayerScreen(
    request: PlaybackRequest,
    onBack: () -> Unit,
    controller: PlaybackController,
    videoSurface: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    resumePositionMs: Long = 0L,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onZap: ((direction: Int) -> Unit)? = null,
    /**
     * Phone playback has no remote: a tap on the video is what brings the overlay back, so the
     * overlay hides itself and the whole screen can be video only. On TV the remote does that.
     */
    touchFirst: Boolean = false,
    /**
     * Draws the MYTVOnline+ overlay instead of the classic touch overlay: title top left, four
     * icons top right (subtitles, PiP, settings, close), brightness/rewind/play/forward/volume in
     * the middle, the clock and a thin grey line with a red dot at the bottom. All actions go
     * through the same controller.
     */
    mytvStyle: Boolean = false,
    /**
     * The area the overlay keeps clear of the system, measured per edge by
     * [rememberWindowSafePadding]: the bars, the display cutout and the gesture strips, *ignoring*
     * whether the bars are hidden right now.
     *
     * The player window is edge to edge and hides the bars, which is what makes the picture fill the
     * panel. But the window manager still reserves bands for the cutout, the navigation bar and the
     * gesture areas, and elements drawn there are unreachable (the accessibility tree clips them,
     * and a side gesture is taken by the system). Compose's own insets are zero while the bars are
     * hidden, so the padding is read from the root window and combined per edge with the window's
     * distance to the app area. On a television both are zero and the TV layout is unchanged.
     * Exposed as a parameter so a test can hand the screen a known padding.
     */
    safePadding: PaddingValues = rememberWindowSafePadding(),
) {
    val context = LocalContext.current
    // A television is already immersive and landscape-locked by MainActivity. Only touch devices
    // need the player to take over the screen, the system bars and the orientation.
    val isTelevision = remember { context.deviceForm() == DeviceForm.TELEVISION }
    PlayerFullscreen(enabled = !isTelevision)

    val lifecycleOwner = LocalLifecycleOwner.current

    val currentRequest by rememberUpdatedState(request)
    val currentZap by rememberUpdatedState(onZap)
    val progressSink by rememberUpdatedState(onProgress)

    val state by controller.state.collectAsState()
    val muted by controller.muted.collectAsState()

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionToken by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    // The track/picture panel is part of the overlay: while it is open the overlay must not fade
    // away under the viewer's hands, and back must close the panel before it closes playback.
    var settingsOpen by remember { mutableStateOf(false) }
    // The rail previews a touch position before it seeks; the overlay must not fade away while
    // the finger is down, so both pieces of state are owned here, next to the panel flag.
    var seekPreviewMs by remember { mutableStateOf<Long?>(null) }
    var seeking by remember { mutableStateOf(false) }
    // Touch only: the position the timeline last seeked to. It is shown until the once-a-second
    // position read catches up, so the elapsed time never jumps back to the old position after a
    // seek.
    var timelineSeekMs by remember { mutableStateOf<Long?>(null) }
    // Touch only: the height of the transport row as it is actually laid out. The time labels grow
    // with the system text size, so the row is taller than the button at large font scales; the
    // buffering pill reads this instead of assuming 52 dp.
    var transportRowHeight by remember { mutableStateOf(0.dp) }
    // Touch only: the accumulating tap seek. The accumulator owns the logical target of the series,
    // so a step is measured from the last target and never from the position the player happens to
    // report while the previous seek is still being applied.
    val seekTaps = remember { SeekTapAccumulator() }
    var seekFeedback by remember { mutableStateOf<SeekFeedback?>(null) }
    var seekFeedbackId by remember { mutableIntStateOf(0) }
    val videoScale by controller.videoScale.collectAsState()

    val closeFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    val panelCloseFocus = remember { FocusRequester() }
    val seekRailFocus = remember { FocusRequester() }

    val buffering = state.status == PlaybackStatus.BUFFERING
    val playing = state.isPlaying
    val failure = state.failure
    // The on-screen channel buttons are blocked while the track panel is open, for the same reason
    // as the remote keys. They stay where they are instead of disappearing, so the bar does not
    // shift under the viewer when the panel opens.
    val zapUnlessPanelOpen: ((Int) -> Unit)? = currentZap?.let { zap ->
        { delta: Int -> if (!settingsOpen) zap(delta) }
    }
    val statusMessage = state.notice?.let { notice -> noticeText(context, notice) }
    val failureMessage = failure?.let { describeFailure(context, request, it) }
    // Absolute seeking exists only for VOD with a known duration, and only while no panel is open:
    // a live stream has no searchable timeline and a panel owns the remote while it is up.
    val seekingAllowed = !request.isLive && durationMs > 0 && failure == null && !settingsOpen
    // The gesture reads the gate when the press happens, not when the detector was installed: the
    // duration arrives a moment after playback starts, and the panel opens and closes meanwhile.
    val currentSeekingAllowed by rememberUpdatedState(seekingAllowed)
    // Touch only: the timeline is only real for a film whose length is known and which the engine
    // itself reports as seekable. Live, an unknown duration and unseekable media get no timeline at
    // all - an inactive bar would look like a timeline that is broken.
    val timelineAvailable = touchFirst && !request.isLive && durationMs > 0 &&
        failure == null && controller.isSeekable
    val timelineEnabled = timelineAvailable && seekingAllowed
    val timelinePositionMs = timelineSeekMs ?: positionMs
    // Two presses closer together than the framework's own double tap window start the seek series.
    val doubleTapWindowMs = LocalViewConfiguration.current.doubleTapTimeoutMillis

    /** Single closing path for the X button, the back gesture and the error panel. */
    fun closePlayer() {
        controller.close(currentRequest.isLive, progressSink)
        onBack()
    }

    // A new request (a channel change) resets this screen's per-stream state before the engine
    // loads it, so a previous channel's position can never leak into the new one.
    LaunchedEffect(request) {
        positionMs = 0L
        durationMs = 0L
        settingsOpen = false
        seekPreviewMs = null
        seeking = false
        timelineSeekMs = null
        // A new stream is a new sequence: a jump counted on the previous channel or title must never
        // follow the viewer into the next one.
        seekTaps.reset()
        seekFeedback = null
        interactionToken++
        controller.start(request, resumePositionMs)
    }

    // Leaving the composition without pressing anything still keeps the position and releases
    // the single engine instance.
    DisposableEffect(controller) {
        onDispose { controller.dispose(currentRequest.isLive, progressSink) }
    }

    // Backgrounding the app must never leave audio playing. Stopping pauses, and returning resumes
    // only what the system paused - never a pause the viewer made themselves.
    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> controller.onBackground()
                Lifecycle.Event.ON_START -> controller.onForeground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Auto-hide the overlay after a few seconds. A remote key brings it back on TV; on a phone a
    // tap on the video does the same through [toggleControls]. An open panel keeps it in place, and
    // so does a playback failure: the error panel is what the viewer is looking at, and the X must
    // stay beside it for as long as it is up instead of fading away under the error. The delay
    // starts again from its normal length once the failure clears, so nothing else changes.
    LaunchedEffect(interactionToken, touchFirst, settingsOpen, seeking, failure) {
        controlsVisible = true
        if (settingsOpen || seeking || failure != null) return@LaunchedEffect
        delay(CONTROLS_HIDE_MS)
        controlsVisible = false
        // The overlay keeps the X on a television, so focus goes back there and the next remote key
        // still reaches the player.
        closeFocus.requestFocusWhenReady()
    }

    // A tap anywhere on the video hides the overlay, and the next tap shows it again.
    fun toggleControls() {
        val show = !controlsVisible
        controlsVisible = show
        if (show) interactionToken++
    }

    /**
     * The acknowledgement of a seek the series applied: the pill on the tapped side, and the control
     * bar kept up with its hide timer restarted.
     *
     * The pill shows the series' net move, so a series that has grown and then been tapped back to
     * where it started has nothing to announce and the pill is cleared instead of showing `0 sek`.
     *
     * Leaving the bar visible is deliberate: presses must not be able to end with the controls in an
     * accidental state, and a seek is an interaction the bar should react to.
     */
    fun acknowledgeSeek(seek: TapSeek, side: SeekSide) {
        if (seek.deltaMs != 0L) {
            seekFeedbackId++
            seekFeedback = SeekFeedback(deltaMs = seek.deltaMs, side = side, id = seekFeedbackId)
        } else {
            seekFeedback = null
        }
        controlsVisible = true
        interactionToken++
    }

    // The acknowledgement disappears on its own; a new step replaces it and restarts the timer.
    LaunchedEffect(seekFeedback) {
        if (seekFeedback == null) return@LaunchedEffect
        delay(SEEK_FEEDBACK_MS)
        seekFeedback = null
    }

    // The timeline's own target: shown at once, then handed back to the polled position. The read
    // runs once a second, so a short window keeps the number honest without a second timer loop.
    LaunchedEffect(timelineSeekMs) {
        val target = timelineSeekMs ?: return@LaunchedEffect
        delay(TIMELINE_CONFIRM_MS)
        if (timelineSeekMs == target) timelineSeekMs = null
    }

    LaunchedEffect(request.title) {
        delay(1_500)
        controller.clearNotice()
    }

    // The X button is always reachable with the remote as soon as playback starts. The request is
    // repeated when the window regains focus, because the player must never be left without a
    // focused node: a player with no focused node swallows every remote key and its overlay can
    // then never come back.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) {
        if (windowFocused) closeFocus.requestFocusWhenReady()
    }

    // The bar is only composed once it is visible, so the focus request has to wait for the same
    // frame that composes the controls. Requesting it from the key press itself (a focus property)
    // targets a requester that is not in the tree yet and drops the focus out of Compose.
    LaunchedEffect(controlsVisible) {
        // Only the television's bar has a play button to focus; a touch player has no focus area
        // and must not spend fifteen frames asking for one.
        if (!touchFirst && controlsVisible) playFocus.requestFocusWhenReady()
    }

    LaunchedEffect(controller, controlsVisible) {
        while (controlsVisible) {
            positionMs = controller.positionMs
            durationMs = controller.durationMs.coerceAtLeast(0L)
            delay(1_000)
        }
    }

    // Keep a position even when the app is closed without pressing anything.
    LaunchedEffect(controller) {
        while (true) {
            delay(PROGRESS_SAVE_INTERVAL_MS)
            if (controller.state.value.isPlaying) {
                controller.saveProgress(currentRequest.isLive, progressSink)
            }
        }
    }

    // A film or an episode that played to its end is a normal finish, not a closing the viewer
    // made: the player returns to the screen it came from, through the same [closePlayer] path as
    // the X and the back gesture, so the position, the release and the focus restoration are the
    // existing ones. Live keeps exactly what it had: the position is saved and the player stays.
    //
    // Both flags belong to one request. `armed` starts false, so an ENDED left behind by a stream
    // this screen has already left can never close the next one; only a status of the current
    // request arms it. `handled` makes the return happen exactly once, however many ENDED updates
    // arrive. Nothing is delayed: a status that leaves ENDED before the overlay reacts cancels this
    // effect, so a superseded end can never close the player later.
    var endedArmed by remember(request) { mutableStateOf(false) }
    var endedHandled by remember(request) { mutableStateOf(false) }
    LaunchedEffect(state.status, request) {
        if (state.status != PlaybackStatus.ENDED) {
            endedArmed = true
            return@LaunchedEffect
        }
        if (!endedArmed || endedHandled) return@LaunchedEffect
        endedHandled = true
        if (currentRequest.isLive) {
            // Live keeps its existing behaviour: only VOD has a position worth saving.
            controller.saveProgress(currentRequest.isLive, progressSink)
        } else {
            closePlayer()
        }
    }

    LaunchedEffect(failure) {
        if (failure != null) {
            controlsVisible = true
            retryFocus.requestFocusWhenReady()
        }
    }

    // The panel takes the focus on TV, and hands it back to its button when it closes. The first
    // composition must not steal the focus from the close button, so it only reacts to a change.
    var previousSettingsOpen by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(settingsOpen) {
        // The panel focuses its own close button when it opens; here the focus only has to come
        // back to the tracks button when the panel closes.
        if (!touchFirst && !settingsOpen && previousSettingsOpen == true) {
            settingsFocus.requestFocusWhenReady()
        }
        // The panel owns the screen while it is open, and seeking is not allowed in it: a sequence
        // can never span a visit to the tracks panel.
        if (settingsOpen) {
            seekTaps.reset()
            seekFeedback = null
        }
        previousSettingsOpen = settingsOpen
    }

    KeepScreenOn()
    BackHandler {
        if (settingsOpen) {
            settingsOpen = false
            interactionToken++
        } else {
            closePlayer()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("player_surface")
            .pointerInput(touchFirst, settingsOpen) {
                if (!touchFirst) return@pointerInput
                // One press per iteration, so the first press of a pair still toggles the overlay
                // immediately - `detectTapGestures(onDoubleTap = …)` would hold every single tap back
                // for the length of the double tap window. The accumulator decides whether a press
                // starts or continues a seek series; a press that does neither is a single tap.
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val side =
                        if (down.position.x < size.width / 2f) SeekSide.LEFT else SeekSide.RIGHT
                    // A press a control consumed, a drag, or a cancelled gesture is not a tap at all.
                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                    val seek = if (currentSeekingAllowed && controller.isSeekable) {
                        seekTaps.press(
                            side = side,
                            downMs = down.uptimeMillis,
                            upMs = up.uptimeMillis,
                            positionMs = controller.positionMs,
                            minMs = 0L,
                            maxMs = (controller.durationMs - SEEK_END_GUARD_MS).coerceAtLeast(0L),
                            doubleTapWindowMs = doubleTapWindowMs,
                        )
                    } else {
                        null
                    }
                    if (seek != null) {
                        if (controller.seekTo(seek.targetMs)) acknowledgeSeek(seek, side)
                    } else if (controller.state.value.failure == null && !settingsOpen) {
                        toggleControls()
                    }
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                interactionToken++
                // Remote channel keys change the live channel on the same player instance, but not
                // while the track panel is open: the audio and subtitle tracks on screen belong to
                // the channel being watched, and a zap would swap them under the viewer's hands.
                // Back closes the panel, and the keys work again.
                val zap = currentZap
                when {
                    zap == null -> false
                    settingsOpen -> false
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
        videoSurface()

        if (mytvStyle) {
            MytvPlayerOverlay(
                request = request,
                playing = playing,
                buffering = buffering,
                failureMessage = failureMessage,
                statusMessage = statusMessage,
                controlsVisible = controlsVisible,
                settingsOpen = settingsOpen,
                positionMs = positionMs,
                durationMs = durationMs,
                seekable = !request.isLive && durationMs > 0 && controller.isSeekable,
                audioTracks = state.audioTracks,
                textTracks = state.textTracks,
                videoScale = videoScale,
                muted = muted,
                onTogglePlay = {
                    controller.togglePlay()
                    interactionToken++
                },
                onSeekBy = { delta ->
                    controller.seekBy(delta)
                    interactionToken++
                },
                onSeekTo = { target ->
                    controller.seekTo(target)
                    interactionToken++
                },
                onRetry = { controller.retry() },
                onClose = { closePlayer() },
                onToggleSettings = {
                    settingsOpen = !settingsOpen
                    interactionToken++
                },
                onCloseSettings = {
                    settingsOpen = false
                    interactionToken++
                },
                onSelectAudio = { controller.selectAudioTrack(it) },
                onSelectText = { controller.selectTextTrack(it) },
                onSelectScale = { controller.setVideoScale(it) },
                onToggleMute = { controller.setMuted(!muted) },
                onInteraction = { interactionToken++ },
                safePadding = safePadding,
            )
        } else {
        // The seek acknowledgement sits on the side that was tapped: centre-left and centre-right
        // are the only parts of the screen the title, the close button, the control bar, Media3's own
        // subtitles and the track panel leave free.
        seekFeedback?.let { feedback ->
            SeekFeedbackPill(
                deltaMs = feedback.deltaMs,
                side = feedback.side,
                modifier = Modifier
                    .align(
                        if (feedback.side == SeekSide.LEFT) {
                            Alignment.CenterStart
                        } else {
                            Alignment.CenterEnd
                        },
                    )
                    .padding(safePadding)
                    .padding(horizontal = 40.dp),
            )
        }

        // Title block follows the same visibility rules as the rest of the overlay.
        OverlayAlpha(visible = controlsVisible) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(safePadding)
                    // Touch keeps the title clear of the audio and close buttons in the corner;
                    // television only has the close button there.
                    .padding(start = 24.dp, top = 18.dp, end = if (touchFirst) 148.dp else 120.dp)
                    .background(Glass, RoundedCornerShape(Radius.md))
                    .border(1.dp, GlassEdge, RoundedCornerShape(Radius.md))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                if (request.isLive) {
                    Text(
                        text = stringResource(R.string.player_live).uppercase(),
                        style = Type.eyebrow,
                        maxLines = 1,
                    )
                }
                Text(
                    text = request.title,
                    style = Type.headline,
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
                    style = Type.caption,
                )
            }
        }

        // The X follows the overlay on a phone so the video can play clean; on TV it stays
        // visible for the remote. On a phone the audio button shares the corner with it: the two
        // buttons sit in one row so neither can drift into the title or the status message.
        // A failure dims the whole screen from a layer drawn above this corner, so on a phone the
        // corner is lifted over that layer while the error is up: the X is then both seen and
        // tapped where it has always been. The television keeps its old stacking.
        OverlayAlpha(
            visible = controlsVisible || !touchFirst,
            modifier = Modifier.zIndex(if (touchFirst && failure != null) 1f else 0f),
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(safePadding)
                    .padding(top = 16.dp, end = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The track panel already exists and is built for touch; this is only a second way
                // in to it. Tapping the note while the panel is open closes it again.
                if (touchFirst && failure == null) {
                    PlayerCircleButton(
                        description = stringResource(R.string.player_audio_description),
                        onActivate = {
                            settingsOpen = !settingsOpen
                            interactionToken++
                        },
                        modifier = Modifier.testTag("btn_player_audio"),
                        icon = painterResource(R.drawable.ic_player_audio),
                    )
                }
                PlayerCircleButton(
                    description = stringResource(R.string.player_close_description),
                    onActivate = { closePlayer() },
                    modifier = Modifier
                        .focusRequester(closeFocus)
                        // Down from the X goes straight into the control bar. A geometric search
                        // from the corner landed on the video's interop view instead, which took
                        // the focus away from Compose and left the player without any focused
                        // node. One focus area at a time: while the control bar is up the X leaves
                        // the focus tree, so Right/Left walk the bar instead of jumping to the
                        // corner button. When the bar is gone the X holds the focus, so a remote
                        // key still reaches the player and can bring the bar back.
                        .focusProperties {
                            canFocus = !controlsVisible || failure != null
                            // While the error panel is up the control bar below is not composed,
                            // so a geometric DOWN from this corner landed on the video's interop
                            // view, which took the focus out of Compose and left the player with
                            // no focused node at all. The X now names the panel's first button
                            // instead, and the panel names the X back.
                            if (failure != null) down = retryFocus
                        }
                        .testTag("btn_close_player"),
                    icon = painterResource(R.drawable.ic_player_close),
                )
            }
        }

        // Touch only: one round pause/play in the bottom-left corner, where a thumb reaches it. It
        // follows the overlay exactly like the two buttons in the top corner, and it is a real
        // button, not a picture: a press toggles playback through the same controller call the
        // television's bar uses.
        // Touch only: the transport row along the bottom. The round pause/play keeps its corner and
        // its 52 dp; the timeline fills the rest of the width, directly under its own time labels.
        // A live stream, an unknown duration and unseekable media leave the row with the button
        // alone, so nothing looks seekable when it is not.
        if (touchFirst && failure == null) {
            OverlayAlpha(visible = controlsVisible) {
                val rowDensity = LocalDensity.current
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        // Measured before the insets and the padding are applied, so the value
                        // includes them: it is the full distance from the bottom edge the pill
                        // has to clear.
                        .onSizeChanged { size ->
                            transportRowHeight = with(rowDensity) { size.height.toDp() }
                        }
                        .padding(safePadding)
                        .padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PlayerCircleButton(
                        description = stringResource(
                            if (playing) {
                                R.string.player_pause_description
                            } else {
                                R.string.player_play_description
                            },
                        ),
                        onActivate = {
                            controller.togglePlay()
                            interactionToken++
                        },
                        modifier = Modifier.testTag("btn_play_pause"),
                        icon = painterResource(
                            if (playing) R.drawable.ic_playback_pause else R.drawable.ic_playback_play,
                        ),
                    )
                    if (timelineAvailable) {
                        PlayerTimeline(
                            positionMs = timelinePositionMs,
                            durationMs = durationMs,
                            previewMs = seekPreviewMs,
                            enabled = timelineEnabled,
                            description = stringResource(R.string.player_timeline_description),
                            onSeekTo = { target ->
                                // The controller refuses live, an unknown duration and unseekable
                                // media itself, so a stray value can never become a seek. The label
                                // shows the clamped target the rail actually applied.
                                if (controller.seekTo(target)) {
                                    timelineSeekMs = target.coerceIn(
                                        minimumValue = 0L,
                                        maximumValue = (durationMs - SEEK_END_GUARD_MS)
                                            .coerceAtLeast(0L),
                                    )
                                    // A timeline move is a new interaction: an open tap series must
                                    // not continue from the position before it.
                                    seekTaps.reset()
                                    seekFeedback = null
                                    interactionToken++
                                }
                            },
                            onPreview = { seekPreviewMs = it },
                            // BACK on a phone with a keyboard attached leaves the player, exactly
                            // as it does anywhere else; the rail must not swallow it.
                            onExit = onBack,
                            onSeekingChange = { active ->
                                seeking = active
                                // A drag is a new interaction too, even if it is cancelled and
                                // never seeks: the pending tap series is dropped as the finger
                                // lands on the timeline.
                                if (active) {
                                    seekTaps.reset()
                                    seekFeedback = null
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (buffering && failure == null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    // The pill sits in the bottom corner, so it has to clear the same bands the
                    // close button does; otherwise it would be drawn inside the navigation bar's
                    // strip on a phone in landscape.
                    .padding(safePadding)
                    // The control bar owns the bottom of the screen while it is visible; the pill
                    // sits above it so it never covers the time or the play head.
                    .padding(
                        end = Space.xl,
                        bottom = when {
                            !touchFirst && controlsVisible -> CONTROL_BAR_CLEARANCE
                            // The phone's transport row owns the bottom while it is up; the pill
                            // sits above the row as it is actually laid out.
                            touchFirst && controlsVisible -> timelineClearance(transportRowHeight)
                            else -> Space.xl
                        },
                    )
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(Glass)
                    .border(1.dp, GlassEdge, RoundedCornerShape(Radius.pill))
                    .padding(horizontal = Space.lg, vertical = Space.sm)
                    .testTag("player_buffering_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Accent),
                )
                Text(
                    text = stringResource(R.string.player_buffering),
                    style = Type.caption.copy(color = TextPrimary),
                )
            }
        }

        statusMessage?.let { message ->
            Text(
                text = message,
                style = Type.caption.copy(color = AccentSoft),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    // Same safe geometry as the rest of the overlay: the notice keeps out of the
                    // navigation bar's strip and the bottom gesture area too.
                    .padding(safePadding)
                    .padding(start = Space.xl, bottom = 96.dp)
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(Glass)
                    .border(1.dp, GlassEdge, RoundedCornerShape(Radius.pill))
                    .padding(horizontal = Space.lg, vertical = Space.sm)
                    .testTag("player_status_message"),
            )
        }

        // Audio, subtitles and picture format. It sits above the control bar rather than replacing
        // it, so play/pause and the channel keys stay one press away.
        if (settingsOpen && failure == null) {
            PlayerTrackPanel(
                audioTracks = state.audioTracks,
                textTracks = state.textTracks,
                videoScale = videoScale,
                onSelectAudio = {
                    controller.selectAudioTrack(it)
                    interactionToken++
                },
                onSelectText = {
                    controller.selectTextTrack(it)
                    interactionToken++
                },
                onSelectScale = {
                    controller.setVideoScale(it)
                    interactionToken++
                },
                onClose = {
                    settingsOpen = false
                    interactionToken++
                },
                closeFocus = panelCloseFocus,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(safePadding)
                    .padding(end = 24.dp),
            )
        }

        // The bottom bar belongs to the television: it carries the remote's focus chain, the seek
        // rail, the time readout and the channel buttons. A touch player has the round buttons and
        // the tap seek instead, and never composes this row.
        if (failure == null && !touchFirst) {
            OverlayAlpha(visible = controlsVisible) {
                PlayerControls(
                    playing = playing,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    onZap = zapUnlessPanelOpen,
                    onOpenSettings = {
                        settingsOpen = true
                        interactionToken++
                    },
                    onTogglePlay = {
                        controller.togglePlay()
                        interactionToken++
                    },
                    onSeekBack = {
                        controller.seekBy(-SKIP_MS)
                        interactionToken++
                    },
                    onSeekForward = {
                        controller.seekBy(SKIP_MS)
                        interactionToken++
                    },
                    onSeekTo = { target ->
                        controller.seekTo(target)
                        interactionToken++
                    },
                    seekPreviewMs = seekPreviewMs,
                    seekingAllowed = seekingAllowed,
                    seekRailFocus = seekRailFocus,
                    onSeekPreview = { seekPreviewMs = it },
                    onSeekingChange = { seeking = it },
                    // The bar is composed while the rail is focusable, so the play button is
                    // already in the tree and can take the focus synchronously.
                    onExitSeekRail = { playFocus.requestFocus() },
                    playFocus = playFocus,
                    settingsFocus = settingsFocus,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(safePadding)
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                )
            }
        }

        failureMessage?.let { message ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xF2000000))
                    // The error panel is centred, but on a phone with a bar shown its card must
                    // not slide under the system bars either.
                    .padding(safePadding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Space.lg),
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .clip(RoundedCornerShape(Radius.lg))
                        .background(Glass)
                        .border(1.dp, GlassEdge, RoundedCornerShape(Radius.lg))
                        .padding(Space.xxl),
                ) {
                    Text(
                        text = stringResource(R.string.player_failed),
                        style = Type.headline,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = message,
                        style = Type.body.copy(color = Color(0xFFFF8A80)),
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.player_tip),
                        style = Type.caption,
                        textAlign = TextAlign.Center,
                    )
                    // The panel is the only thing on screen while the error is up, so its two
                    // buttons name each other and close the ring: DOWN walks Try again → Back,
                    // UP walks Back → Try again → the X, and LEFT/RIGHT stay on the button. A
                    // geometric search from here used to fall through to the video surface or to
                    // nothing, and the remote was left without a focused node.
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TvButton(
                            label = stringResource(R.string.retry),
                            onClick = { controller.retry() },
                            variant = ButtonVariant.PRIMARY,
                            modifier = Modifier
                                .focusRequester(retryFocus)
                                .focusProperties {
                                    up = closeFocus
                                    down = backFocus
                                    left = retryFocus
                                    right = retryFocus
                                }
                                .testTag("btn_retry_playback"),
                        )
                        TvButton(
                            label = stringResource(R.string.back),
                            onClick = { closePlayer() },
                            variant = ButtonVariant.GHOST,
                            modifier = Modifier
                                .focusRequester(backFocus)
                                .focusProperties {
                                    up = retryFocus
                                    down = backFocus
                                    left = backFocus
                                    right = backFocus
                                }
                                .testTag("btn_playback_back"),
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun OverlayAlpha(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        label = "playerOverlayAlpha",
    )
    // A fully transparent overlay must not stay in the tree: its buttons would still be touch
    // targets on a hidden phone overlay.
    // Compose the content as soon as it is visible, not when the fade has started: the close
    // button points Down at the control bar, and a focus property that names a requester of a bar
    // that is not in the tree yet makes the focus search throw.
    if (visible || alpha > 0.01f) {
        Box(
            modifier = modifier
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
    onOpenSettings: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onSeekTo: (Long) -> Unit,
    seekPreviewMs: Long?,
    seekingAllowed: Boolean,
    seekRailFocus: FocusRequester,
    onSeekPreview: (Long?) -> Unit,
    onSeekingChange: (Boolean) -> Unit,
    onExitSeekRail: () -> Unit,
    playFocus: FocusRequester,
    settingsFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    // The bar's focus neighbours are declared instead of left to the geometric search: on a
    // television the search between the buttons stopped working as soon as the rail was added
    // below them, so `RIGHT` from play/pause never reached the ±10 s buttons or the tracks
    // button. The chain below is the reading order of the bar and nothing else changes.
    val seekBackFocus = remember { FocusRequester() }
    val seekForwardFocus = remember { FocusRequester() }
    val channelPrevFocus = remember { FocusRequester() }
    val channelNextFocus = remember { FocusRequester() }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.lg))
            .background(Glass)
            .border(1.dp, GlassEdge, RoundedCornerShape(Radius.lg))
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvButton(
                label = stringResource(if (playing) R.string.player_pause else R.string.player_play),
                onClick = onTogglePlay,
                variant = ButtonVariant.PRIMARY,
                modifier = Modifier
                    .focusRequester(playFocus)
                    // Down from play/pause lands on the seek rail; without a rail there is nothing
                    // below to focus and the geometric search is left alone.
                    .focusProperties {
                        right = seekBackFocus
                        if (seekingAllowed) down = seekRailFocus
                    }
                    .testTag("btn_play_pause"),
            )
            TvButton(
                label = stringResource(R.string.player_seek_back),
                onClick = onSeekBack,
                modifier = Modifier
                    .focusRequester(seekBackFocus)
                    .focusProperties {
                        left = playFocus
                        right = seekForwardFocus
                        if (seekingAllowed) down = seekRailFocus
                    }
                    .testTag("btn_seek_back"),
            )
            TvButton(
                label = stringResource(R.string.player_seek_forward),
                onClick = onSeekForward,
                modifier = Modifier
                    .focusRequester(seekForwardFocus)
                    .focusProperties {
                        left = seekBackFocus
                        right = if (onZap != null) channelPrevFocus else settingsFocus
                        if (seekingAllowed) down = seekRailFocus
                    }
                    .testTag("btn_seek_forward"),
            )
            if (onZap != null) {
                TvButton(
                    label = stringResource(R.string.player_channel_prev),
                    onClick = { onZap(-1) },
                    modifier = Modifier
                        .focusRequester(channelPrevFocus)
                        .focusProperties {
                            left = seekForwardFocus
                            right = channelNextFocus
                            if (seekingAllowed) down = seekRailFocus
                        }
                        .testTag("btn_channel_prev"),
                )
                TvButton(
                    label = stringResource(R.string.player_channel_next),
                    onClick = { onZap(1) },
                    modifier = Modifier
                        .focusRequester(channelNextFocus)
                        .focusProperties {
                            left = channelPrevFocus
                            right = settingsFocus
                            if (seekingAllowed) down = seekRailFocus
                        }
                        .testTag("btn_channel_next"),
                )
            }
            TvButton(
                label = stringResource(R.string.player_settings),
                onClick = onOpenSettings,
                modifier = Modifier
                    .focusRequester(settingsFocus)
                    .focusProperties {
                        left = if (onZap != null) channelNextFocus else seekForwardFocus
                        // The tracks button sits above the rail's right end: down must land on the
                        // rail, not disappear into the time readout.
                        if (seekingAllowed) down = seekRailFocus
                    }
                    .testTag("btn_player_tracks"),
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = stringResource(
                    R.string.player_time,
                    formatClock(seekPreviewMs ?: positionMs),
                    if (durationMs > 0) {
                        formatClock(durationMs)
                    } else {
                        stringResource(R.string.player_live)
                    },
                ),
                style = Type.numeric,
            )
        }

        // VOD gets the rail: focusable with the remote, draggable on a phone, and the only place a
        // seek can start. Live and unknown durations keep the plain line, because there is nothing
        // to search there - a live stream must never look seekable.
        if (seekingAllowed) {
            PlayerSeekRail(
                positionMs = positionMs,
                durationMs = durationMs,
                enabled = true,
                onSeekTo = onSeekTo,
                onPreview = onSeekPreview,
                onSeekingChange = onSeekingChange,
                onExit = onExitSeekRail,
                focusRequester = seekRailFocus,
                modifier = Modifier.focusProperties { up = playFocus },
            )
        } else {
            // A rounded track with a bright play head: the position should be readable in one glance
            // from a sofa, and a 4 dp line alone was not.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(Color(0x2EFFFFFF)),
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
}

/**
 * A round overlay button: the close button's recipe, shared by all three touch buttons.
 *
 * 52 dp is a comfortable thumb target, the glass surface belongs to the overlay, and the focus ring
 * is kept for remotes and keyboards on touch devices. [icon] draws a vector, so the button has no
 * text child: a text inside it would be its own accessibility node and the button's name and action
 * would then be read from two nodes instead of one.
 */
@Composable
private fun PlayerCircleButton(
    description: String,
    // Not `onClick`: inside `semantics` that name is the accessibility action, and the parameter
    // would shadow it.
    onActivate: () -> Unit,
    icon: Painter,
    modifier: Modifier = Modifier,
) {
    val shape = CircleShape
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "circleButtonScale")
    val border by animateColorAsState(
        targetValue = if (focused) Color.White else Color(0x66FFFFFF),
        label = "circleButtonBorder",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(52.dp)
            .clip(shape)
            .background(Glass)
            .border(if (focused) 2.5.dp else 1.5.dp, border, shape)
            .onFocusChanged { focused = it.isFocused }
            // Activate on OK/Enter here as well: in touch mode `clickable` does not take the key,
            // so the remote would focus the button without being able to press it.
            .onPreviewKeyEvent { event ->
                val activate = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter
                if (activate && event.type == KeyEventType.KeyUp) {
                    onActivate()
                    true
                } else {
                    false
                }
            }
            .clickable(onClick = onActivate)
            // In the same chain as `clickable`, so the name and the click action reach one
            // accessibility node: `clickable` supplies the click action and this adds the name to
            // the same node. The face of the button is an icon and not a text for the same reason:
            // a text child carries semantics of its own, and the name then lands on a node of its
            // own below the clickable one.
            // `focusable` keeps the focus target of this button, also in touch mode where
            // `clickable` alone does not make it focusable.
            .focusable()
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** One visible acknowledgement of a tap seek series. [id] restarts the dismissal timer. */
private data class SeekFeedback(val deltaMs: Long, val side: SeekSide, val id: Int)

/**
 * The seek acknowledgement: a quiet pill on the half of the video that was tapped.
 *
 * The sign comes from the series' net move, not from the side: after tapping forward the viewer can
 * tap left and still be ahead of where the series started, and the pill must say `+30 sek` then.
 */
@Composable
private fun SeekFeedbackPill(deltaMs: Long, side: SeekSide, modifier: Modifier = Modifier) {
    val seconds = (abs(deltaMs) / 1_000L).coerceAtLeast(1L).toInt()
    Text(
        text = if (deltaMs > 0L) {
            stringResource(R.string.player_seek_feedback_forward, seconds)
        } else {
            stringResource(R.string.player_seek_feedback_back, seconds)
        },
        style = Type.body.copy(color = TextPrimary),
        modifier = modifier
            .clip(RoundedCornerShape(Radius.pill))
            .background(Glass)
            .border(1.dp, GlassEdge, RoundedCornerShape(Radius.pill))
            .padding(horizontal = Space.lg, vertical = Space.sm)
            .testTag("seek_feedback"),
    )
}

/** Transient notice in the overlay; text is resolved here, never inside the engine. */
private fun noticeText(context: Context, notice: PlaybackNotice): String = when (notice.kind) {
    PlaybackNotice.Kind.RECONNECTING ->
        context.getString(R.string.player_reconnecting, notice.attempt, notice.maxAttempts)

    PlaybackNotice.Kind.TRYING_NEXT_FORMAT -> context.getString(R.string.player_trying_next)
    PlaybackNotice.Kind.RESUMED_FROM ->
        context.getString(R.string.player_resume_from, formatClock(notice.positionMs))

    PlaybackNotice.Kind.NETWORK_OFFLINE -> context.getString(R.string.player_network_offline)
    PlaybackNotice.Kind.NETWORK_WAITING -> context.getString(R.string.player_network_waiting)
}

/** The same message the inline player used to build, now from an engine-independent failure. */
private fun describeFailure(
    context: Context,
    request: PlaybackRequest,
    failure: PlaybackFailure,
): String = buildString {
    append(context.getString(R.string.player_error_title, request.title))
    append("\n")
    append(
        if (failure.candidateCount > 1) {
            context.getString(R.string.player_error_all_formats, failure.candidateCount)
        } else {
            context.getString(R.string.player_error_stream)
        },
    )
    append("\n")
    append(reasonText(context, failure))
}

private fun reasonText(context: Context, failure: PlaybackFailure): String = when (failure.reason) {
    PlaybackFailureReason.HTTP -> context.getString(R.string.player_reason_http)
    PlaybackFailureReason.NETWORK -> context.getString(R.string.player_reason_network)
    PlaybackFailureReason.TIMEOUT -> context.getString(R.string.player_reason_timeout)
    PlaybackFailureReason.NOT_FOUND -> context.getString(R.string.player_reason_not_found)
    PlaybackFailureReason.PARSE -> context.getString(R.string.player_reason_parse)
    PlaybackFailureReason.DECODER -> context.getString(R.string.player_reason_decoder)
    PlaybackFailureReason.OTHER -> context.getString(R.string.player_reason_code, failure.codeName)
    PlaybackFailureReason.START_TIMEOUT -> context.getString(R.string.player_reason_start_timeout)
    PlaybackFailureReason.STALLED -> context.getString(R.string.player_reason_stalled)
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

private const val CONTROLS_HIDE_MS = 6_000L

/** How long the seek acknowledgement stays on screen. */
private const val SEEK_FEEDBACK_MS = 800L

/**
 * Bottom offset for the buffering pill while the control bar is on screen: the bar's own height
 * plus its outer padding, so the two never overlap.
 */
private val CONTROL_BAR_CLEARANCE = 124.dp

/**
 * Minimum bottom offset for the buffering pill above the phone's transport row: the row's 16 dp
 * inset, the 52 dp button and another 16 dp of air. [timelineClearance] raises it when the system
 * text size grows the row beyond that.
 */
private val TIMELINE_CLEARANCE = 84.dp

/**
 * Bottom offset for the buffering pill above the phone's transport row.
 *
 * [TIMELINE_CLEARANCE] is the approved 84 dp for normal text. The row is not always 74 dp: at 2.0x
 * system text the labels grow it to 90 dp, and a constant would leave the pill on top of the time
 * readout. Reading the measured row keeps the normal size exactly as approved and moves the pill
 * only when the row actually grows. The television never takes this branch.
 */
internal fun timelineClearance(rowHeight: Dp): Dp =
    maxOf(TIMELINE_CLEARANCE, rowHeight + Space.sm)

/** How long a timeline seek's target stays on the labels before the polled position takes over. */
private const val TIMELINE_CONFIRM_MS = 1_500L
private const val SKIP_MS = 10_000L
private const val PROGRESS_SAVE_INTERVAL_MS = 10_000L

/**
 * Everything that can hide or swallow part of the player: the bars, the cutout and - unlike
 * `WindowInsets.safeDrawing` - the gesture strips on the sides and at the bottom. The strips exist
 * whether or not the bars are hidden, so they have to be asked for explicitly; `safeDrawing` is
 * zero in this fullscreen window and was the reason the close button ended up in the navigation
 * bar's band in the first place.
 */
private val SAFE_INSET_TYPES: Int = WindowInsetsCompat.Type.systemBars() or
    WindowInsetsCompat.Type.displayCutout() or
    WindowInsetsCompat.Type.systemGestures() or
    WindowInsetsCompat.Type.mandatorySystemGestures()

/**
 * How far the overlay has to keep from each window edge, in pixels.
 *
 * Coordinates: [viewBounds] and [frameBounds] are both in **display pixels**. [viewBounds] is the
 * player view's own rectangle on the display (`getLocationOnScreen` plus its measured size);
 * [frameBounds] is the frame the platform counts as visible for this window, as
 * `View.getWindowVisibleDisplayFrame` reports it. [insets] are **window-relative** distances: how
 * far each system area reaches inwards from the window's own edge.
 *
 * Both sources describe the same band from different ends, so they are combined with `maxOf` per
 * edge - never added. A window that starts after a display cutout reports no left inset (the window
 * already excludes it) but sits to the right of its visible frame; a window underneath a hidden
 * navigation bar reports a right inset but no frame gap. Taking the larger value per edge covers
 * both, and a sum would double count every band the two agree on - which is what a symmetric
 * "add the left offset to the right edge" does.
 *
 * Measuring each edge against its own display edge is what keeps the overlay centred: a window in
 * the right half of a split screen has a large offset on the left but none on the right, so the
 * right edge stays untouched instead of gaining the left side's margin.
 *
 * Two things are handled here rather than at the call site, because both are geometry:
 *
 *  - **A view that has not been measured yet has no usable rectangle.** When the width or the
 *    height is zero the function returns `null` and the caller keeps the padding it already has.
 *    Computing from a 0x0 rectangle would mean "the frame extends 2204 px past the view", i.e. a
 *    right margin as wide as the screen for the first frame; the next layout pass asks again.
 *  - **The visible frame is intersected with the view before any distance is measured.** A frame
 *    that reaches past the view (a different coordinate space, a window the platform describes
 *    wider than it really is) is clipped to the view, so every gap is a distance *inside* the view
 *    by construction and can never become thousands of pixels. A frame that does not overlap the
 *    view at all, or that is empty, counts as unknown: then only the window's own insets apply.
 *    The intersection is geometry, not a magic pixel ceiling - it never hides a wrong coordinate
 *    system, it removes the part of the frame that is not inside the thing being padded.
 */
internal fun safeAreaPaddingPx(
    viewBounds: IntArray,
    insets: IntArray,
    frameBounds: IntArray?,
): IntArray? {
    // Not measured yet: 0x0 (or inside-out) rectangle. Nothing may be published from it.
    if (viewBounds[2] - viewBounds[0] <= 0 || viewBounds[3] - viewBounds[1] <= 0) return null

    // Clip the visible frame to the view, and treat a non-overlapping or empty result as unknown.
    val frame = frameBounds?.let {
        val left = maxOf(it[0], viewBounds[0])
        val top = maxOf(it[1], viewBounds[1])
        val right = minOf(it[2], viewBounds[2])
        val bottom = minOf(it[3], viewBounds[3])
        if (right <= left || bottom <= top) null else intArrayOf(left, top, right, bottom)
    }

    val left = maxOf(insets[0], frame?.let { it[0] - viewBounds[0] } ?: 0)
    val top = maxOf(insets[1], frame?.let { it[1] - viewBounds[1] } ?: 0)
    val right = maxOf(insets[2], frame?.let { viewBounds[2] - it[2] } ?: 0)
    val bottom = maxOf(insets[3], frame?.let { viewBounds[3] - it[3] } ?: 0)
    return intArrayOf(
        left.coerceAtLeast(0),
        top.coerceAtLeast(0),
        right.coerceAtLeast(0),
        bottom.coerceAtLeast(0),
    )
}

/**
 * The frame the window can show content in, in display pixels, or null while the view has no window.
 *
 * `getWindowVisibleDisplayFrame` is the public description of where this window's content is
 * actually visible: it excludes what the platform reserves above the window (a cutout, a bar, the
 * keyboard) and is reported in display coordinates, so it can be compared edge by edge with
 * `getLocationOnScreen`. `Configuration.windowConfiguration.bounds` would be the direct answer, but
 * the type of that field is not part of the public SDK.
 */
private fun windowFrameOnScreen(view: View): IntArray? {
    val frame = Rect()
    view.getWindowVisibleDisplayFrame(frame)
    if (frame.isEmpty) return null
    return intArrayOf(frame.left, frame.top, frame.right, frame.bottom)
}

/**
 * The padding the player overlay keeps from the system, measured per edge from the visible frame and
 * the window's own insets (see [safeAreaPaddingPx]).
 *
 * Read on every layout pass instead of through a window-insets listener, so Compose keeps its own
 * insets untouched; the values only change when the window is laid out again (rotation, resize, a
 * changed bar configuration), which is exactly when this runs. Because the insets are read with
 * `getInsetsIgnoringVisibility`, a transient bar swiped into view does not move the overlay.
 */
@Composable
internal fun rememberWindowSafePadding(): PaddingValues {
    val view = LocalView.current
    val density = LocalDensity.current
    var padding by remember { mutableStateOf(PaddingValues(0.dp)) }
    DisposableEffect(view, density) {
        fun update() {
            // Before the first layout the view has no size, and a rectangle built from 0x0 would
            // turn the whole display into a margin. Keep what we have and wait: the global layout
            // listener below runs again as soon as the view has been measured.
            if (view.width <= 0 || view.height <= 0) return
            val windowInsets = ViewCompat.getRootWindowInsets(view) ?: return
            val safe = windowInsets.getInsetsIgnoringVisibility(SAFE_INSET_TYPES)
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            val px = safeAreaPaddingPx(
                viewBounds = intArrayOf(
                    location[0],
                    location[1],
                    location[0] + view.width,
                    location[1] + view.height,
                ),
                insets = intArrayOf(safe.left, safe.top, safe.right, safe.bottom),
                frameBounds = windowFrameOnScreen(view),
            ) ?: return
            padding = with(density) {
                PaddingValues(
                    start = px[0].toDp(),
                    top = px[1].toDp(),
                    end = px[2].toDp(),
                    bottom = px[3].toDp(),
                )
            }
        }
        update()
        val tree = view.viewTreeObserver
        val listener = ViewTreeObserver.OnGlobalLayoutListener { update() }
        tree.addOnGlobalLayoutListener(listener)
        onDispose { tree.removeOnGlobalLayoutListener(listener) }
    }
    return padding
}
