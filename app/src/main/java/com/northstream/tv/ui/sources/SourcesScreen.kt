package com.northstream.tv.ui.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.LocalConfiguration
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
import com.northstream.tv.data.DemoPlaylist
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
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

private enum class SourceDialog { M3U, XTREAM }

/** Start screen: saved profiles, demo content and the two add-source forms. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourcesScreen(
    sources: List<PlaylistSource>,
    connectionTester: XtreamConnectionTester,
    onOpenSource: (PlaylistSource) -> Unit,
    onOpenDemo: () -> Unit,
    onSaveSource: (PlaylistSource) -> Unit,
    onDeleteSource: (PlaylistSource) -> Unit,
) {
    var dialog by remember { mutableStateOf<SourceDialog?>(null) }
    val m3uFocus = remember { FocusRequester() }
    val xtreamFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (!m3uFocus.requestFocusWhenReady()) {
            xtreamFocus.requestFocusWhenReady()
        }
    }

    // The same start screen serves a phone in portrait and a 10-foot TV. The paddings, title size
    // and the action row follow the available width instead of assuming a receiver.
    val compact = LocalConfiguration.current.screenWidthDp < 600
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                horizontal = if (compact) 20.dp else 48.dp,
                vertical = if (compact) 20.dp else 30.dp,
            ),
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = TextStyle(
                fontSize = if (compact) 30.sp else 40.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
            ),
        )
        Text(
            text = stringResource(R.string.sources_subtitle),
            style = TextStyle(fontSize = 15.sp, color = TextMuted),
        )

        Spacer(modifier = Modifier.height(20.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TvButton(
                label = stringResource(R.string.sources_add_xtream),
                onClick = { dialog = SourceDialog.XTREAM },
                modifier = Modifier
                    .focusRequester(xtreamFocus)
                    .testTag("btn_add_xtream"),
            )
            TvButton(
                label = stringResource(R.string.sources_add_m3u),
                onClick = { dialog = SourceDialog.M3U },
                modifier = Modifier
                    .focusRequester(m3uFocus)
                    .testTag("btn_add_m3u"),
            )
            TvButton(
                label = stringResource(R.string.sources_open_demo),
                onClick = onOpenDemo,
                modifier = Modifier.testTag("btn_demo"),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.sources_storage_note, sources.size),
            style = TextStyle(fontSize = 12.sp, color = TextMuted),
        )

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = stringResource(R.string.sources_your_profiles),
            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (sources.isEmpty()) {
            Text(
                text = stringResource(R.string.sources_empty),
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

    when (dialog) {
        SourceDialog.M3U -> M3uSourceDialog(
            onDismiss = {
                dialog = null
                scope.launch { m3uFocus.requestFocusWhenReady() }
            },
            onSave = { source ->
                onSaveSource(source)
                dialog = null
                scope.launch { m3uFocus.requestFocusWhenReady() }
            },
        )

        SourceDialog.XTREAM -> XtreamLoginDialog(
            connectionTester = connectionTester,
            onDismiss = {
                dialog = null
                scope.launch { xtreamFocus.requestFocusWhenReady() }
            },
            onSave = { source ->
                onSaveSource(source)
                dialog = null
                scope.launch { xtreamFocus.requestFocusWhenReady() }
            },
        )

        null -> Unit
    }
}

@Composable
private fun SourceRow(
    source: PlaylistSource,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val isDemo = source.id == DemoPlaylist.source.id
    val demoLabel = stringResource(R.string.sources_testdata)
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
                text = buildString {
                    append(typeLabel)
                    source.username?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                    append(" · ").append(source.url)
                    if (isDemo) append(" · ").append(demoLabel)
                },
                style = TextStyle(fontSize = 13.sp, color = if (isDemo) Accent else TextMuted),
            )
        }
        TvButton(
            label = stringResource(R.string.sources_delete),
            onClick = onDelete,
            modifier = Modifier.testTag("btn_delete_${source.id}"),
        )
    }
}

/** M3U import stays available as a secondary option; Xtream is the primary flow. */
@Composable
private fun M3uSourceDialog(
    onDismiss: () -> Unit,
    onSave: (PlaylistSource) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val urlRequired = stringResource(R.string.error_url_required)
    val defaultName = stringResource(R.string.m3u_name_default)
    val urlFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        urlFocus.requestFocusWhenReady()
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
                .widthIn(max = 640.dp)
                .fillMaxHeight(0.9f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.m3u_dialog_title),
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
                        label = stringResource(R.string.m3u_name_label),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("field_name"),
                    )
                    TvTextField(
                        value = url,
                        onValueChange = {
                            url = it
                            error = null
                        },
                        label = stringResource(R.string.m3u_url_label),
                        keyboardType = KeyboardType.Uri,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(urlFocus)
                            .testTag("field_m3u_url"),
                    )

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
                        onClick = {
                            if (url.isBlank()) {
                                error = urlRequired
                                return@TvButton
                            }
                            onSave(
                                PlaylistSource(
                                    id = UUID.randomUUID().toString(),
                                    name = name.trim().ifBlank { defaultName },
                                    type = SourceType.M3U,
                                    url = url.trim(),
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
