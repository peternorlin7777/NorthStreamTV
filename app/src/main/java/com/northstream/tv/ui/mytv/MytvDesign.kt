package com.northstream.tv.ui.mytv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.ui.library.CatalogSort
import com.northstream.tv.ui.mytv.MytvIcons.ChevronRight

/**
 * The MYTVOnline+ look, in one place: pure black, white and light-grey type, a cyan accent for
 * active controls, a red accent in the player and dark-grey cards.
 *
 * Everything in the [com.northstream.tv.ui.mytv] package reads these values. The old NorthStream
 * design system stays where it is (the television workspace and its tests still use it); this
 * package is the phone's new skin.
 */
object MytvColors {
    val Black = Color(0xFF000000)
    val Card = Color(0xFF1C1C1E)
    val CardRaised = Color(0xFF2C2C2E)
    val FieldBorder = Color(0xFF3A3A3C)
    val Hairline = Color(0xFF1F1F21)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFC7C7CC)
    val TextMuted = Color(0xFF8E8E93)
    val Accent = Color(0xFF00E0FF)
    val Red = Color(0xFFFF3B30)
    val Green = Color(0xFF1DB954)
    val Blue = Color(0xFF2F80ED)
    val OnWhite = Color(0xFF0B0B0C)
    val SearchField = Color(0xFF1B1B1D)
    val Badge = Color(0xFF3A3A3C)
}

object MytvType {
    val pageTitle = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        color = MytvColors.TextPrimary,
    )
    val sectionTitle = TextStyle(
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        color = MytvColors.TextPrimary,
    )
    val detailTitle = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        color = MytvColors.TextPrimary,
    )
    val category = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.5.sp,
        color = MytvColors.TextSecondary,
    )
    val cardTitle = TextStyle(
        fontSize = 13.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Medium,
        color = MytvColors.TextPrimary,
    )
    val body = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = MytvColors.TextSecondary,
    )
    val caption = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
        color = MytvColors.TextMuted,
    )
    val tab = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        color = MytvColors.TextPrimary,
    )
    val button = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = MytvColors.OnWhite,
    )
    val numeric = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp,
        color = MytvColors.TextMuted,
    )
    val rank = TextStyle(
        fontSize = 30.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Black,
        color = Color.White,
        drawStyle = Stroke(width = 2.4f, join = StrokeJoin.Round),
    )
}

// --- Focus ------------------------------------------------------------------------------------

/** Cyan focus ring for every tappable thing, so a D-pad or keyboard can move through the UI. */
@Composable
fun Modifier.mytvFocus(
    shape: Shape = RoundedCornerShape(8.dp),
): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { focused = it.isFocused }
        .then(
            if (focused) Modifier.border(2.dp, MytvColors.Accent, shape) else Modifier,
        )
}

// --- Icons ------------------------------------------------------------------------------------

private fun PathBuilder.roundRectPath(l: Float, t: Float, r: Float, b: Float, rad: Float) {
    moveTo(l + rad, t)
    lineTo(r - rad, t)
    quadTo(r, t, r, t + rad)
    lineTo(r, b - rad)
    quadTo(r, b, r - rad, b)
    lineTo(l + rad, b)
    quadTo(l, b, l, b - rad)
    lineTo(l, t + rad)
    quadTo(l, t, l + rad, t)
    close()
}

private fun PathBuilder.circlePath(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, true, true, cx + r, cy)
    arcTo(r, r, 0f, true, true, cx - r, cy)
    close()
}

private fun strokeIcon(
    name: String,
    block: ImageVector.Builder.() -> Unit,
): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply(block).build()

private fun ImageVector.Builder.strokePath(block: PathBuilder.() -> Unit) {
    path(
        fill = null,
        stroke = SolidColor(Color.White),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )
}

private fun ImageVector.Builder.fillPath(block: PathBuilder.() -> Unit) {
    path(fill = SolidColor(Color.White), pathBuilder = block)
}

object MytvIcons {

    val Home: ImageVector by lazy {
        strokeIcon("MytvHome") {
            strokePath {
                moveTo(3f, 10.5f)
                lineTo(12f, 3f)
                lineTo(21f, 10.5f)
                verticalLineTo(21f)
                horizontalLineTo(15f)
                verticalLineTo(14f)
                horizontalLineTo(9f)
                verticalLineTo(21f)
                horizontalLineTo(3f)
                close()
            }
        }
    }

