package com.northstream.tv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Line icons for the navigation rail and the channel-group column. */
enum class NavIconKind { HOME, LIVE, MOVIES, SERIES, FAVORITES, GUIDE, SEARCH, SETTINGS, PROFILE }

/**
 * Small outlined icon drawn with the Canvas API.
 *
 * The app deliberately ships no icon dependency: these nine glyphs are the whole navigation
 * language, so drawing them here keeps the APK lean and the stroke weight consistent with the
 * thin receiver-style line icons in the reference design.
 */
@Composable
fun NavIcon(
    kind: NavIconKind,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(
            width = 1.7.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        val thin = Stroke(
            width = 1.4.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )

        when (kind) {
            NavIconKind.HOME -> {
                val path = Path().apply {
                    moveTo(w * 0.14f, h * 0.47f)
                    lineTo(w * 0.5f, h * 0.16f)
                    lineTo(w * 0.86f, h * 0.47f)
                    moveTo(w * 0.24f, h * 0.43f)
                    lineTo(w * 0.24f, h * 0.85f)
                    lineTo(w * 0.76f, h * 0.85f)
                    lineTo(w * 0.76f, h * 0.43f)
                    moveTo(w * 0.43f, h * 0.85f)
                    lineTo(w * 0.43f, h * 0.62f)
                    lineTo(w * 0.57f, h * 0.62f)
                    lineTo(w * 0.57f, h * 0.85f)
                }
                drawPath(path, tint, style = stroke)
            }

            NavIconKind.LIVE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.09f, h * 0.16f),
                    size = Size(w * 0.82f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.11f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.5f, h * 0.74f), Offset(w * 0.5f, h * 0.86f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.32f, h * 0.88f), Offset(w * 0.68f, h * 0.88f), stroke.width, StrokeCap.Round)
            }

            NavIconKind.MOVIES -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.11f, h * 0.2f),
                    size = Size(w * 0.78f, h * 0.6f),
                    cornerRadius = CornerRadius(w * 0.09f),
                    style = stroke,
                )
                // Two film perforation columns.
                listOf(0.24f, 0.76f).forEach { x ->
                    listOf(0.34f, 0.5f, 0.66f).forEach { y ->
                        drawCircle(tint, radius = w * 0.026f, center = Offset(w * x, h * y))
                    }
                }
            }

            NavIconKind.SERIES -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.16f, h * 0.26f),
                    size = Size(w * 0.68f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.09f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.27f, h * 0.13f), Offset(w * 0.84f, h * 0.13f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.4f, h * 0.42f), Offset(w * 0.4f, h * 0.7f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.4f, h * 0.42f), Offset(w * 0.61f, h * 0.56f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.4f, h * 0.7f), Offset(w * 0.61f, h * 0.56f), thin.width, StrokeCap.Round)
            }

            NavIconKind.FAVORITES -> {
                drawPath(starPath(w, h), tint, style = stroke)
            }

            NavIconKind.GUIDE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.12f, h * 0.18f),
                    size = Size(w * 0.76f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.08f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.12f, h * 0.37f), Offset(w * 0.88f, h * 0.37f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.12f, h * 0.6f), Offset(w * 0.88f, h * 0.6f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.36f, h * 0.18f), Offset(w * 0.36f, h * 0.82f), thin.width, StrokeCap.Round)
            }

            NavIconKind.SEARCH -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.27f,
                    center = Offset(w * 0.43f, h * 0.43f),
                    style = stroke,
                )
                drawLine(
                    tint,
                    Offset(w * 0.63f, h * 0.63f),
                    Offset(w * 0.87f, h * 0.87f),
                    stroke.width,
                    StrokeCap.Round,
                )
            }

            NavIconKind.SETTINGS -> {
                listOf(0.27f to 0.34f, 0.5f to 0.68f, 0.73f to 0.44f).forEach { (y, knob) ->
                    drawLine(
                        tint,
                        Offset(w * 0.12f, h * y),
                        Offset(w * 0.88f, h * y),
                        thin.width,
                        StrokeCap.Round,
                    )
                    drawCircle(
                        color = tint,
                        radius = w * 0.075f,
                        center = Offset(w * knob, h * y),
                        style = Stroke(width = thin.width, cap = StrokeCap.Round),
                    )
                }
            }

            NavIconKind.PROFILE -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.18f,
                    center = Offset(w * 0.5f, h * 0.33f),
                    style = stroke,
                )
                val path = Path().apply {
                    moveTo(w * 0.18f, h * 0.85f)
                    cubicTo(w * 0.2f, h * 0.62f, w * 0.8f, h * 0.62f, w * 0.82f, h * 0.85f)
                }
                drawPath(path, tint, style = stroke)
            }
        }
    }
}

private fun starPath(w: Float, h: Float): Path {
    val centerX = w / 2f
    val centerY = h * 0.52f
    val outer = w * 0.4f
    val inner = outer * 0.44f
    return Path().apply {
        for (index in 0 until 10) {
            val radius = if (index % 2 == 0) outer else inner
            val angle = (-90.0 + index * 36.0) * Math.PI / 180.0
            val x = centerX + (radius * kotlin.math.cos(angle)).toFloat()
            val y = centerY + (radius * kotlin.math.sin(angle)).toFloat()
            if (index == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}
