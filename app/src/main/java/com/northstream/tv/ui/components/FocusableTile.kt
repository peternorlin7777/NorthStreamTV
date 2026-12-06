package com.northstream.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Motion
import com.northstream.tv.ui.theme.PanelEdge
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceRaised

/**
 * Focusable container used for channel cards, source rows and category chips.
 *
 * Focus visuals are drawn manually on top of foundation + tv-material so D-pad focus is
 * predictable: the focused item lifts, is tinted with the accent and gets a bright ring, which
 * stays visible both on a poster and on a dark panel.
 *
 * The lift is a scale on a graphics layer rather than a layout change, so moving along a row of
 * twenty posters never re-measures the row and never makes the neighbouring cards jump.
 */
@Composable
fun FocusableTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    contentPadding: Int = 12,
    /** Cards on the artwork use no container, so posters float on the backdrop. */
    transparent: Boolean = false,
    /** Called when the tile gains focus (the guide uses it to scroll a block into view). */
    onFocused: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale = focusScale(focused)
    val shape = RoundedCornerShape(Radius.md)

    val background = when {
        focused && transparent -> Color.Transparent
        focused -> Accent.copy(alpha = 0.14f)
        transparent -> Color.Transparent
        selected -> SurfaceRaised
        else -> SurfaceDark.copy(alpha = 0.72f)
    }
    val animatedBackground by animateColorAsState(
        targetValue = background,
        animationSpec = tween(Motion.QUICK_MS),
        label = "tileBackground",
    )
    val borderColor = when {
        focused -> Pill
        selected -> Accent.copy(alpha = 0.75f)
        transparent -> Color.Transparent
        else -> PanelEdge
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(animatedBackground)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = borderColor,
                shape = shape,
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            }
            .clickable(onClick = onClick)
            .padding(contentPadding.dp),
    ) {
        Column(content = content)
    }
}
