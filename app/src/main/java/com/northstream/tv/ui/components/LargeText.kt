package com.northstream.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity

/**
 * True when the system text size is larger than the default.
 *
 * A few labels are single-line by design at 1x: the design wants an ellipsis there rather than a
 * taller row. Those labels only grow to a second line once the viewer has enlarged the text, so the
 * 1x layout keeps exactly the shape it had before large-text support was added.
 */
@Composable
fun isLargeText(): Boolean = LocalDensity.current.fontScale > 1.05f
