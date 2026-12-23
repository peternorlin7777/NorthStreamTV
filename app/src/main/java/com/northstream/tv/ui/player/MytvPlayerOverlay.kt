package com.northstream.tv.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Rational
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.northstream.tv.R
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.playback.PlaybackTrack
import com.northstream.tv.playback.VideoScale
import com.northstream.tv.ui.mytv.MytvColors
import com.northstream.tv.ui.mytv.MytvIcons
import com.northstream.tv.ui.mytv.MytvPillButton
import com.northstream.tv.ui.mytv.MytvPillStyle
import com.northstream.tv.ui.mytv.MytvType
import com.northstream.tv.ui.mytv.formatMytvClock

private val BRIGHTNESS_STEPS = listOf(1f, 0.8f, 0.6f, 0.4f, 0.25f)

/**
 * The player in the MYTVOnline+ layout (anteckningarna punkt 14): title top left, four icons top
 * right (subtitles, PiP, settings, close), the middle row brightness / rewind / play-pause /
 * forward / volume, the clock at the bottom and a thin grey progress line with a red dot.
 *
 * Everything here drives the same [PlaybackController] as the classic overlay: play/pause, seek,
 * track selection, picture format, mute and retry all go through the controller, so the player's
 * own audio is muted and the device's music volume is left alone. Screen brightness and
 * picture-in-picture are device controls and live here with the window attributes and
 * `enterPictureInPictureMode`.
 */
