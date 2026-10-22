package com.northstream.tv.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import kotlinx.coroutines.delay

/**
 * Fullscreen Media3/ExoPlayer playback.
 *
 * The request carries ordered candidates (the provider's format first, then fallbacks). When a
 * format fails the player tries the next one and only shows the error panel after every
 * candidate failed, so a panel that serves `.ts` instead of `.m3u8` still plays.
 */
@Composable
fun PlayerScreen(
    request: PlaybackRequest,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var candidateIndex by remember(request) { mutableIntStateOf(0) }
    var retryToken by remember(request) { mutableIntStateOf(0) }
    var errorMessage by remember(request) { mutableStateOf<String?>(null) }
    var statusMessage by remember(request) { mutableStateOf<String?>(null) }
    var buffering by remember(request) { mutableStateOf(true) }
    var overlayVisible by remember(request) { mutableStateOf(true) }
    val retryFocus = remember { FocusRequester() }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply { playWhenReady = true }
    }

    DisposableEffect(exoPlayer, request) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val next = candidateIndex + 1
                if (next < request.sources.size) {
                    candidateIndex = next
                    statusMessage = "Formatet fungerade inte – testar nästa tillgängliga format…"
                } else {
                    buffering = false
                    errorMessage = buildString {
                        append("Kunde inte spela upp ”${request.title}”.")
                        append("\n")
                        append(
                            if (request.sources.size > 1) {
                                "Alla ${request.sources.size} format som leverantören anger nekades."
                            } else {
                                "Strömmen kunde inte öppnas."
                            },
                        )
                        append("\n")
                        append(friendlyReason(error))
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    statusMessage = null
                    errorMessage = null
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(request, candidateIndex, retryToken) {
        val candidate = request.sources.getOrNull(candidateIndex) ?: return@LaunchedEffect
        errorMessage = null
        val mediaItem = MediaItem.Builder()
            .setUri(candidate.url)
            .apply { candidate.mimeType?.let { setMimeType(it) } }
            .build()
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        exoPlayer.play()
    }

    LaunchedEffect(request.title) {
        overlayVisible = true
        delay(5_000)
        overlayVisible = false
    }

    LaunchedEffect(errorMessage) {
        if (errorMessage != null) retryFocus.requestFocusWhenReady()
    }

    KeepScreenOn()
    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    player = exoPlayer
                    useController = true
                    controllerShowTimeoutMs = 3_500
                    setShowNextButton(false)
                    setShowPreviousButton(false)
                }
            },
            update = { view -> view.player = exoPlayer },
            modifier = Modifier.fillMaxSize(),
        )

        AnimatedVisibility(
            visible = overlayVisible && errorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            Column(
                modifier = Modifier
                    .background(Color(0xB3000000))
                    .padding(horizontal = 28.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = request.title,
                    style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                )
                Text(
                    text = "${request.subtitle} · Tryck tillbaka för att stänga",
                    style = TextStyle(fontSize = 13.sp, color = TextMuted),
                )
            }
        }

        if (buffering && errorMessage == null) {
            Text(
                text = "Buffrar…",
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
                    .padding(20.dp)
                    .background(Color(0xCC000000))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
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
                        text = "Uppspelningen misslyckades",
                        style = TextStyle(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                        ),
                    )
                    Text(
                        text = message,
                        style = TextStyle(fontSize = 14.sp, color = Color(0xFFFF8A80)),
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Tips: kontrollera att abonnemanget är aktivt och att enheten har " +
                            "en ledig anslutning hos leverantören.",
                        style = TextStyle(fontSize = 12.sp, color = TextMuted),
                        textAlign = TextAlign.Center,
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TvButton(
                            label = "Försök igen",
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
                            label = "Tillbaka",
                            onClick = onBack,
                            modifier = Modifier.testTag("btn_playback_back"),
                        )
                    }
                }
            }
        }
    }
}

private fun friendlyReason(error: PlaybackException): String = when (error.errorCode) {
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
    -> "Servern nekade åtkomst till strömmen (HTTP-fel). Kontrollera konto och anslutningsgräns."

    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    -> "Nätverksfel: servern gick inte att nå."

    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Strömmen finns inte längre på servern."

    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
    -> "Strömformatet kunde inte tolkas av spelaren."

    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    -> "Enheten saknar dekoder för strömmen (codec)."

    else -> "Teknisk felkod: ${error.errorCodeName}."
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
