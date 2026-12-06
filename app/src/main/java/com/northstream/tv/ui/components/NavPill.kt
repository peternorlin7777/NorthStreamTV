package com.northstream.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Motion
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type

/**
 * Navigation row in the receiver style: the active or focused entry becomes a solid white pill
 * with dark text, everything else stays transparent on the artwork.
 *
 * Used by the section rail and the category/group columns, so the whole app shares one selection
 * language. The pill owns its own colours (the content is text only), which is what makes the
 * inversion readable on both dark backgrounds and on top of a photo backdrop.
 *
 * [starred] marks a saved group in the category/group columns.
 */
@Composable
fun NavPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: NavIconKind? = null,
    badge: String? = null,
    trailing: String? = null,
    labelSize: Int = 14,
    contentPaddingHorizontal: Int = 14,
    contentPaddingVertical: Int = 11,
    starred: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val scale = focusScale(focused, Motion.BUTTON_FOCUS_SCALE)
    val highlighted = focused || selected
    val contentColor = if (highlighted) OnPill else TextPrimary
    val mutedColor = if (highlighted) OnPill.copy(alpha = 0.7f) else TextMuted
    val shape = RoundedCornerShape(Radius.sm)
    val background by animateColorAsState(
        targetValue = if (highlighted) Pill else Color.Transparent,
        animationSpec = tween(Motion.QUICK_MS),
        label = "navPillBackground",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(background)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = contentPaddingHorizontal.dp, vertical = contentPaddingVertical.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        icon?.let { kind ->
            NavIcon(kind = kind, tint = contentColor, modifier = Modifier.size(20.dp))
        }
        Text(
            text = label,
            style = Type.button.copy(
                fontSize = labelSize.sp,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = contentColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = icon != null || badge != null || trailing != null),
        )
        if (starred) {
            Text(
                text = "★",
                style = Type.caption.copy(fontSize = 13.sp),
                color = if (highlighted) OnPill else Accent,
                maxLines = 1,
            )
        }
        trailing?.let {
            Text(
                text = it,
                style = Type.numeric,
                color = mutedColor,
                maxLines = 1,
            )
        }
        badge?.let {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (highlighted) OnPill else Accent)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = it,
                    style = Type.numeric.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    color = if (highlighted) Pill else OnPill,
                )
            }
        }
    }
}
