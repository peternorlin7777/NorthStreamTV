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
import androidx.compose.foundation.layout.width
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

    var errors by remember { mutableStateOf<Map<XtreamLoginField, String>>(emptyMap()) }
    var connecting by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf<XtreamAccount?>(null) }
    var connectError by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }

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
                .width(760.dp)
                .fillMaxHeight(0.92f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (existing == null) "Lägg till Xtream Codes" else "Redigera Xtream-profil",
                    style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                )
                Text(
                    text = "Fyll i uppgifterna från din leverantör. ”Anslut” kontrollerar kontot innan " +
                        "du sparar profilen.",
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
                        label = "Profilnamn (valfritt)",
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
                        label = "Serveradress (http://server:port)",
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
                        label = "Användarnamn",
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
                        label = "Lösenord",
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
                            label = if (showPassword) "Dölj lösenord" else "Visa lösenord",
                            onClick = { showPassword = !showPassword },
                            modifier = Modifier.testTag("btn_toggle_password"),
                        )
                    }
                    FieldError(errors[XtreamLoginField.PASSWORD])

                    when {
                        connecting -> StatusBanner(
                            message = "Ansluter till servern och kontrollerar kontot…",
                            tone = BannerTone.INFO,
                            modifier = Modifier.testTag("login_status"),
                        )
                        account != null -> StatusBanner(
                            message = "Ansluten: ${account!!.summary}" +
                                if (account!!.allowedOutputFormats.isEmpty()) {
                                    ""
                                } else {
                                    " · format: ${account!!.allowedOutputFormats.joinToString(", ")}"
                                },
                            tone = if (account!!.isActive) BannerTone.SUCCESS else BannerTone.WARNING,
                            modifier = Modifier.testTag("login_status"),
                        )
                        connectError != null -> StatusBanner(
                            message = connectError!!,
                            tone = BannerTone.ERROR,
                            modifier = Modifier.testTag("login_status"),
                        )
                        saveError != null -> StatusBanner(
                            message = saveError!!,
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
                        label = "Avbryt",
                        onClick = onDismiss,
                        modifier = Modifier.testTag("btn_cancel"),
                    )
                    TvButton(
                        label = "Spara",
                        enabled = !connecting,
                        onClick = {
                            saveError = null
                            val source = validatedSource() ?: return@TvButton
                            runCatching { onSave(source) }.onFailure { error ->
                                saveError = "Kunde inte spara profilen säkert: " +
                                    (error.message ?: "okänt fel")
                            }
                        },
                        modifier = Modifier.testTag("btn_save"),
                    )
                    TvButton(
                        label = if (connecting) "Ansluter…" else "Anslut",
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
                                    connectError = error.message ?: "Kunde inte ansluta till servern."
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
private fun FieldError(message: String?) {
    if (message == null) return
    Text(
        text = message,
        style = TextStyle(fontSize = 12.sp, color = androidx.compose.ui.graphics.Color(0xFFFF8A80)),
    )
}
