package com.northstream.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceRaised

/**
 * Shows the provider logo, falling back to the channel's initial.
 *
 * The initial is also what the viewer sees when the logo cannot be shown at all: no address, an
 * empty address, a malformed one, or a download that fails after it started (provider removed the
 * file, HTTP error, host unreachable). Before, only a missing address took that path; a logo that
 * failed to load left an empty box, which reads as a rendering bug on a TV that is ten feet away.
 *
 * The fallback reuses the caller's [modifier], so it has the same size and shape as the logo and
 * swapping between them never moves the surrounding layout. A new address resets the failure, so a
 * channel leaving and re-entering a list is retried; a failed address is not retried in a loop.
 */
@Composable
fun ChannelLogo(
    logoUrl: String?,
    name: String,
    modifier: Modifier = Modifier,
) {
    val url = logoUrl?.trim().orEmpty()
    var failed by remember(url) { mutableStateOf(false) }

    if (url.isEmpty() || failed) {
        ChannelLogoInitial(name = name, modifier = modifier.testTag(TAG_INITIAL))
        return
    }

    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        onState = { state ->
            if (state is AsyncImagePainter.State.Error) failed = true
        },
        modifier = modifier.testTag(TAG_IMAGE),
    )
}

/** The channel's first letter in the logo's own box; the "?" covers a nameless entry. */
@Composable
private fun ChannelLogoInitial(name: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceRaised),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.trim().take(1).uppercase().ifEmpty { "?" },
            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Accent),
        )
    }
}

internal const val TAG_IMAGE = "channel_logo_image"
internal const val TAG_INITIAL = "channel_logo_initial"