    val LiveTv: ImageVector by lazy {
        strokeIcon("MytvLive") {
            strokePath {
                roundRectPath(3f, 5f, 21f, 17.5f, 2f)
                moveTo(8f, 20.5f)
                horizontalLineTo(16f)
            }
        }
    }

    /** Filled TV glyph for the active Live-TV / full star glyph, built on the same paths. */
    val LiveTvFilled: ImageVector by lazy {
        strokeIcon("MytvLiveFilled") {
            strokePath {
                roundRectPath(3f, 5f, 21f, 17.5f, 2f)
                moveTo(8f, 20.5f)
                horizontalLineTo(16f)
            }
            strokePath {
                roundRectPath(4.6f, 6.6f, 19.4f, 15.9f, 0.9f)
            }
        }
    }

    val Library: ImageVector by lazy {
        strokeIcon("MytvLibrary") {
            strokePath {
                roundRectPath(3f, 3f, 10f, 10f, 1.6f)
                roundRectPath(14f, 3f, 21f, 10f, 1.6f)
                roundRectPath(3f, 14f, 10f, 21f, 1.6f)
                roundRectPath(14f, 14f, 21f, 21f, 1.6f)
            }
        }
    }

    val Continue: ImageVector by lazy {
        strokeIcon("MytvContinue") {
            strokePath {
                roundRectPath(2.5f, 4f, 21.5f, 20f, 2.4f)
                moveTo(10f, 8.8f)
                lineTo(15.6f, 12f)
                lineTo(10f, 15.2f)
                close()
            }
        }
    }

    val StarOutline: ImageVector by lazy {
        strokeIcon("MytvStarOutline") {
            strokePath { starPath() }
        }
    }

    val StarFilled: ImageVector by lazy {
        strokeIcon("MytvStarFilled") {
            fillPath { starPath() }
        }
    }

    private fun PathBuilder.starPath() {
        moveTo(12f, 2.8f)
        lineTo(14.8f, 8.5f)
        lineTo(21.1f, 9.4f)
        lineTo(16.5f, 13.9f)
        lineTo(17.6f, 20.1f)
        lineTo(12f, 17.2f)
        lineTo(6.4f, 20.1f)
        lineTo(7.5f, 13.9f)
        lineTo(2.9f, 9.4f)
        lineTo(9.2f, 8.5f)
        close()
    }

    val Search: ImageVector by lazy {
        strokeIcon("MytvSearch") {
            strokePath {
                circlePath(11f, 11f, 6.5f)
                moveTo(15.8f, 15.8f)
                lineTo(21f, 21f)
            }
        }
    }

    val SortLines: ImageVector by lazy {
        strokeIcon("MytvSort") {
            strokePath {
                moveTo(4f, 7f)
                horizontalLineTo(20f)
                moveTo(4f, 12f)
                horizontalLineTo(16f)
                moveTo(4f, 17f)
                horizontalLineTo(10f)
            }
        }
    }