@Composable
internal fun MytvPlayerOverlay(
    request: PlaybackRequest,
    playing: Boolean,
    buffering: Boolean,
    failureMessage: String?,
    statusMessage: String?,
    controlsVisible: Boolean,
    settingsOpen: Boolean,
    positionMs: Long,
    durationMs: Long,
    seekable: Boolean,
    audioTracks: List<PlaybackTrack>,
    textTracks: List<PlaybackTrack>,
    videoScale: VideoScale,
    muted: Boolean,
    onTogglePlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onToggleSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onSelectAudio: (String) -> Unit,
    onSelectText: (String?) -> Unit,
    onSelectScale: (VideoScale) -> Unit,
    onToggleMute: () -> Unit,
    onInteraction: () -> Unit,
    safePadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var brightness by remember { mutableFloatStateOf(1f) }
    val panelCloseFocus = remember { FocusRequester() }

    // Brightness lives on the player window while this screen is up; leaving restores the system.
    DisposableEffect(brightness) {
        val window = context.findActivity()?.window
        if (window != null) {
            runCatching {
                window.attributes = window.attributes.apply { screenBrightness = brightness }
            }
        }
        onDispose { }
    }
    DisposableEffect(Unit) {
        onDispose {
            val window = context.findActivity()?.window
            if (window != null) {
                runCatching {
                    window.attributes = window.attributes.apply {
                        screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    }
                }
            }
        }
    }

    fun enterPictureInPicture() {
        val activity = context.findActivity() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                activity.enterPictureInPictureMode(
                    PictureInPictureParams.Builder()
                        .setAspectRatio(Rational(16, 9))
                        .build(),
                )
            }
        }
    }

    val subtitlesOn = textTracks.any { it.isSelected }
    val overlayShown = controlsVisible || settingsOpen || failureMessage != null

    Box(modifier = modifier.fillMaxSize()) {
        if (failureMessage == null && overlayShown) {
            // --- Top row: "HD - title" on the left, four icons on the right ----------------------
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(safePadding)
                    .padding(start = 18.dp, end = 8.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "HD - ${request.title}",
                    style = MytvType.cardTitle.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).testTag("mytv_player_title"),
                )
                MytvPlayerIcon(
                    icon = MytvIcons.Subtitles,
                    description = stringResource(R.string.mytv_player_subtitles),
                    onClick = {
                        if (subtitlesOn) {
                            onSelectText(null)
                        } else {
                            textTracks.firstOrNull()?.let { onSelectText(it.id) }
                        }
                        onInteraction()
                    },
                    tint = if (subtitlesOn) MytvColors.Accent else Color.White,
                    testTag = "mytv_player_subtitles",
                )
                MytvPlayerIcon(
                    icon = MytvIcons.Pip,
                    description = stringResource(R.string.mytv_player_pip),
                    onClick = { enterPictureInPicture() },
                    testTag = "mytv_player_pip",
                )
                MytvPlayerIcon(
                    icon = MytvIcons.Settings,
                    description = stringResource(R.string.mytv_player_settings),
                    onClick = {
                        onToggleSettings()
                    },
                    tint = if (settingsOpen) MytvColors.Accent else Color.White,
                    testTag = "mytv_player_settings",
                )
                MytvPlayerIcon(
                    icon = MytvIcons.Close,
                    description = stringResource(R.string.player_close_description),
                    onClick = {
                        onInteraction()
                        onClose()
                    },
                    testTag = "mytv_player_close",
                )
            }

            // --- Middle row: brightness, rewind, play/pause, forward, volume -------------------
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(safePadding)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MytvMiddleButton(
                        icon = MytvIcons.Sun,
                        description = stringResource(R.string.mytv_player_brightness),
                        onClick = {
                            val index = BRIGHTNESS_STEPS.indexOf(brightness).takeIf { it >= 0 }
                                ?: 0
                            brightness = BRIGHTNESS_STEPS[(index + 1) % BRIGHTNESS_STEPS.size]
                            onInteraction()
                        },
                        testTag = "mytv_player_brightness",
                    )
                    Text(
                        text = "${(brightness * 100).toInt()}%",
                        style = MytvType.caption.copy(fontSize = 10.sp, color = Color.White),
                    )
                }
                MytvMiddleButton(
                    icon = RewindIcon,
                    description = stringResource(R.string.mytv_player_rewind),
                    onClick = {
                        onSeekBy(-MYTV_SEEK_STEP_MS)
                        onInteraction()
                    },
                    testTag = "mytv_player_rewind",
                )
                val playDescription = stringResource(
                    if (playing) {
                        R.string.player_pause_description
                    } else {
                        R.string.player_play_description
                    },
                )
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(role = Role.Button) {
                            onTogglePlay()
                            onInteraction()
                        }
                        .semantics { contentDescription = playDescription }
                        .testTag("mytv_player_play"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (playing) MytvIcons.Pause else MytvIcons.Play,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(28.dp),
                    )
                }
                MytvMiddleButton(
                    icon = ForwardIcon,
                    description = stringResource(R.string.mytv_player_forward),
                    onClick = {
                        onSeekBy(MYTV_SEEK_STEP_MS)
                        onInteraction()
                    },
                    testTag = "mytv_player_forward",
                )
                MytvMiddleButton(
                    icon = if (muted) MytvIcons.VolumeOff else MytvIcons.VolumeOn,
                    description = stringResource(
                        if (muted) R.string.mytv_player_volume_on else R.string.mytv_player_volume_off,
                    ),
                    onClick = {
                        onToggleMute()
                        onInteraction()
                    },
                    testTag = "mytv_player_volume_center",
                )
            }

            // --- Bottom: clock, then the thin grey line with a red dot -------------------------
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(safePadding)
                    .padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (request.isLive) {
                            "LIVE · ${formatMytvClock(positionMs)}"
                        } else if (durationMs > 0) {
                            "${formatMytvClock(positionMs)} / ${formatMytvClock(durationMs)}"
                        } else {
                            formatMytvClock(positionMs)
                        },
                        style = MytvType.numeric.copy(fontSize = 11.sp, color = Color(0xFFC7C7CC)),
                        modifier = Modifier.testTag("mytv_player_clock"),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    if (buffering) {
                        CircularProgressIndicator(
                            color = MytvColors.Accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp).testTag("player_buffering_pill"),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                if (!request.isLive && durationMs > 0) {
                    MytvProgressLine(
                        positionMs = positionMs,
                        durationMs = durationMs,
                        enabled = seekable && failureMessage == null,
                        onSeekTo = { target ->
                            onSeekTo(target)
                            onInteraction()
                        },
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF5A5A5E)),
                    )
                }
            }

            statusMessage?.let { message ->
                Text(
                    text = message,
                    style = MytvType.caption.copy(color = Color.White),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(safePadding)
                        .padding(start = 18.dp, bottom = 62.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xB3000000))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("player_status_message"),
                )
            }
        }

        if (failureMessage == null && buffering && !overlayShown) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
                    .testTag("player_buffering_pill"),
            )
        }

        // The track/picture panel is the existing one, opened from the gear.
        if (settingsOpen && failureMessage == null) {
            PlayerTrackPanel(
                audioTracks = audioTracks,
                textTracks = textTracks,
                videoScale = videoScale,
                onSelectAudio = { id ->
                    onSelectAudio(id)
                    onInteraction()
                },
                onSelectText = { id ->
                    onSelectText(id)
                    onInteraction()
                },
                onSelectScale = { scale ->
                    onSelectScale(scale)
                    onInteraction()
                },
                onClose = onCloseSettings,
                closeFocus = panelCloseFocus,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(safePadding)
                    .padding(horizontal = 16.dp),
            )
        }

        failureMessage?.let { message ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xF2000000))
                    .padding(safePadding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MytvColors.Card)
                        .border(1.dp, MytvColors.FieldBorder, RoundedCornerShape(16.dp))
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.player_failed),
                        style = MytvType.cardTitle.copy(fontSize = 18.sp),
                    )
                    Text(
                        text = message,
                        style = MytvType.body.copy(color = Color(0xFFFF8A80), fontSize = 13.sp),
                    )
                    Text(
                        text = stringResource(R.string.player_tip),
                        style = MytvType.caption,
                    )
                    MytvPillButton(
                        label = stringResource(R.string.retry),
                        onClick = onRetry,
                        style = MytvPillStyle.WHITE,
                        leadingIcon = MytvIcons.Refresh,
                        modifier = Modifier.fillMaxWidth().testTag("btn_retry_playback"),
                    )
                    MytvPillButton(
                        label = stringResource(R.string.back),
                        onClick = onClose,
                        style = MytvPillStyle.DARK,
                        modifier = Modifier.fillMaxWidth().testTag("btn_playback_back"),
                    )
                }
            }
        }
    }
}

