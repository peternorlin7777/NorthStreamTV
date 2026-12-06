package com.northstream.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import com.northstream.tv.ui.theme.Motion

/**
 * Motion helpers shared by every component.
 *
 * One place for "how the app moves": focus is the fastest thing on screen (the D-pad must feel
 * instant), surfaces appear with the standard curve, and a section change fades its content in
 * instead of cutting. Keeping the specs here means a phone and a television feel like the same
 * product, and that no screen invents its own duration.
 */

/** Focus/press scale for cards and pills; [Motion] keeps it consistent and subtle. */
@Composable
internal fun focusScale(target: Boolean, focusScale: Float = Motion.FOCUS_SCALE): Float =
    animateFloatAsState(
        targetValue = if (target) focusScale else 1f,
        animationSpec = tween(Motion.FOCUS_MS),
        label = "focusScale",
    ).value

/**
 * Fades content in whenever [key] changes.
 *
 * Deliberately *not* a crossfade: a crossfade keeps both trees alive for the length of the
 * animation, which duplicates every text node and every focus target (and therefore breaks
 * accessibility, focus order and UI tests). This animates a single tree, so a section switch feels
 * soft without ever having two copies of the screen.
 */
@Composable
fun SectionFade(key: Any?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val fade = remember(key) { Animatable(1f) }
    LaunchedEffect(key) {
        fade.snapTo(Motion.SECTION_ENTER_ALPHA)
        fade.animateTo(1f, tween(Motion.STANDARD_MS))
    }
    // Reading `value` inside composition is what subscribes the fade to the animation.
    Box(modifier = modifier.alpha(fade.value)) { content() }
}
