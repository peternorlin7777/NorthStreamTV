package com.northstream.tv.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.northstream.tv.ui.theme.Type
import androidx.compose.material3.Text

/**
 * Phase 12.8: the phone's timeline.
 *
 * The elapsed time sits on the left and the total length on the right, directly above the rail. The
 * rail itself is the television's [PlayerSeekRail] – the same tap-to-position, drag-to-preview and
 * one-seek-on-release model, the same clamping through `PlaybackController.seekTo` – only taller
 * and with its own test tag so the phone never exposes the television's `player_seek_rail` node.
 *
 * It is composed only for VOD with a known, seekable length; live streams, unknown durations and
 * unseekable media get no timeline at all. While the tracks panel is open it stays visible but
 * [enabled] is false, so the layout does not jump when the panel closes.
 *
 * [onExit] is what the rail does with BACK while it holds the keyboard focus. A phone can have a
 * keyboard or a remote attached, and a rail that swallowed BACK without doing anything would leave
 * that viewer stuck in the player, so the host passes its own closing path here.
 */
@Composable
internal fun PlayerTimeline(
    positionMs: Long,
    durationMs: Long,
    previewMs: Long?,
    enabled: Boolean,
    description: String,
    onSeekTo: (Long) -> Unit,
    onPreview: (Long?) -> Unit,
    onSeekingChange: (Boolean) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The labels show where the finger is while dragging, otherwise the position itself.
    val shownMs = previewMs ?: positionMs
    val railFocus = remember { FocusRequester() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("player_timeline"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatClock(shownMs),
                style = Type.numeric,
                modifier = Modifier.testTag("player_timeline_elapsed"),
            )
            Text(
                text = formatClock(durationMs),
                style = Type.numeric,
                textAlign = TextAlign.End,
                modifier = Modifier.testTag("player_timeline_total"),
            )
        }
        // A 40 dp touch height: the 5 dp line is drawn inside it, but the whole band accepts a drag
        // or a tap, which is what makes the control usable with a thumb.
        PlayerSeekRail(
            positionMs = positionMs,
            durationMs = durationMs,
            enabled = enabled,
            onSeekTo = onSeekTo,
            onPreview = onPreview,
            onSeekingChange = onSeekingChange,
            onExit = onExit,
            focusRequester = railFocus,
            tag = "player_timeline_rail",
            height = TIMELINE_RAIL_HEIGHT,
            thumbSize = TIMELINE_THUMB_SIZE,
            description = description,
        )
    }
}

private val TIMELINE_RAIL_HEIGHT = 40.dp
private val TIMELINE_THUMB_SIZE = 16.dp
