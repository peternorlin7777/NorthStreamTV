package com.northstream.tv.ui.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.northstream.tv.data.DemoPlaylist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import java.util.UUID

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
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp, vertical = 36.dp),
    ) {
        Text(
            text = "NorthStream TV",
            style = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
        )
        Text(
            text = "IPTV-spelare för Android TV · M3U/M3U8 och Xtream Codes",
            style = TextStyle(fontSize = 15.sp, color = TextMuted),
        )

        Spacer(modifier = Modifier.height(26.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Button(
                onClick = { dialogType = SourceType.M3U },
                modifier = Modifier.focusRequester(firstFocus),
            ) {
                Text(text = "Lägg till M3U/M3U8")
            }
            Button(onClick = { dialogType = SourceType.XTREAM }) {
                Text(text = "Lägg till Xtream Codes")
            }
            Button(onClick = onOpenDemo) {
                Text(text = "Öppna demokanaler")
            }
        }

        Spacer(modifier = Modifier.height(34.dp))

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
                    onDelete = { onDeleteSource(source) },
                )
            }
        }
    }

    dialogType?.let { type ->
        AddSourceDialog(
            type = type,
            onDismiss = { dialogType = null },
            onSave = { source ->
                onSaveSource(source)
                dialogType = null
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
            modifier = Modifier.weight(1f),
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
        Button(onClick = onDelete) {
            Text(text = "Ta bort")
        }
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
    val isXtream = type == SourceType.XTREAM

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
            modifier = Modifier.width(640.dp),
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 620.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = if (isXtream) "Lägg till Xtream Codes" else "Lägg till M3U/M3U8",
                    style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                )

                TvTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "Namn (valfritt)",
                    modifier = Modifier.fillMaxWidth(),
                )
                TvTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = if (isXtream) {
                        "Server-URL (t.ex. http://server:8080)"
                    } else {
                        "Spellistans URL (http/https)"
                    },
                    keyboardType = KeyboardType.Uri,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (isXtream) {
                    TvTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = "Användarnamn",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TvTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "Lösenord",
                        isPassword = true,
                        keyboardType = KeyboardType.Password,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                error?.let { message ->
                    Text(
                        text = message,
                        style = TextStyle(fontSize = 14.sp, color = androidx.compose.ui.graphics.Color(0xFFFF8A80)),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    Button(onClick = onDismiss) {
                        Text(text = "Avbryt")
                    }
                    Button(
                        onClick = {
                            error = when {
                                url.isBlank() -> "Ange en URL."
                                isXtream && username.isBlank() -> "Ange användarnamn."
                                isXtream && password.isBlank() -> "Ange lösenord."
                                else -> null
                            }
                            if (error != null) return@Button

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
                    ) {
                        Text(text = "Spara")
                    }
                }
            }
        }
    }
}
