package com.northstream.tv.ui.player

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.playback.PlaybackTrack
import com.northstream.tv.playback.TrackKind
import com.northstream.tv.playback.VideoScale
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.Type
import java.util.Locale

/**
 * The player's track and picture panel: audio, subtitles and aspect ratio.
 *
 * Deliberately built from the existing [TvButton], which handles both a remote's D-pad and a touch
 * screen, so the same panel works on a television and a phone without a second layout. It renders
 * plain [PlaybackTrack] values and reports the viewer's choice upwards; it never touches a player,
 * which is what keeps it usable from the premium redesign in phase 6.
 */
@Composable
internal fun PlayerTrackPanel(
    audioTracks: List<PlaybackTrack>,
    textTracks: List<PlaybackTrack>,
    videoScale: VideoScale,
    onSelectAudio: (String) -> Unit,
    onSelectText: (String?) -> Unit,
    onSelectScale: (VideoScale) -> Unit,
    onClose: () -> Unit,
    closeFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(Radius.lg)
    val subtitlesOn = textTracks.any { it.isSelected }

    // The panel takes the focus itself the moment it is composed: a request from the screen that
    // opens it can run before the panel's nodes exist, which left the remote in the control bar.
    LaunchedEffect(Unit) { closeFocus.requestFocusWhenReady() }

    Column(
        modifier = modifier
            .widthIn(min = 300.dp, max = 400.dp)
            .background(Glass)
            .border(1.dp, GlassEdge, shape)
            .padding(Space.lg)
            .testTag("player_settings_panel"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.player_settings_title),
                style = Type.section,
                modifier = Modifier.weight(1f),
            )
            TvButton(
                label = stringResource(R.string.player_settings_close),
                onClick = onClose,
                compact = true,
                modifier = Modifier
                    .focusRequester(closeFocus)
                    .testTag("btn_close_player_settings"),
            )
        }

        Column(
            modifier = Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionLabel(stringResource(R.string.player_audio_tracks))
            if (audioTracks.isEmpty()) {
                Hint(stringResource(R.string.player_no_audio_tracks))
            }
            audioTracks.forEachIndexed { index, track ->
                TrackRow(
                    label = trackLabel(context, track, index),
                    selected = track.isSelected,
                    onClick = { onSelectAudio(track.id) },
                    modifier = Modifier.testTag("track_audio_$index"),
                )
            }

            SectionLabel(stringResource(R.string.player_text_tracks))
            if (textTracks.isEmpty()) {
                Hint(stringResource(R.string.player_no_text_tracks), Modifier.testTag("player_no_text_tracks"))
            } else {
                TrackRow(
                    label = rowLabel(stringResource(R.string.player_text_off), !subtitlesOn),
                    selected = !subtitlesOn,
                    onClick = { onSelectText(null) },
                    modifier = Modifier.testTag("track_text_off"),
                )
                textTracks.forEachIndexed { index, track ->
                    TrackRow(
                        label = trackLabel(context, track, index),
                        selected = track.isSelected,
                        onClick = { onSelectText(track.id) },
                        modifier = Modifier.testTag("track_text_$index"),
                    )
                }
            }

            SectionLabel(stringResource(R.string.player_video_scale))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VideoScale.values().forEach { scale ->
                    TvButton(
                        label = rowLabel(stringResource(scale.labelResource()), scale == videoScale),
                        onClick = { onSelectScale(scale) },
                        compact = true,
                        selected = scale == videoScale,
                        modifier = Modifier.testTag("scale_${scale.name.lowercase()}"),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = Type.eyebrow,
    )
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = Type.caption,
        modifier = modifier,
    )
}

/** A full-width choice row. The tick is what makes the current choice readable across the room. */
@Composable
private fun TrackRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvButton(
        label = label,
        onClick = onClick,
        selected = selected,
        compact = true,
        modifier = modifier.fillMaxWidth(),
    )
}

private fun rowLabel(text: String, selected: Boolean): String = if (selected) "✓ $text" else text

private fun VideoScale.labelResource(): Int = when (this) {
    VideoScale.FIT -> R.string.player_scale_fit
    VideoScale.FILL -> R.string.player_scale_fill
    VideoScale.ZOOM -> R.string.player_scale_zoom
}

/**
 * What a viewer reads on a track row: the language when the container has one, otherwise its label,
 * otherwise the track's position, followed by the details that actually differ between tracks.
 */
