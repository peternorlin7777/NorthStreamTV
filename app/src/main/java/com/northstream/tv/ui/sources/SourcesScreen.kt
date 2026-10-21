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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.northstream.tv.data.DemoPlaylist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.components.DiagnosticsPanel
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import java.util.UUID
import kotlinx.coroutines.launch

/** Start screen: saved playlists, demo content and the two add-source forms. */
@Composable
fun SourcesScreen(
    sources: List<PlaylistSource>,
    onOpenSource: (PlaylistSource) -> Unit,
    onOpenDemo: () -> Unit,
    onSaveSource: (PlaylistSource) -> Unit,
    onDeleteSource: (PlaylistSource) -> Unit,
) {
    var dialogType by remember { mutableStateOf<SourceType?>(null) }
    var diagnostics by remember { mutableStateOf("Ingen knapp har tryckts ännu.") }
    val m3uFocus = remember { FocusRequester() }
    val xtreamFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    fun report(message: String) {
        diagnostics = message
    }

    // Deterministic startup focus: retried after the first layout instead of swallowing the
    // "FocusRequester is not initialized" exception, which left the D-pad with no focus target.
    LaunchedEffect(Unit) {
        diagnostics = if (m3uFocus.requestFocusWhenReady()) {
            "Startfokus satt på ”Lägg till M3U/M3U8” – fjärrkontroll redo."
        } else {
            "Kunde inte sätta startfokus automatiskt. Tryck på en knapp."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp, vertical = 30.dp),
    ) {
        Text(
            text = "NorthStream TV",
            style = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
        )
        Text(
            text = "IPTV-spelare för Android TV · M3U/M3U8 och Xtream Codes",
            style = TextStyle(fontSize = 15.sp, color = TextMuted),
        )

        Spacer(modifier = Modifier.height(22.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TvButton(
                label = "Lägg till M3U/M3U8",
                onClick = {
                    report("TRYCK registrerat: ”Lägg till M3U/M3U8” → M3U-formuläret öppnas.")
                    dialogType = SourceType.M3U
                },
                modifier = Modifier
                    .focusRequester(m3uFocus)
                    .testTag("btn_add_m3u"),
            )
            TvButton(
                label = "Lägg till Xtream Codes",
                onClick = {
                    report("TRYCK registrerat: ”Lägg till Xtream Codes” → Xtream-formuläret öppnas.")
                    dialogType = SourceType.XTREAM
                },
                modifier = Modifier
                    .focusRequester(xtreamFocus)
                    .testTag("btn_add_xtream"),
            )
            TvButton(
                label = "Öppna demokanaler",
                onClick = {
                    report(
                        "TRYCK registrerat: ”Öppna demokanaler” → kanalvyn öppnas med " +
                            "${DemoPlaylist.source.name}.",
                    )
                    onOpenDemo()
                },
                modifier = Modifier.testTag("btn_demo"),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        DiagnosticsPanel(
            message = "$diagnostics · sparade källor: ${sources.size}",
            modifier = Modifier.testTag("diagnostics"),
        )

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "Dina källor",
            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (sources.isEmpty()) {
            Text(
                text = "Inga källor ännu. Lägg till en spellista eller öppna demokanalerna " +
                    "(öppna, offentliga testströmmar).",
                style = TextStyle(fontSize = 15.sp, color = TextMuted),
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(sources, key = { it.id }) { source ->
                SourceRow(
                    source = source,
                    onOpen = { onOpenSource(source) },
                    onDelete = {
                        onDeleteSource(source)
                        report("TRYCK registrerat: ”Ta bort” → källan ”${source.name}” togs bort.")
                    },
                )
            }
        }
    }

    dialogType?.let { type ->
        val openerFocus = if (type == SourceType.M3U) m3uFocus else xtreamFocus
        AddSourceDialog(
            type = type,
            onDismiss = {
                dialogType = null
                report("Formuläret stängdes utan att spara.")
                scope.launch { openerFocus.requestFocusWhenReady() }
            },
            onSave = { source ->
                onSaveSource(source)
                dialogType = null
                report(
                    "SPARAT: ”${source.name}” (${source.type}) · källor: ${sources.size + 1}",
                )
                scope.launch { openerFocus.requestFocusWhenReady() }
            },
        )
    }
}

@Composable
private fun SourceRow(
    source: PlaylistSource,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val isDemo = source.id == DemoPlaylist.source.id
    val typeLabel = when (source.type) {
        SourceType.M3U -> "M3U/M3U8"
        SourceType.XTREAM -> "Xtream Codes"
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FocusableTile(
            onClick = onOpen,
            modifier = Modifier
                .weight(1f)
                .testTag("source_${source.id}"),
        ) {
            Text(
                text = source.name,
                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium, color = TextPrimary),
            )
            Text(
                text = if (isDemo) "$typeLabel · Testdata (offentliga testströmmar)" else typeLabel,
                style = TextStyle(fontSize = 13.sp, color = if (isDemo) Accent else TextMuted),
            )
        }
        TvButton(
            label = "Ta bort",
            onClick = onDelete,
            modifier = Modifier.testTag("btn_delete_${source.id}"),
        )
    }
}

@Composable
private fun AddSourceDialog(
    type: SourceType,
    onDismiss: () -> Unit,
    onSave: (PlaylistSource) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val urlFocus = remember { FocusRequester() }
    val isXtream = type == SourceType.XTREAM

    LaunchedEffect(Unit) {
        urlFocus.requestFocusWhenReady()
    }

    fun validate(): String? = when {
        url.isBlank() -> "Ange en URL."
        isXtream && username.isBlank() -> "Ange användarnamn."
        isXtream && password.isBlank() -> "Ange lösenord."
        else -> null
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
            // Fixed height: the fields scroll inside, while Spara/Avbryt always stay visible.
            // With the old wrap-content + single scroll Column the action row ended up below the
            // fold on 720p TV screens, so the form could not be completed with a remote.
            modifier = Modifier
                .width(640.dp)
                .fillMaxHeight(0.9f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (isXtream) "Lägg till Xtream Codes" else "Lägg till M3U/M3U8",
                    style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TvTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = "Namn (valfritt)",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("field_name"),
                    )
                    TvTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = if (isXtream) {
                            "Serveradress (t.ex. http://server:8080)"
                        } else {
                            "Spellistans URL (http/https)"
                        },
                        keyboardType = KeyboardType.Uri,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(urlFocus)
                            .testTag(if (isXtream) "field_xtream_server" else "field_m3u_url"),
                    )

                    if (isXtream) {
                        TvTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = "Användarnamn",
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("field_xtream_username"),
                        )
                        TvTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = "Lösenord",
                            isPassword = true,
                            keyboardType = KeyboardType.Password,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("field_xtream_password"),
                        )
                    }

                    error?.let { message ->
                        Text(
                            text = message,
                            style = TextStyle(
                                fontSize = 14.sp,
                                color = androidx.compose.ui.graphics.Color(0xFFFF8A80),
                            ),
                        )
                    }
                }

                DiagnosticsPanel(
                    message = "Formuläret är öppet för " +
                        (if (isXtream) "Xtream Codes" else "M3U/M3U8") +
                        " · använd pekskärm eller D-pad + Enter.",
                    modifier = Modifier.testTag("dialog_diagnostics"),
                )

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
                        onClick = {
                            error = validate()
                            if (error != null) return@TvButton

                            onSave(
                                PlaylistSource(
                                    id = UUID.randomUUID().toString(),
                                    name = name.trim().ifBlank {
                                        if (isXtream) "Xtream-konto" else "M3U-spellista"
                                    },
                                    type = type,
                                    url = url.trim(),
                                    username = username.trim().takeIf { isXtream && it.isNotEmpty() },
                                    password = password.takeIf { isXtream && it.isNotEmpty() },
                                ),
                            )
                        },
                        modifier = Modifier.testTag("btn_save"),
                    )
                }
            }
        }
    }
}