    val SortList: ImageVector by lazy {
        strokeIcon("MytvSortList") {
            strokePath {
                moveTo(3f, 7f)
                horizontalLineTo(13f)
                moveTo(3f, 12f)
                horizontalLineTo(11f)
                moveTo(3f, 17f)
                horizontalLineTo(13f)
                moveTo(17f, 5f)
                verticalLineTo(19f)
                moveTo(14.6f, 7.4f)
                lineTo(17f, 5f)
                lineTo(19.4f, 7.4f)
                moveTo(14.6f, 16.6f)
                lineTo(17f, 19f)
                lineTo(19.4f, 16.6f)
            }
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("MytvClose") {
            strokePath {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }
    }

    val Pencil: ImageVector = Icons.Filled.Edit
    val Plus: ImageVector = Icons.Filled.Add
    val Delete: ImageVector = Icons.Filled.Delete
    val Settings: ImageVector = Icons.Filled.Settings
    val Info: ImageVector = Icons.Filled.Info
    val Refresh: ImageVector = Icons.Filled.Refresh
    val Check: ImageVector = Icons.Filled.Check
    val Back: ImageVector = Icons.Filled.ArrowBack
    val ChevronDown: ImageVector = Icons.Filled.KeyboardArrowDown
    val ChevronRight: ImageVector = Icons.Filled.KeyboardArrowRight

    val Eye: ImageVector by lazy {
        strokeIcon("MytvEye") {
            strokePath {
                moveTo(2.5f, 12f)
                quadTo(7f, 5.5f, 12f, 5.5f)
                quadTo(17f, 5.5f, 21.5f, 12f)
                quadTo(17f, 18.5f, 12f, 18.5f)
                quadTo(7f, 18.5f, 2.5f, 12f)
                close()
                circlePath(12f, 12f, 2.8f)
            }
        }
    }

    val EyeOff: ImageVector by lazy {
        strokeIcon("MytvEyeOff") {
            strokePath {
                moveTo(2.5f, 12f)
                quadTo(7f, 5.5f, 12f, 5.5f)
                quadTo(17f, 5.5f, 21.5f, 12f)
                quadTo(17f, 18.5f, 12f, 18.5f)
                quadTo(7f, 18.5f, 2.5f, 12f)
                close()
                circlePath(12f, 12f, 2.8f)
                moveTo(4f, 4f)
                lineTo(20f, 20f)
            }
        }
    }

    val Code: ImageVector by lazy {
        strokeIcon("MytvCode") {
            strokePath {
                moveTo(8f, 6f)
                lineTo(3f, 12f)
                lineTo(8f, 18f)
                moveTo(16f, 6f)
                lineTo(21f, 12f)
                lineTo(16f, 18f)
            }
        }
    }

    val Folder: ImageVector by lazy {
        strokeIcon("MytvFolder") {
            strokePath {
                moveTo(3f, 6.5f)
                horizontalLineTo(9.5f)
                lineTo(11.5f, 8.5f)
                horizontalLineTo(21f)
                verticalLineTo(19f)
                horizontalLineTo(3f)
                close()
            }
        }
    }

    val Globe: ImageVector by lazy {
        strokeIcon("MytvGlobe") {
            strokePath {
                circlePath(12f, 12f, 9f)
                moveTo(3f, 12f)
                horizontalLineTo(21f)
                moveTo(12f, 3f)
                curveTo(8.5f, 6.5f, 8.5f, 17.5f, 12f, 21f)
                moveTo(12f, 3f)
                curveTo(15.5f, 6.5f, 15.5f, 17.5f, 12f, 21f)
            }
        }
    }

    val Music: ImageVector by lazy {
        strokeIcon("MytvMusic") {
            strokePath {
                moveTo(9f, 17.5f)
                verticalLineTo(5f)
                lineTo(20f, 3f)
                verticalLineTo(15.5f)
                circlePath(7f, 17.5f, 2f)
                circlePath(18f, 15.5f, 2f)
            }
        }
    }

    val ScreenPlay: ImageVector by lazy {
        strokeIcon("MytvScreenPlay") {
            strokePath {
                roundRectPath(2.5f, 4f, 21.5f, 20f, 2f)
                moveTo(9.8f, 8.6f)
                lineTo(15.4f, 12f)
                lineTo(9.8f, 15.4f)
                close()
            }
        }
    }

    val People: ImageVector by lazy {
        strokeIcon("MytvPeople") {
            strokePath {
                circlePath(8f, 8f, 3f)
                moveTo(2.5f, 20f)
                curveTo(2.5f, 15.5f, 5f, 13.5f, 8f, 13.5f)
                curveTo(11f, 13.5f, 13.5f, 15.5f, 13.5f, 20f)
                circlePath(17f, 8.8f, 2.5f)
                moveTo(15.2f, 13.8f)
                curveTo(18.6f, 13.8f, 21.5f, 15.8f, 21.5f, 19.5f)
            }
        }
    }

    val Backup: ImageVector by lazy {
        strokeIcon("MytvBackup") {
            strokePath {
                moveTo(12f, 3f)
                verticalLineTo(15f)
                moveTo(7.5f, 10.5f)
                lineTo(12f, 15f)
                lineTo(16.5f, 10.5f)
                moveTo(4f, 16f)
                verticalLineTo(20f)
                horizontalLineTo(20f)
                verticalLineTo(16f)
            }
        }
    }

    val Sync: ImageVector by lazy {
        strokeIcon("MytvSync") {
            strokePath {
                moveTo(5f, 9f)
                quadTo(7f, 4.5f, 12f, 4.5f)
                quadTo(16.5f, 4.5f, 19f, 8f)
                moveTo(19.3f, 8.4f)
                verticalLineTo(4.4f)
                moveTo(19.3f, 8.4f)
                horizontalLineTo(15.3f)
                moveTo(19f, 15f)
                quadTo(17f, 19.5f, 12f, 19.5f)
                quadTo(7.5f, 19.5f, 5f, 16f)
                moveTo(4.7f, 15.6f)
                verticalLineTo(19.6f)
                moveTo(4.7f, 15.6f)
                horizontalLineTo(8.7f)
            }
        }
    }

    val Help: ImageVector by lazy {
        strokeIcon("MytvHelp") {
            strokePath {
                circlePath(12f, 12f, 9f)
                moveTo(9.3f, 9.4f)
                curveTo(9.3f, 7.4f, 10.8f, 6.4f, 12.5f, 6.4f)
                curveTo(14.3f, 6.4f, 15.4f, 7.5f, 15.4f, 8.9f)
                curveTo(15.4f, 10.9f, 12.4f, 11.3f, 12.4f, 13.4f)
                circlePath(12.4f, 16.8f, 0.7f)
            }
        }
    }

    val Logout: ImageVector by lazy {
        strokeIcon("MytvLogout") {
            strokePath {
                moveTo(10f, 3.5f)
                horizontalLineTo(5f)
                verticalLineTo(20.5f)
                horizontalLineTo(10f)
                moveTo(14.5f, 8f)
                lineTo(18.5f, 12f)
                lineTo(14.5f, 16f)
                moveTo(18.5f, 12f)
                horizontalLineTo(9.5f)
            }
        }
    }

    val Sun: ImageVector by lazy {
        strokeIcon("MytvSun") {
            strokePath {
                circlePath(12f, 12f, 3.8f)
                moveTo(12f, 2.5f)
                verticalLineTo(5.2f)
                moveTo(12f, 18.8f)
                verticalLineTo(21.5f)
                moveTo(2.5f, 12f)
                horizontalLineTo(5.2f)
                moveTo(18.8f, 12f)
                horizontalLineTo(21.5f)
                moveTo(5.3f, 5.3f)
                lineTo(7.2f, 7.2f)
                moveTo(16.8f, 16.8f)
                lineTo(18.7f, 18.7f)
                moveTo(18.7f, 5.3f)
                lineTo(16.8f, 7.2f)
                moveTo(7.2f, 16.8f)
                lineTo(5.3f, 18.7f)
            }
        }
    }

    val Pause: ImageVector by lazy {
        strokeIcon("MytvPause") {
            fillPath { roundRectPath(5.5f, 5f, 9.6f, 19f, 1f) }
            fillPath { roundRectPath(14.4f, 5f, 18.5f, 19f, 1f) }
        }
    }

    val Play: ImageVector by lazy {
        strokeIcon("MytvPlay") {
            fillPath {
                moveTo(8f, 5f)
                lineTo(19f, 12f)
                lineTo(8f, 19f)
                close()
            }
        }
    }

    val VolumeOn: ImageVector by lazy {
        strokeIcon("MytvVolumeOn") {
            strokePath {
                moveTo(4f, 9f)
                horizontalLineTo(8f)
                lineTo(13f, 5f)
                verticalLineTo(19f)
                lineTo(8f, 15f)
                horizontalLineTo(4f)
                close()
                moveTo(16f, 9f)
                quadTo(18f, 12f, 16f, 15f)
                moveTo(18.5f, 6.5f)
                quadTo(22f, 12f, 18.5f, 17.5f)
            }
        }
    }

    val VolumeOff: ImageVector by lazy {
        strokeIcon("MytvVolumeOff") {
            strokePath {
                moveTo(4f, 9f)
                horizontalLineTo(8f)
                lineTo(13f, 5f)
                verticalLineTo(19f)
                lineTo(8f, 15f)
                horizontalLineTo(4f)
                close()
                moveTo(16.5f, 9.5f)
                lineTo(21f, 14.5f)
                moveTo(21f, 9.5f)
                lineTo(16.5f, 14.5f)
            }
        }
    }

    val Subtitles: ImageVector by lazy {
        strokeIcon("MytvSubtitles") {
            strokePath {
                roundRectPath(2.5f, 5f, 21.5f, 19f, 2f)
                moveTo(6f, 14.5f)
                horizontalLineTo(10.5f)
                moveTo(13f, 14.5f)
                horizontalLineTo(18f)
                moveTo(6f, 10.5f)
                horizontalLineTo(12f)
                moveTo(15f, 10.5f)
                horizontalLineTo(18f)
            }
        }
    }

    val Pip: ImageVector by lazy {
        strokeIcon("MytvPip") {
            strokePath {
                roundRectPath(2.5f, 4.5f, 21.5f, 19.5f, 2f)
            }
            fillPath {
                roundRectPath(12.5f, 12f, 19f, 17f, 1f)
            }
        }
    }
}

// --- Shared pieces ----------------------------------------------------------------------------

/** Page heading with a back chevron and trailing actions. */
@Composable
fun MytvTopBar(
    title: String? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    backTestTag: String? = null,
    titleContent: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            MytvIconButton(
                icon = MytvIcons.Back,
                description = stringResource(R.string.back),
                onClick = onBack,
                modifier = if (backTestTag != null) Modifier.testTag(backTestTag) else Modifier,
            )
        } else {
            Spacer(modifier = Modifier.width(10.dp))
        }
        if (titleContent != null) {
            Box(modifier = Modifier.weight(1f)) { titleContent() }
        } else if (title != null) {
            Text(
                text = title,
                style = MytvType.pageTitle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        actions()
    }
}

@Composable
fun MytvIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MytvColors.TextPrimary,
    iconSize: Dp = 24.dp,
    rotateDegrees: Float = 0f,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .mytvFocus(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) tint else MytvColors.TextMuted.copy(alpha = 0.5f),
            modifier = Modifier
                .size(iconSize)
                .then(if (rotateDegrees != 0f) Modifier.rotate(rotateDegrees) else Modifier),
        )
    }
}

