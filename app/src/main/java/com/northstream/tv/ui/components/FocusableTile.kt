package com.northstream.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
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
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceRaised

/**
 * Focusable container used for channel cards, source rows and category chips.
 *
 * Focus visuals are drawn manually on top of foundation + tv-material so D-pad focus is
 * predictable: focused items scale up, get an accent border and a lighter background.
 */
@Composable
fun FocusableTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    contentPadding: Int = 12,
    /** Called when the tile gains focus (the guide uses it to scroll a block into view). */
    onFocused: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, label = "tileScale")
    val shape = RoundedCornerShape(12.dp)
    val backgroundColor = if (focused || selected) SurfaceRaised else SurfaceDark
    val borderColor = if (focused || selected) Accent else Color(0x1FFFFFFF)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(backgroundColor)
            .border(
                width = if (focused || selected) 2.dp else 1.dp,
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
