package com.northstream.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.ui.deviceForm
import com.northstream.tv.ui.DeviceForm
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Motion
import com.northstream.tv.ui.theme.PanelEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceRaised
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type

/**
 * Minimal TV-friendly text field.
 *
 * On a TV the soft keyboard is opened with the D-pad (click/Enter on the field), which is
 * why the field shows the keyboard as soon as it gets focus.
 *
 * [showLabel] false collapses the field into a single row where the label doubles as a
 * placeholder, which is what the catalog column uses so its controls stay compact.
 *
 * The field is a dark surface that *lifts* when it holds focus: the fill brightens and the ring
 * turns accent. On a television the focused field has to be obvious from three metres away, and a
 * 1 dp border change is not.
 *
 * A text field swallows the vertical arrows to move the caret, so a form of several fields cannot
 * be walked with a remote unless the field is told where up and down go. [upFocus] and [downFocus]
 * are optional: when both are null the previous behaviour (the field keeps the arrows) is
 * unchanged, which is what a lone search box wants.
 *
 * [rightFocus] names the content the field hands the remote to when RIGHT is pressed and the field
 * is not being typed in. Without it the caret owns RIGHT, and the geometric search sends the focus
 * wherever the next focusable node happens to sit (the live column landed on a button below the
 * field instead of the channel list). The caret keeps RIGHT while the viewer is typing, so text
 * editing is unchanged.
 *
 * [onFocusChange] reports the same focus state the border and ring follow, for callers that have to
 * know whether typing owns the remote (the live search box pauses the channel keys then).
 *
 * On a television the field is **read-only until OK/Enter**. A focused text field starts an input
 * session, and the system answers that with the full-screen keyboard, which then owns the D-pad:
 * the viewer could not walk past the field at all. A read-only field never starts that session, so
 * the focus can move on; OK/Enter turns typing on and opens the keyboard. BACK then closes the
 * keyboard first, because the keyboard is what has the focus, and the next BACK reaches the form.
 * A phone keeps its old behaviour: focus opens the keyboard at once.
 *
 * [onEditingChange] reports the typing state, so a caller (and a test) can tell the two apart.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    showLabel: Boolean = true,
    upFocus: FocusRequester? = null,
    downFocus: FocusRequester? = null,
    rightFocus: FocusRequester? = null,
    onFocusChange: (Boolean) -> Unit = {},
    onEditingChange: (Boolean) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    // Television only: false means the field can take the focus but cannot type yet.
    var editing by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    // The caret decides whether an arrow edits the text or leaves the field, so the field keeps
    // a TextFieldValue internally while callers keep passing and receiving a plain String.
    var fieldValue by remember { mutableStateOf(TextFieldValue(value)) }
    LaunchedEffect(value) {
        if (fieldValue.text != value) fieldValue = TextFieldValue(value, TextRange(value.length))
    }
    // On a television the soft keyboard is a full-screen overlay that owns the D-pad. Opening it
    // as soon as the field takes focus therefore trapped the remote in the first field of a form:
    // every DOWN went to the keyboard. A phone has no such conflict, so it keeps the old behaviour.
    val context = LocalContext.current
    val television = remember(context) { context.deviceForm() == DeviceForm.TELEVISION }
    val shape = RoundedCornerShape(Radius.sm)
    val readOnly = television && !editing

    fun setEditing(value: Boolean) {
        if (editing == value) return
        editing = value
        onEditingChange(value)
    }

    // BACK closes the keyboard before it reaches the form, so the field leaves typing mode as soon
    // as the keyboard is gone. Without this the field would still think it is typing after the
    // viewer dismissed the keyboard, and the next OK would reopen it instead of pressing a button.
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible, television) {
        if (television && !imeVisible) setEditing(false)
    }

    val fill by animateColorAsState(
        targetValue = if (focused) SurfaceRaised else SurfaceDark,
        animationSpec = tween(Motion.QUICK_MS),
        label = "fieldFill",
    )
    val ring by animateColorAsState(
        targetValue = if (focused) Accent else PanelEdge,
        animationSpec = tween(Motion.FOCUS_MS),
        label = "fieldRing",
    )

    Column {
        if (showLabel) {
            Text(
                text = label.uppercase(),
                style = Type.eyebrow.copy(color = if (focused) Accent else TextMuted, letterSpacing = 1.2.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(Space.xs))
        }
        BasicTextField(
            value = fieldValue,
            // A read-only field takes the focus without starting an input session, which is what
            // keeps the keyboard away until OK/Enter asks for it.
            readOnly = readOnly,
            onValueChange = { updated ->
                fieldValue = updated
                onValueChange(updated.text)
            },
            singleLine = true,
            textStyle = Type.body.copy(fontSize = 16.sp, color = TextPrimary),
            cursorBrush = SolidColor(Accent),
            visualTransformation = if (isPassword) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Next),
            // The caller's modifier (focusRequester/testTag/size) is applied to the editable node
            // itself, so `focusRequester(...).requestFocus()` really targets this field.
            modifier = modifier
                .fillMaxWidth()
                // Only claims the arrows when the caller named a neighbour: a search field keeps
                // its caret movement, a form field hands the D-pad to the next field.
                .then(
                    if (upFocus != null || downFocus != null) {
                        Modifier
                            .focusProperties {
                                upFocus?.let { up = it }
                                downFocus?.let { down = it }
                                rightFocus?.let { right = it }
                            }
                            // A focused text field consumes the vertical arrows for cursor movement
                            // before the focus system sees them, so the neighbour has to be picked
                            // in the preview pass. Only fields that were given a neighbour do this.
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionUp, Key.DirectionDown -> {
                                        val target = if (event.key == Key.DirectionUp) upFocus else downFocus
                                        target != null && runCatching { target.requestFocus() }.isSuccess
                                    }
                                    // RIGHT belongs to the caret while the viewer types. A field
                                    // that is only being walked past hands the key to the content
                                    // it names instead of the nearest node to the right.
                                    Key.DirectionRight -> {
                                        val target = rightFocus
                                        if (target != null && !editing) {
                                            runCatching { target.requestFocus() }.isSuccess
                                        } else {
                                            false
                                        }
                                    }
                                    // With no keyboard on screen yet, OK opens it for this field.
                                    Key.DirectionCenter, Key.Enter -> {
                                        if (television) {
                                            setEditing(true)
                                            keyboard?.show()
                                        }
                                        television
                                    }
                                    else -> false
                                }
                            }
                    } else {
                        // A lone field (the catalog and search filters) had no way out: a
                        // single-line BasicTextField consumes every arrow for the caret, so the
                        // D-pad could not leave it at all. Up and down hand the key back to the
                        // focus system, which moves to the nearest chip, result or poster; left
                        // and right keep moving the caret, which is what typing needs.
                        Modifier.onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val caret = fieldValue.selection
                            // A lone field can still name the content to its right. The caret
                            // keeps RIGHT while the viewer types, so only the walk-past case
                            // changes.
                            val contentTarget = rightFocus
                            if (event.key == Key.DirectionRight && contentTarget != null && !editing) {
                                val moved = runCatching { contentTarget.requestFocus() }.isSuccess
                                return@onPreviewKeyEvent moved
                            }
                            val direction = when (event.key) {
                                Key.DirectionUp -> FocusDirection.Up
                                Key.DirectionDown -> FocusDirection.Down
                                // At the edge of the text there is no caret movement left to do,
                                // so the arrow goes back to the focus system and the rail or the
                                // neighbouring control stays reachable.
                                Key.DirectionLeft -> if (caret.collapsed && caret.start == 0) {
                                    FocusDirection.Left
                                } else {
                                    null
                                }
                                Key.DirectionRight -> if (caret.collapsed && caret.end == fieldValue.text.length) {
                                    FocusDirection.Right
                                } else {
                                    null
                                }
                                else -> null
                            }
                            if (direction != null) {
                                focusManager.moveFocus(direction)
                                return@onPreviewKeyEvent true
                            }
                            // A lone field still has to be able to start typing on a television.
                            if (television && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                                setEditing(true)
                                keyboard?.show()
                                return@onPreviewKeyEvent true
                            }
                            false
                        }
                    },
                )
                .onFocusChanged {
                    focused = it.isFocused
                    onFocusChange(it.isFocused)
                    // Leaving the field ends typing: the next visit starts read-only again, so the
                    // keyboard never opens just because the focus came back.
                    if (!it.isFocused) setEditing(false)
                    if (it.isFocused && !television) keyboard?.show()
                }
                .clip(shape)
                .background(fill)
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color = ring,
                    shape = shape,
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (!showLabel && value.isEmpty()) {
                        Text(
                            text = label,
                            style = Type.body.copy(color = TextMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
        )
    }
}