internal fun trackLabel(context: Context, track: PlaybackTrack, index: Int): String {
    val parts = mutableListOf<String>()
    val language = languageName(context, track.language)
    val name = language ?: track.label?.takeIf { it.isNotBlank() }
    parts += name ?: context.getString(R.string.player_track_number, index + 1)
    if (language != null && !track.label.isNullOrBlank()) parts += track.label
    codecName(track.codec)?.let { parts += it }
    if (track.kind == TrackKind.AUDIO) channelsName(track.channelCount)?.let { parts += it }
    if (track.isForced) parts += context.getString(R.string.player_track_forced)
    if (track.isExternal) parts += context.getString(R.string.player_track_external)
    return parts.joinToString(" · ")
}

/**
 * A language name for a container's language code.
 *
 * Containers use ISO 639-2 (`swe`), while the platform knows ISO 639-1 (`sv`), so the common codes
 * are mapped first. The name is looked up in the **app's** locale, not the device's, so a Swedish
 * app shows "svenska" even on a box set to another language.
 */
internal fun languageName(context: Context, code: String?): String? {
    val normalised = code?.trim()?.lowercase() ?: return null
    if (normalised.isEmpty() || normalised == "und" || normalised == "unknown") return null
    val tag = ISO_639_2_TO_1[normalised] ?: normalised
    val locale = Locale.forLanguageTag(tag)
    val display = context.resources.configuration.locales[0]
    val name = locale.getDisplayLanguage(display)
    return name.ifBlank { normalised.uppercase(display) }
}

/** Short, recognisable names for the codecs providers actually send. */
internal fun codecName(mimeType: String?): String? {
    val mime = mimeType?.lowercase() ?: return null
    return when {
        mime == "audio/mp4a-latm" -> "AAC"
        mime == "audio/ac3" -> "Dolby Digital"
        mime == "audio/eac3" -> "Dolby Digital+"
        mime == "audio/ac4" -> "AC-4"
        mime == "audio/opus" -> "Opus"
        mime == "audio/vorbis" -> "Vorbis"
        mime == "audio/flac" -> "FLAC"
        mime == "audio/mpeg" -> "MP3"
        mime == "audio/true-hd" -> "TrueHD"
        mime == "audio/vnd.dts" -> "DTS"
        mime == "audio/vnd.dts.hd" -> "DTS-HD"
        mime == "audio/alac" -> "ALAC"
        mime.startsWith("audio/pcm") || mime.startsWith("audio/raw") -> "PCM"
        mime == "text/vtt" -> "WebVTT"
        mime == "application/x-subrip" -> "SubRip"
        mime == "text/x-ssa" -> "ASS"
        mime == "application/ttml+xml" -> "TTML"
        mime.contains("cea-708") -> "CEA-708"
        mime.contains("cea-608") -> "CEA-608"
        mime == "application/dvbsubs" -> "DVB"
        mime == "application/pgs" -> "PGS"
        else -> mime.substringAfter('/').uppercase()
    }
}

/** Well-known speaker layouts get their names; anything else gets a plain channel count. */
private fun channelsName(channelCount: Int): String? = when {
    channelCount <= 0 -> null
    channelCount == 1 -> "Mono"
    channelCount == 2 -> "Stereo"
    channelCount == 6 -> "5.1"
    channelCount == 8 -> "7.1"
    else -> "$channelCount ch"
}

/** ISO 639-2/B and 639-2/T codes that turn up in HLS/DASH manifests and MKV headers. */
private val ISO_639_2_TO_1 = mapOf(
    "swe" to "sv", "eng" to "en", "nor" to "no", "nob" to "nb", "nno" to "nn",
    "dan" to "da", "fin" to "fi", "isl" to "is", "ice" to "is",
    "ger" to "de", "deu" to "de", "fre" to "fr", "fra" to "fr",
    "spa" to "es", "ita" to "it", "por" to "pt", "nld" to "nl", "dut" to "nl",
    "rus" to "ru", "ukr" to "uk", "pol" to "pl", "ces" to "cs", "cze" to "cs",
    "slo" to "sk", "slk" to "sk", "hun" to "hu", "ron" to "ro", "rum" to "ro",
    "bul" to "bg", "gre" to "el", "ell" to "el", "hrv" to "hr", "srp" to "sr",
    "est" to "et", "lav" to "lv", "lit" to "lt", "cat" to "ca", "eus" to "eu", "baq" to "eu",
    "glg" to "gl", "tur" to "tr", "ara" to "ar", "heb" to "he", "fas" to "fa", "per" to "fa",
    "urd" to "ur", "hin" to "hi", "tha" to "th", "vie" to "vi", "ind" to "id",
    "jpn" to "ja", "kor" to "ko", "chi" to "zh", "zho" to "zh",
)