/** A round dark button with a thin border (the favourites star beside the white play pill). */
@Composable
fun MytvRoundButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = MytvColors.Card,
    tint: Color = MytvColors.TextPrimary,
    size: Dp = 48.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .mytvFocus(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.48f),
        )
    }
}

enum class MytvPillStyle { WHITE, DARK, OUTLINE }

@Composable
fun MytvPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: MytvPillStyle = MytvPillStyle.WHITE,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    testTag: String? = null,
) {
    val shape = RoundedCornerShape(50)
    val background = when (style) {
        MytvPillStyle.WHITE -> MytvColors.TextPrimary
        MytvPillStyle.DARK -> MytvColors.CardRaised
        MytvPillStyle.OUTLINE -> Color.Transparent
    }
    val textColor = when (style) {
        MytvPillStyle.WHITE -> MytvColors.OnWhite
        else -> MytvColors.TextPrimary
    }
    Row(
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(shape)
            .background(background)
            .then(
                if (style == MytvPillStyle.OUTLINE) {
                    Modifier.border(1.dp, MytvColors.FieldBorder, shape)
                } else {
                    Modifier
                },
            )
            .mytvFocus(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MytvType.button.copy(
                color = if (enabled) textColor else textColor.copy(alpha = 0.4f),
            ),
            maxLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The blue on/off switch used by "Krävs inloggning?" and the TMDB toggles. */
@Composable
fun MytvSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val track = if (checked) MytvColors.Blue else MytvColors.CardRaised
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .mytvFocus(RoundedCornerShape(50))
            .toggleable(value = checked, onValueChange = onCheckedChange, role = Role.Switch)
            .semantics { if (description != null) contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(46.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(50))
                .background(track)
                .padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

/** Small cyan switch for the home rows ("TMDB" on/off). */
@Composable
fun MytvMiniSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val track = if (checked) MytvColors.Accent else MytvColors.CardRaised
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .mytvFocus(RoundedCornerShape(50))
            .toggleable(value = checked, onValueChange = onCheckedChange, role = Role.Switch)
            .semantics { if (description != null) contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(20.dp)
                .clip(RoundedCornerShape(50))
                .background(track)
                .padding(2.5.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(15.dp)
                    .clip(CircleShape)
                    .background(if (checked) MytvColors.Black else Color.White),
            )
        }
    }
}

/** A text tab: white with an underline when active, grey otherwise. */
@Composable
fun MytvTextTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .mytvFocus(RoundedCornerShape(4.dp))
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .padding(top = 10.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MytvType.tab.copy(
                color = if (selected) MytvColors.TextPrimary else MytvColors.TextMuted,
            ),
            maxLines = 2,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(2.dp)
                .background(if (selected) MytvColors.TextPrimary else Color.Transparent),
        )
    }
}

