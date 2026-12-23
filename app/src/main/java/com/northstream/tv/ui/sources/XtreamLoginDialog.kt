package com.northstream.tv.ui.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import com.northstream.tv.core.text
import com.northstream.tv.core.userMessageOrNull
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.data.xtream.XtreamLoginDraft
import com.northstream.tv.data.xtream.XtreamLoginField
import com.northstream.tv.data.xtream.XtreamLoginValidator
import com.northstream.tv.ui.components.BannerTone
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.StatusBanner
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.DeviceForm
import com.northstream.tv.ui.components.accountSummary
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.deviceForm
import com.northstream.tv.ui.theme.Danger
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.Type
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Xtream Codes login form.
 *
 * `Anslut` verifies the credentials against `player_api.php` and shows the account status;
 * `Spara` stores the profile on the device. The password is masked by default and can only be
 * revealed with the explicit toggle.
 *
 * The form is a glass card with the actions pinned to the bottom: a viewer filling in a URL with a
 * remote must never have to scroll to find "Anslut". Errors appear where the field is, not in a
 * toast, so the eye never leaves the form.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun XtreamLoginDialog(
    connectionTester: XtreamConnectionTester,
    onDismiss: () -> Unit,
    onSave: (PlaylistSource) -> Unit,
    existing: PlaylistSource? = null,
) {
    val profileKey = existing?.id
    var name by remember(profileKey) { mutableStateOf(existing?.name.orEmpty()) }
    var server by remember(profileKey) { mutableStateOf(existing?.url.orEmpty()) }
    var username by remember(profileKey) { mutableStateOf(existing?.username.orEmpty()) }
    var password by remember(profileKey) { mutableStateOf(existing?.password.orEmpty()) }
    var showPassword by remember { mutableStateOf(false) }

    var errors by remember { mutableStateOf<Map<XtreamLoginField, UserMessage>>(emptyMap()) }
    var connecting by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf<XtreamAccount?>(null) }
    var connectError by remember { mutableStateOf<UserMessage?>(null) }
    var saveError by remember { mutableStateOf<UserMessage?>(null) }

    val scope = rememberCoroutineScope()

    // A remote has no Tab key, so the form names every neighbour itself: down walks the fields in
    // the order they are read, and up from the action row returns to the last field. Without this
    // a text field keeps the vertical arrows for the caret and the viewer is stuck in field one.
    val nameFocus = remember { FocusRequester() }
    val serverFocus = remember { FocusRequester() }
    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val toggleFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }
    val connectFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        serverFocus.requestFocusWhenReady()
    }

    fun currentDraft() = XtreamLoginDraft(
        name = name,
        server = server,
        username = username,
        password = password,
    )

    fun validatedSource(): PlaylistSource? {
        val validation = XtreamLoginValidator.validate(currentDraft())
        errors = validation.errors
        if (!validation.isValid) return null
        return XtreamLoginValidator.toSource(
            draft = currentDraft(),
            id = existing?.id ?: UUID.randomUUID().toString(),
            outputFormats = account?.allowedOutputFormats ?: existing?.outputFormats.orEmpty(),
        )
    }

    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // On a television the dialog window is laid out edge to edge, so BACK reaches the dialog even
    // while the keyboard is up. The keyboard is what the viewer wants to close first, so the form
    // closes it and keeps the back press for itself. A phone already gets this from the system.
    val dialogContext = LocalContext.current
    val isTelevision = remember(dialogContext) {
        dialogContext.deviceForm() == DeviceForm.TELEVISION
    }
    // True while a field on the television is in typing mode, which is exactly when the keyboard
    // is up. The dialog window does not report the keyboard inset, so the field tells it instead.
    var typing by remember { mutableStateOf(false) }

    // A successful check is the end of the typing, not the start of a new field: the keyboard goes
    // away and the remote lands on the action that finishes the form (Save). Without this the
    // dialog could leave the focus in a text field with the keyboard open after Connect.
    LaunchedEffect(account) {
        if (account != null) {
            keyboard?.hide()
            focusManager.clearFocus()
            saveFocus.requestFocusWhenReady()
        }
    }

    Dialog(
        onDismissRequest = {
            if (isTelevision && typing) {
                // First back press: close the keyboard and leave the field. The form stays.
                keyboard?.hide()
                focusManager.clearFocus()
            } else {
                onDismiss()
            }
        },
        // The dialog window has to see the real insets: with the default decor fitting the window
        // already consumed them, so the form had no idea the keyboard was covering its buttons.
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val shape = RoundedCornerShape(Radius.lg)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xC902050A))
                // The card never grows past the space the system leaves: bars and cutout first, then
                // the keyboard. With the keyboard up the form keeps its title and its action row
                // and only the field area scrolls.
                // The keyboard's inset already reaches over the navigation bar's strip while it
                // is up, so the two sources are combined with `union` - per edge the larger value -
                // rather than being added, which would reserve the bar's height twice and shrink
                // the field area for nothing.
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .widthIn(max = 760.dp)
                    .fillMaxHeight(0.92f)
                    .clip(shape)
                    .background(Glass)
                    .background(
                        Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color.Transparent)),
                    )
                    .border(1.dp, GlassEdge, shape)
                    .padding(Space.xl),
                verticalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                // The title stays pinned so it is readable at 1,5x/2x without scrolling; the
                // intro and the fields scroll, and the action row stays outside the scroll area
                // (P6). Previously the intro sat in the fixed part, where it could grow above the
                // window while the buttons were pushed below it.
                Text(
                    text = stringResource(
                        if (existing == null) R.string.login_add_title else R.string.login_edit_title,
                    ),
                    style = Type.headline,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Space.sm),
                ) {
                    Text(
                        text = stringResource(R.string.login_intro),
                        style = Type.caption,
                    )
                    TvTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = stringResource(R.string.login_profile_name),
                        downFocus = serverFocus,
                        onEditingChange = { typing = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(nameFocus)
                            .testTag("field_xtream_name"),
                    )

                    TvTextField(
                        value = server,
                        onValueChange = {
                            server = it
                            errors = errors - XtreamLoginField.SERVER
                        },
                        label = stringResource(R.string.login_server),
                        keyboardType = KeyboardType.Uri,
                        upFocus = nameFocus,
                        downFocus = usernameFocus,
                        onEditingChange = { typing = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(serverFocus)
                            .testTag("field_xtream_server"),
                    )
                    FieldError(errors[XtreamLoginField.SERVER])

                    TvTextField(
                        value = username,
                        onValueChange = {
                            username = it
                            errors = errors - XtreamLoginField.USERNAME
                        },
                        label = stringResource(R.string.login_username),
                        upFocus = serverFocus,
                        downFocus = passwordFocus,
                        onEditingChange = { typing = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(usernameFocus)
                            .testTag("field_xtream_username"),
                    )
                    FieldError(errors[XtreamLoginField.USERNAME])

                    TvTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            errors = errors - XtreamLoginField.PASSWORD
                        },
                        label = stringResource(R.string.login_password),
                        isPassword = !showPassword,
                        keyboardType = KeyboardType.Password,
                        upFocus = usernameFocus,
                        downFocus = toggleFocus,
                        onEditingChange = { typing = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(passwordFocus)
                            .testTag("field_xtream_password"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvButton(
                            label = stringResource(
                                if (showPassword) R.string.login_hide_password else R.string.login_show_password,
                            ),
                            onClick = { showPassword = !showPassword },
                            variant = ButtonVariant.GHOST,
                            compact = true,
                            modifier = Modifier
                                .focusRequester(toggleFocus)
                                .focusProperties {
                                    up = passwordFocus
                                    down = cancelFocus
                                }
                                .testTag("btn_toggle_password"),
                        )
                    }
                    FieldError(errors[XtreamLoginField.PASSWORD])

                    when {
                        connecting -> StatusBanner(
                            message = stringResource(R.string.login_connecting_status),
                            tone = BannerTone.INFO,
                            modifier = Modifier.testTag("login_status"),
                        )
                        account != null -> StatusBanner(
                            message = stringResource(R.string.login_connected, accountSummary(account!!)) +
                                if (account!!.allowedOutputFormats.isEmpty()) {
                                    ""
                                } else {
                                    stringResource(
                                        R.string.login_formats_suffix,
                                        account!!.allowedOutputFormats.joinToString(", "),
                                    )
                                },
                            tone = if (account!!.isActive) BannerTone.SUCCESS else BannerTone.WARNING,
                            modifier = Modifier.testTag("login_status"),
                        )
                        connectError != null -> StatusBanner(
                            message = connectError!!.text(),
                            tone = BannerTone.ERROR,
                            modifier = Modifier.testTag("login_status"),
                        )
                        saveError != null -> StatusBanner(
                            message = saveError!!.text(),
                            tone = BannerTone.ERROR,
                            modifier = Modifier.testTag("login_status"),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                // A row that can wrap: at 1,5x and 2x three action labels no longer fit side by
                // side, and a squeezed button broke its own label ("Con nect") instead of moving to
                // a second line. Every action stays whole and reachable either way.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.md, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(Space.sm),
                ) {
                    TvButton(
                        label = stringResource(R.string.cancel),
                        onClick = onDismiss,
                        variant = ButtonVariant.GHOST,
                        modifier = Modifier
                            .focusRequester(cancelFocus)
                            .focusProperties { up = passwordFocus }
                            .testTag("btn_cancel"),
                    )
                    TvButton(
                        label = stringResource(R.string.save),
                        enabled = !connecting,
                        onClick = {
                            saveError = null
                            val source = validatedSource() ?: return@TvButton
                            runCatching { onSave(source) }.onFailure { error ->
                                saveError = UserMessage(
                                    R.string.login_save_failed,
                                    listOf(
                                        error.userMessageOrNull()
                                            ?: UserMessage(R.string.login_unknown_error),
                                    ),
                                )
                            }
                        },
                        modifier = Modifier
                            .focusRequester(saveFocus)
                            .focusProperties { up = passwordFocus }
                            .testTag("btn_save"),
                    )
                    TvButton(
                        label = stringResource(
                            if (connecting) R.string.login_connecting else R.string.login_connect,
                        ),
                        enabled = !connecting,
                        onClick = {
                            connectError = null
                            saveError = null
                            val source = validatedSource() ?: return@TvButton
                            scope.launch {
                                connecting = true
                                try {
                                    account = connectionTester.test(source)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    account = null
                                    connectError = error.userMessageOrNull()
                                        ?: UserMessage(R.string.login_connect_failed)
                                } finally {
                                    connecting = false
                                }
                            }
                        },
                        variant = ButtonVariant.PRIMARY,
                        modifier = Modifier
                            .focusRequester(connectFocus)
                            .focusProperties { up = passwordFocus }
                            .testTag("btn_connect"),
                    )
                }
            }
        }
    }
}

@Composable
private fun FieldError(message: UserMessage?) {
    if (message == null) return
    Text(
        text = message.text(),
        style = Type.caption.copy(color = Danger),
    )
}
