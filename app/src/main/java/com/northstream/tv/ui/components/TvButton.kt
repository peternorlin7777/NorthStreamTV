package com.northstream.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.SurfaceRaised
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

private val FocusedContent = Color(0xFF00131C)
private val DisabledContainer = Color(0xFF1A2129)

/**
 * Button that reacts to **both** a touch screen and a D-pad remote.
 *
 * `androidx.tv:tv-material:1.0.0` wires `Button`/`Surface` `onClick` only to
 * KEYCODE_DPAD_CENTER / KEYCODE_ENTER / KEYCODE_NUMPAD_ENTER key events plus the
 * accessibility "onClick" semantics action. It contains no pointer input at all, so a tap on
 * those components is silently dropped. Foundation's `clickable` handles touch, mouse and the
 * D-pad center key, so this button is built on that and only adds the TV focus visuals.
 */
@Composable
fun TvButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    /** Small footprint for the catalog column's controls; the focus ring is unchanged. */
    compact: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, label = "tvButtonScale")

    val shape = RoundedCornerShape(10.dp)
    val highlighted = enabled && (focused || pressed)
    // A selected button keeps the receiver's white pill, so the active category is readable
    // without moving the focus onto it.
    val containerColor = when {
        !enabled -> DisabledContainer
        highlighted -> Accent
        selected -> Pill
        else -> SurfaceRaised
    }
    val contentColor = when {
        !enabled -> TextMuted
        highlighted -> FocusedContent
        selected -> OnPill
        else -> TextPrimary
    }
    val borderColor = when {
        !enabled -> Color(0x1FFFFFFF)
        highlighted -> Accent
        selected -> Pill
        else -> Color(0x33FFFFFF)
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(containerColor)
            .border(if (highlighted) 2.dp else 1.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .defaultMinSize(minHeight = if (compact) 38.dp else 48.dp)
            .padding(
                horizontal = if (compact) 10.dp else 24.dp,
                vertical = if (compact) 8.dp else 13.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontSize = if (compact) 13.sp else 15.sp,
                fontWeight = FontWeight.Medium,
                color = contentColor,
            ),
            maxLines = 1,
        )
    }
}
