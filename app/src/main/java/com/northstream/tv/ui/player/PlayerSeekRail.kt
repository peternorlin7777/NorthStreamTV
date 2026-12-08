package com.northstream.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.northstream.tv.R
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.AccentSoft
import com.northstream.tv.ui.theme.Radius
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * The seek rail: the progress bar made usable, for VOD only.
 *
 * The rail is a single control with two ways in, because the TV and the phone share it:
 *
 * - **Remote:** the rail is a focus target. `LEFT`/`RIGHT` seek [SEEK_STEP_MS] at a time, `BACK`
 *   leaves the rail (the host moves the focus back to play/pause) without closing playback.
 * - **Touch:** a tap seeks where it lands, a drag previews the position under the finger and seeks
 *   **once**, when the finger lifts. One gesture is one seek, so a drag can never flood the engine.
 *
 * It is only composed when seeking is allowed (VOD with a known duration), so a live stream has no
 * searchable progress bar and nothing focusable that looks like one. Clamping to the media belongs
 * to [com.northstream.tv.playback.PlaybackController.seekTo]; this composable only reports the
 * position the viewer picked, never past the end.
 *
 * The preview is lifted to the host through [onPreview] so the time readout above the rail can show
 * where the finger is before the seek happens.
 *
 * Phase 12.8: [tag], [height], [thumbSize] and [description] are parameters so the phone's timeline
 * can reuse the same drag/tap model at a thumb-sized height. Every default preserves the television
 * bar exactly: same tag, same 28 dp rail, same description and the same focus behaviour.
 */
@Composable
internal fun PlayerSeekRail(
    positionMs: Long,
    durationMs: Long,
    enabled: Boolean,
    onSeekTo: (Long) -> Unit,
    onPreview: (Long?) -> Unit,
    onSeekingChange: (Boolean) -> Unit,
    onExit: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    tag: String = "player_seek_rail",
    height: Dp = RAIL_HEIGHT,
    thumbSize: Dp = THUMB_SIZE,
    description: String? = null,
) {
    val description = description ?: stringResource(R.string.player_seek_rail)
    val density = LocalDensity.current
    var focused by remember { mutableStateOf(false) }
    var previewMs by remember { mutableStateOf<Long?>(null) }
    // The position the next key press steps from. The host polls the real position once a second,
    // and the player keeps running while the viewer steps, so repeated presses would otherwise
    // drift (or land on the same frame). Stepping continues from the last target until the rail is
    // left; a seek made anywhere else (the ±10 s buttons, a resume) starts from the real position
    // again because the focus has left the rail in between.
    var pendingMs by remember { mutableStateOf<Long?>(null) }
    val currentMs = pendingMs ?: positionMs
    val accessible = enabled && durationMs > 0

    fun targetAt(x: Float, width: Int): Long {
        if (width <= 0 || durationMs <= 0) return 0L
        val fraction = (x / width).coerceIn(0f, 1f)
        return (fraction * durationMs).roundToLong()
    }

    fun showPreview(value: Long?) {
        previewMs = value
        onPreview(value)
    }

    val shown = previewMs ?: currentMs
    val fraction = if (durationMs > 0) {
        (shown.toFloat() / durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .testTag(tag)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                // A rail that cannot be used says so, instead of silently ignoring the remote.
                if (!accessible) disabled()
            }
            .focusProperties { canFocus = accessible }
            .focusRequester(focusRequester)
            .onFocusChanged { focusState ->
                focused = focusState.isFocused
                if (!focusState.isFocused) pendingMs = null
            }
            .onPreviewKeyEvent { event ->
                if (!accessible || event.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                // Only the focused rail reacts: the arrows never reach a seek from anywhere else.
                when (event.key) {
                    Key.DirectionLeft -> {
                        val target = currentMs - SEEK_STEP_MS
                        pendingMs = target
                        onSeekTo(target)
                        true
                    }

                    Key.DirectionRight -> {
                        val target = currentMs + SEEK_STEP_MS
                        pendingMs = target
                        onSeekTo(target)
                        true
                    }

                    Key.Back, Key.Escape -> {
                        onExit()
                        true
                    }

                    else -> false
                }
            }
            // Drag first, tap second: a drag consumes its moves, which cancels the tap detector,
            // so one gesture can never become two seeks. A cancelled drag lands in
            // `onDragCancel` and seeks nothing at all.
            .pointerInput(accessible, durationMs) {
                if (!accessible) return@pointerInput
                var dragTarget: Long? = null
                detectDragGestures(
                    onDragStart = { offset ->
                        dragTarget = targetAt(offset.x, size.width)
                        showPreview(dragTarget)
                        onSeekingChange(true)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        dragTarget = targetAt(change.position.x, size.width)
                        showPreview(dragTarget)
                    },
                    onDragEnd = {
                        onSeekingChange(false)
                        showPreview(null)
                        dragTarget?.let(onSeekTo)
                        dragTarget = null
                    },
                    onDragCancel = {
                        onSeekingChange(false)
                        showPreview(null)
                        dragTarget = null
                    },
                )
            }
            .pointerInput(accessible, durationMs) {
                if (!accessible) return@pointerInput
                detectTapGestures { offset -> onSeekTo(targetAt(offset.x, size.width)) }
            }
            .focusable(),
        // Start-aligned so the thumb's offset is measured from the left edge of the rail; a
        // centre alignment would add half the width to every offset.
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackWidthPx = with(density) { maxWidth.toPx() }
        val thumbPx = with(density) { thumbSize.toPx() }

        // The focus ring is its own layer, so the rail keeps the same 28 dp height whether the
        // border is drawn or not.
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(
                    width = if (focused) 1.5.dp else 0.dp,
                    color = if (focused) Accent else Color.Transparent,
                    shape = RoundedCornerShape(Radius.pill),
                ),
        )
        // The line itself: 5 dp of track, filled to the played fraction.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(TRACK_HEIGHT)
                .clip(RoundedCornerShape(Radius.pill))
                .background(TRACK),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction)
                    .background(Accent),
            )
        }
        // The thumb is a sibling of the line, not a child of it: the fill is only 5 dp tall, and a
        // child of it would be clipped to that height instead of drawing a round knob.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset {
                    val x = (trackWidthPx * fraction - thumbPx / 2)
                        .coerceIn(0f, (trackWidthPx - thumbPx).coerceAtLeast(0f))
                    IntOffset(x.roundToInt(), 0)
                }
                .requiredSize(thumbSize)
                .clip(CircleShape)
                .background(if (focused || previewMs != null) Accent else AccentSoft)
                .testTag("player_seek_thumb"),
        )
    }
}

/** One remote press moves this far, matching the ±10 s buttons in spirit but faster to use. */
internal const val SEEK_STEP_MS = 30_000L

/** At least 24 dp tall so a finger can hit it without aiming at the 5 dp line. */
private val RAIL_HEIGHT = 28.dp
private val TRACK_HEIGHT = 5.dp
private val THUMB_SIZE = 14.dp
private val TRACK = Color(0x2EFFFFFF)