/** Dark-grey rounded card (settings groups, source cards, backup circle). */
@Composable
fun MytvCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    background: Color = MytvColors.Card,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(background),
        content = content,
    )
}

/** Poster card: 2:3 artwork with rounded corners and an optional outlined rank number. */
@Composable
fun MytvPosterCard(
    title: String,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    rank: Int? = null,
    titleLines: Int = 2,
    showTitle: Boolean = true,
    radius: Dp = 6.dp,
) {
    Column(
        modifier = modifier
            .mytvFocus(RoundedCornerShape(radius))
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(radius))
                .background(Color(0xFF141416)),
        ) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = title.trim().take(1).uppercase().ifEmpty { "?" },
                        style = MytvType.pageTitle,
                        color = MytvColors.TextMuted,
                    )
                }
            }
            if (rank != null && rank > 0) {
                Text(
                    text = rank.toString(),
                    style = MytvType.rank,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 6.dp, top = 2.dp),
                )
            }
        }
        if (showTitle) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = title,
                style = MytvType.cardTitle,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MytvType.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Landscape (16:9) card for "Populära serier" and "Fortsätt titta". */
@Composable
fun MytvLandscapeCard(
    title: String,
    imageUrl: String?,
    /** Null makes the card a plain cover with no click and no focus stop. */
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    rank: Int? = null,
    progress: Float? = null,
    badge: String? = null,
    titleLines: Int = 1,
) {
    Column(
        modifier = modifier.then(
            if (onClick != null) {
                Modifier.mytvFocus(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onClick)
            } else {
                Modifier
            },
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF141416)),
        ) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = title.trim().take(1).uppercase().ifEmpty { "?" },
                        style = MytvType.pageTitle,
                        color = MytvColors.TextMuted,
                    )
                }
            }
            if (rank != null && rank > 0) {
                Text(
                    text = rank.toString(),
                    style = MytvType.rank,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 6.dp, top = 2.dp),
                )
            }
            badge?.let { label ->
                Text(
                    text = label,
                    style = MytvType.caption.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xB3000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            progress?.takeIf { it > 0f }?.let { fraction ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x66FFFFFF)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
                            .background(MytvColors.Red),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            style = MytvType.cardTitle,
            maxLines = titleLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MytvType.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * One category row: optional star before the title when the category is a favourite, the name in
 * uppercase light grey, with air around it, and a chevron.
 */
@Composable
fun MytvCategoryRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    favorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    trailingChevron: Boolean = true,
    leadingIcon: ImageVector? = null,
    showStarBefore: Boolean = true,
    testTag: String? = null,
    starTestTag: String? = null,
    count: Int? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .mytvFocus(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (favorite && showStarBefore) {
            Icon(
                imageVector = MytvIcons.StarFilled,
                contentDescription = null,
                tint = MytvColors.Accent,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        } else if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = MytvColors.TextMuted,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(
            text = title.uppercase(),
            style = MytvType.category,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = count.toString(),
                style = MytvType.numeric.copy(color = MytvColors.TextSecondary),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MytvColors.Badge)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        if (onToggleFavorite != null) {
            MytvIconButton(
                icon = if (favorite) MytvIcons.StarFilled else MytvIcons.StarOutline,
                description = stringResource(
                    if (favorite) R.string.group_favorite_remove else R.string.group_favorite_add,
                ),
                onClick = onToggleFavorite,
                tint = if (favorite) MytvColors.Accent else MytvColors.TextMuted,
                iconSize = 18.dp,
                modifier = if (starTestTag != null) Modifier.testTag(starTestTag) else Modifier,
            )
        }
        if (trailingChevron) {
            Icon(
                imageVector = ChevronRight,
                contentDescription = null,
                tint = MytvColors.TextMuted,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(18.dp),
            )
        }
    }
}

/** Hairline between rows. */
@Composable
fun MytvHairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MytvColors.Hairline),
    )
}

