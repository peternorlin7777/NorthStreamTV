package com.northstream.tv.ui.components

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Divider
import com.northstream.tv.ui.theme.Motion
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.PanelEdge
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.PrimaryButtonBrush
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceRaised
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type

/**
 * How much weight a button carries on a screen.
 *
 * A premium interface needs exactly three: one primary action that the eye lands on, quiet actions
 * next to it, and a chip-like state for filters and menus.
 */
enum class ButtonVariant {
    /** Filled accent gradient. One per screen at most. */
    PRIMARY,

    /** Quiet raised surface; the default for toolbars and rows. */
    SECONDARY,

    /** No fill, hairline border: categories, "show all", tertiary actions. */
    GHOST,
}

/**
 * Button that reacts to **both** a touch screen and a D-pad remote.
 *
 * `androidx.tv:tv-material:1.0.0` wires `Button`/`Surface` `onClick` only to KEYCODE_DPAD_CENTER /
 * KEYCODE_ENTER / KEYCODE_NUMPAD_ENTER key events plus the accessibility "onClick" semantics
 * action, with no pointer input at all, so a tap on those components is silently dropped.
 * Foundation's `clickable` handles touch, mouse and the D-pad centre key, so this button is built on
 * that and adds the focus visuals itself.
 *
 * The focus state is what a viewer actually navigates by, so it is the loudest thing here: the
 * button lifts slightly, the ring turns white and the fill brightens. All of it animates in
 * [Motion.FOCUS_MS], fast enough to feel like the D-pad is direct.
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
    variant: ButtonVariant = ButtonVariant.SECONDARY,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = focusScale(focused || pressed, Motion.BUTTON_FOCUS_SCALE)

    val shape = RoundedCornerShape(Radius.sm)
    val highlighted = enabled && focused

    // Fill first, then the ring: an animated fill makes moving along a toolbar feel continuous
    // instead of blinking between states.
    val fill = when {
        !enabled -> SurfaceDark
        highlighted -> when (variant) {
            ButtonVariant.PRIMARY -> Accent
            ButtonVariant.SECONDARY -> SurfaceRaised
            ButtonVariant.GHOST -> Color(0x1FFFFFFF)
        }
        selected -> Pill
        else -> when (variant) {
            ButtonVariant.PRIMARY -> Accent
            ButtonVariant.SECONDARY -> SurfaceRaised
            ButtonVariant.GHOST -> Color.Transparent
        }
    }
    val animatedFill by animateColorAsState(fill, tween(Motion.QUICK_MS), label = "buttonFill")

    // The primary button is ink-on-accent in every state, including focus: white text on the cyan
    // gradient would drop to a contrast ratio near 2:1, which is unreadable on a television.
    val contentColor = when {
        !enabled -> TextMuted
        selected -> OnPill
        variant == ButtonVariant.PRIMARY -> OnPill
        else -> TextPrimary
    }

    val ring = when {
        !enabled -> Divider
        highlighted -> Pill
        selected -> Pill
        variant == ButtonVariant.GHOST -> PanelEdge
        else -> Divider
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .then(
                if (variant == ButtonVariant.PRIMARY && enabled && !selected) {
                    Modifier.background(PrimaryButtonBrush)
                } else {
                    Modifier.background(animatedFill)
                },
            )
            .border(if (highlighted) 2.dp else 1.dp, ring, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            // `clickable` alone left the button without a usable focus target in the player
            // overlay: a FocusRequester could not reach it and the remote could not leave the
            // close button. Placed after `clickable` the focus lands on the click node, so OK
            // still fires `onClick`.
            .focusable(enabled = enabled, interactionSource = interactionSource)
            .defaultMinSize(minHeight = if (compact) 38.dp else 46.dp)
            .widthIn(min = if (compact) 0.dp else 56.dp)
            .padding(
                horizontal = if (compact) 12.dp else 22.dp,
                vertical = if (compact) 8.dp else 12.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = if (compact) Type.buttonSmall else Type.button,
                color = contentColor,
                // Two lines at 1,5x/2x: a primary action such as "Play the first episode" is the
                // one label the viewer must be able to read in full, so it wraps instead of
                // being cut to "Play the first ep…".
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
