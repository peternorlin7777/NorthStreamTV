package com.northstream.tv.ui.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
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
import com.northstream.tv.ui.components.StatusBanner
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.accountSummary
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Xtream Codes login form.
 *
 * `Anslut` verifies the credentials against `player_api.php` and shows the account status;
 * `Spara` stores the profile on the device. The password is masked by default and can only be
 * revealed with the explicit toggle.
 */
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
    val firstFieldFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        firstFieldFocus.requestFocusWhenReady()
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(
                containerColor = SurfaceDark,
                contentColor = TextPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 760.dp)
                .fillMaxHeight(0.92f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(
                        if (existing == null) R.string.login_add_title else R.string.login_edit_title,
                    ),
                    style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                )
                Text(
                    text = stringResource(R.string.login_intro),
                    style = TextStyle(fontSize = 13.sp, color = TextMuted),
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TvTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = stringResource(R.string.login_profile_name),
                        modifier = Modifier
                            .fillMaxWidth()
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(firstFieldFocus)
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
                        modifier = Modifier
                            .fillMaxWidth()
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
                        modifier = Modifier
                            .fillMaxWidth()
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
                            modifier = Modifier.testTag("btn_toggle_password"),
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    TvButton(
                        label = stringResource(R.string.cancel),
                        onClick = onDismiss,
                        modifier = Modifier.testTag("btn_cancel"),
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
                        modifier = Modifier.testTag("btn_save"),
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
                        modifier = Modifier.testTag("btn_connect"),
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
        style = TextStyle(fontSize = 12.sp, color = androidx.compose.ui.graphics.Color(0xFFFF8A80)),
    )
}