/** Grey rounded pill showing a count ("642"). */
@Composable
fun MytvCountPill(count: Int, modifier: Modifier = Modifier) {
    Text(
        text = count.toString(),
        style = MytvType.numeric.copy(color = MytvColors.TextSecondary),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(MytvColors.Badge)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** "‹ Grupp: NAME" with count pill and a sort icon opening the catalog's sort options. */
@Composable
fun MytvGroupHeader(
    groupName: String,
    count: Int,
    sort: CatalogSort<*>,
    onSortChange: (ContentSort) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backTestTag: String? = null,
) {
    var sortOpen by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MytvIconButton(
            icon = MytvIcons.Back,
            description = stringResource(R.string.back),
            onClick = onBack,
            iconSize = 20.dp,
            modifier = if (backTestTag != null) Modifier.testTag(backTestTag) else Modifier,
        )
        Text(
            text = stringResource(R.string.mytv_group_label, groupName),
            style = MytvType.body.copy(
                color = MytvColors.TextPrimary,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        MytvCountPill(count = count)
        Box {
            MytvIconButton(
                icon = MytvIcons.SortLines,
                description = stringResource(R.string.mytv_sort),
                onClick = { sortOpen = true },
            )
            DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                sort.options.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(option.labelRes),
                                style = MytvType.body.copy(color = MytvColors.TextPrimary),
                            )
                        },
                        onClick = {
                            sortOpen = false
                            onSortChange(option)
                        },
                    )
                }
            }
        }
    }
}

