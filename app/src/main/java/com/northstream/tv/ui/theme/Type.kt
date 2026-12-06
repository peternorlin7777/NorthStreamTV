package com.northstream.tv.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The app's type scale.
 *
 * A redesign lives or dies on type: before this, sizes were chosen per call site (13/14/15/17/18/21/
 * 22/30 sp with no consistent spacing or weight), so two screens that looked similar were never
 * quite the same. Every style below is a deliberate step, and screens pick a step instead of a
 * number.
 *
 * The scale is built from a single family (the platform's sans, which is what a television renders
 * best at three metres and what a phone user expects), with contrast coming from size, weight and
 * letter spacing rather than from a second typeface.
 */
object Type {

    /** Profile name on the home screen; the largest thing in the app. */
    val display = TextStyle(
        fontSize = 42.sp,
        lineHeight = 48.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
        color = TextPrimary,
    )

    /** Movie/series detail title and error titles. */
    val title = TextStyle(
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        color = TextPrimary,
    )

    /** Player title, section hero. */
    val headline = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        color = TextPrimary,
    )

    /** Row and panel headings ("Fortsätt titta", "Kanaler"). */
    val section = TextStyle(
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp,
        color = TextPrimary,
    )

    /** Card titles and list rows. */
    val cardTitle = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Medium,
        color = TextPrimary,
    )

    /** Running copy. */
    val body = TextStyle(
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
        color = TextSecondary,
    )

    /** Secondary information: card subtitles, channel groups, ETAs. */
    val caption = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
        color = TextMuted,
    )

    /** Small uppercase kicker above a title ("FORTSÄTT TITTA", "LIVE"). */
    val eyebrow = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.6.sp,
        color = Accent,
    )

    /** Labels inside buttons, pills and chips. */
    val button = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp,
        color = TextPrimary,
    )

    /** Small button label (compact buttons, chips, the player menu). */
    val buttonSmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.1.sp,
        color = TextPrimary,
    )

    /** Clock, counters and anything that should not jitter as digits change. */
    val numeric = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.6.sp,
        color = TextMuted,
    )
}