@Composable
private fun MytvPlayerIcon(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    testTag: String,
    tint: Color = Color.White,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun MytvMiddleButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color(0x66000000))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Thin grey line; the watched part is white and the playhead is a red dot. */
@Composable
private fun MytvProgressLine(
    positionMs: Long,
    durationMs: Long,
    enabled: Boolean,
    onSeekTo: (Long) -> Unit,
) {
    val fraction = if (durationMs > 0) {
        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    fun targetAt(x: Float, width: Int): Long {
        if (width <= 0) return 0L
        val f = (x / width).coerceIn(0f, 1f)
        return (f * durationMs).toLong().coerceIn(0L, (durationMs - 500L).coerceAtLeast(0L))
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp)
            .testTag("mytv_player_timeline")
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                if (enabled) {
                    setProgress { target ->
                        val clamped = target.coerceIn(0f, 1f)
                        onSeekTo(
                            (clamped * durationMs).toLong()
                                .coerceIn(0L, (durationMs - 500L).coerceAtLeast(0L)),
                        )
                        true
                    }
                }
            }
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(durationMs) {
                            detectTapGestures { offset ->
                                onSeekTo(targetAt(offset.x, size.width))
                            }
                        }
                        .pointerInput(durationMs) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    onSeekTo(targetAt(offset.x, size.width))
                                },
                                onDrag = { change, _ ->
                                    onSeekTo(targetAt(change.position.x, size.width))
                                },
                            )
                        }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF5A5A5E)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(3.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFFB0B0B5)),
        )
        Box(
            modifier = Modifier
                .offset(x = (maxWidth - 12.dp) * fraction)
                .size(12.dp)
                .clip(CircleShape)
                .background(MytvColors.Red),
        )
    }
}

private const val MYTV_SEEK_STEP_MS = 10_000L

private val RewindIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "MytvRewind",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.White)) {
            moveTo(11f, 18f)
            lineTo(3f, 12f)
            lineTo(11f, 6f)
            close()
            moveTo(21f, 18f)
            lineTo(13f, 12f)
            lineTo(21f, 6f)
            close()
        }
    }.build()
}

private val ForwardIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "MytvForward",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.White)) {
            moveTo(13f, 18f)
            lineTo(21f, 12f)
            lineTo(13f, 6f)
            close()
            moveTo(3f, 18f)
            lineTo(11f, 12f)
            lineTo(3f, 6f)
            close()
        }
    }.build()
}