/** The wide dark-grey search bar on the search screen. */
@Composable
fun MytvSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    fieldModifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MytvColors.SearchField)
            .mytvFocus(RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = MytvIcons.Search,
            contentDescription = null,
            tint = MytvColors.TextMuted,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MytvType.body,
                    color = MytvColors.TextMuted,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MytvType.body.copy(color = MytvColors.TextPrimary),
                cursorBrush = SolidColor(MytvColors.Accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                modifier = fieldModifier
                    .fillMaxWidth()
                    .semantics { contentDescription = placeholder },
            )
        }
    }
}

/**
 * Text field with a thin grey border and rounded corners, a grey label above and a white value.
 * Used by "Redigera portal".
 */
@Composable
fun MytvLabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    masked: Boolean = false,
    showMask: Boolean = true,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    fieldTestTag: String? = null,
    valueColor: Color = if (readOnly) MytvColors.TextMuted else MytvColors.TextPrimary,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MytvType.caption.copy(fontSize = 11.sp, color = MytvColors.TextMuted),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Color.Transparent)
                .border(1.dp, MytvColors.FieldBorder, RoundedCornerShape(9.dp))
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    readOnly = readOnly,
                    singleLine = true,
                    textStyle = MytvType.body.copy(color = valueColor, fontSize = 14.sp),
                    cursorBrush = SolidColor(MytvColors.Accent),
                    visualTransformation = if (masked && showMask) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier)
                        .semantics { contentDescription = label },
                )
            }
            trailingIcon?.invoke()
        }
    }
}

/** Simple labelled key/value row for detail tabs. */
@Composable
fun MytvInfoRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MytvType.caption,
            modifier = Modifier.width(120.dp),
        )
        Text(
            text = value,
            style = MytvType.body.copy(color = MytvColors.TextPrimary),
            modifier = Modifier.weight(1f),
        )
    }
}

/** Centred loading indicator in the MYTV look. */
@Composable
fun MytvLoading(message: String?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            color = MytvColors.Accent,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(30.dp),
        )
        if (!message.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = message, style = MytvType.caption, color = MytvColors.TextMuted)
        }
    }
}

/** Centred empty state in the MYTV look. */
@Composable
fun MytvEmpty(
    message: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MytvType.body.copy(color = MytvColors.TextSecondary, fontSize = 15.sp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (!hint.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = hint,
                style = MytvType.caption,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        if (action != null) {
            Spacer(modifier = Modifier.height(16.dp))
            action()
        }
    }
}

/** Error with retry. */
@Composable
fun MytvError(
    title: String,
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MytvEmpty(
        message = title,
        hint = message,
        modifier = modifier,
        action = {
            MytvPillButton(
                label = stringResource(R.string.retry),
                onClick = onRetry,
                style = MytvPillStyle.DARK,
            )
        },
    )
}

