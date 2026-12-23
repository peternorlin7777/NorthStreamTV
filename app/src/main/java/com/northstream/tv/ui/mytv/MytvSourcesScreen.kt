package com.northstream.tv.ui.mytv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import com.northstream.tv.R
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.MytvSourceStateStore
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.sources.M3uSourceDialog
import com.northstream.tv.ui.sources.XtreamLoginDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SourcesDialog { XTREAM, M3U }

private sealed interface SourceSheet {
    data class Actions(val source: PlaylistSource) : SourceSheet
    data class Info(val source: PlaylistSource) : SourceSheet
    data class Delete(val source: PlaylistSource) : SourceSheet
}

/**
 * Innehållskällor (anteckningarna punkt 16) - also the start screen when no profile is open:
 * a card per source with a check mark, the name, XCAPI/M3U, last update and expiry, the sort and
 * plus icons top right, "Uppdatera alla" at the bottom, and the per-source bottom menu with
 * Uppdatera, Uppdatera EPG, Rensa EPG, Inaktivera, Redigera, Ta bort and Info.
 *
 * The screen never touches storage itself: every change goes through the same callbacks the old
 * start screen used, so profiles, favourites, history and cached catalogs are handled identically.
 */
@Composable
fun MytvSourcesScreen(
    sources: List<PlaylistSource>,
    connectionTester: XtreamConnectionTester,
    disabledSourceIds: Set<String>,
    activeSourceId: String?,
    accountExpiresAtMillis: Long?,
    lastFetchedAt: suspend (PlaylistSource) -> Long?,
    updatingAll: Boolean,
    addedNote: String?,
    onDismissAddedNote: () -> Unit,
    onOpenSource: (PlaylistSource) -> Unit,
    onOpenDemo: () -> Unit,
    onSaveSource: (PlaylistSource) -> Unit,
    onDeleteSource: (PlaylistSource) -> Unit,
    onUpdateAll: () -> Unit,
    onUpdateSource: (PlaylistSource) -> Unit,
    onUpdateEpg: (PlaylistSource) -> Unit,
    onClearEpg: (PlaylistSource) -> Unit,
    onToggleDisabled: (PlaylistSource) -> Unit,
    onEditSource: (PlaylistSource) -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var addDialog by remember { mutableStateOf<SourcesDialog?>(null) }
    var sheet by remember { mutableStateOf<SourceSheet?>(null) }
    var sortAscending by remember { mutableStateOf(true) }

    val visibleSources = remember(sources, sortAscending) {
        if (sortAscending) sources.sortedBy { it.name.lowercase() } else sources.sortedByDescending { it.name.lowercase() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_sources"),
    ) {
        MytvTopBar(
            title = stringResource(R.string.mytv_content_sources),
            onBack = onBack,
            backTestTag = "mytv_sources_back",
            actions = {
                MytvIconButton(
                    icon = MytvIcons.SortLines,
                    description = stringResource(R.string.mytv_sort),
                    onClick = { sortAscending = !sortAscending },
                    modifier = Modifier.testTag("mytv_sources_sort"),
                )
                Box {
                    var addOpen by remember { mutableStateOf(false) }
                    MytvIconButton(
                        icon = MytvIcons.Plus,
                        description = stringResource(R.string.mytv_add_source),
                        onClick = { addOpen = true },
                        modifier = Modifier.testTag("mytv_sources_add"),
                    )
                    androidx.compose.material3.DropdownMenu(
                        expanded = addOpen,
                        onDismissRequest = { addOpen = false },
                    ) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.mytv_add_xtream),
                                    style = MytvType.body.copy(color = MytvColors.TextPrimary),
                                )
                            },
                            onClick = {
                                addOpen = false
                                addDialog = SourcesDialog.XTREAM
                            },
                            modifier = Modifier.testTag("btn_add_profile_xtream"),
                        )
                        androidx.compose.material3.DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.mytv_add_m3u),
                                    style = MytvType.body.copy(color = MytvColors.TextPrimary),
                                )
                            },
                            onClick = {
                                addOpen = false
                                addDialog = SourcesDialog.M3U
                            },
                            modifier = Modifier.testTag("btn_add_profile_m3u"),
                        )
                    }
                }
            },
        )

        if (sources.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(40.dp))
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MytvColors.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "N",
                        style = MytvType.pageTitle.copy(fontSize = 40.sp),
                        color = MytvColors.Black,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MytvType.detailTitle.copy(fontSize = 24.sp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.sources_empty),
                    style = MytvType.body.copy(
                        color = MytvColors.TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    ),
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(24.dp))
                AddSourceButton(
                    labelRes = R.string.mytv_add_xtream,
                    style = MytvPillStyle.WHITE,
                    onClick = { addDialog = SourcesDialog.XTREAM },
                    modifier = Modifier.fillMaxWidth().testTag("btn_add_xtream"),
                )
                Spacer(modifier = Modifier.height(10.dp))
                AddSourceButton(
                    labelRes = R.string.mytv_add_m3u,
                    style = MytvPillStyle.DARK,
                    onClick = { addDialog = SourcesDialog.M3U },
                    modifier = Modifier.fillMaxWidth().testTag("btn_add_m3u"),
                )
                Spacer(modifier = Modifier.height(10.dp))
                MytvPillButton(
                    label = stringResource(R.string.settings_open_demo),
                    onClick = onOpenDemo,
                    style = MytvPillStyle.OUTLINE,
                    modifier = Modifier.fillMaxWidth().testTag("btn_demo"),
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Short labels on the two half-width buttons so nothing is cut off on a phone.
                AddSourceButton(
                    labelRes = R.string.mytv_quick_xtream,
                    style = MytvPillStyle.DARK,
                    onClick = { addDialog = SourcesDialog.XTREAM },
                    modifier = Modifier.weight(1f).testTag("btn_add_xtream"),
                )
                AddSourceButton(
                    labelRes = R.string.mytv_quick_m3u,
                    style = MytvPillStyle.DARK,
                    onClick = { addDialog = SourcesDialog.M3U },
                    modifier = Modifier.weight(1f).testTag("btn_add_m3u"),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 16.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MytvPillButton(
                    label = stringResource(R.string.settings_open_demo),
                    onClick = onOpenDemo,
                    style = MytvPillStyle.OUTLINE,
                    modifier = Modifier.testTag("btn_demo"),
                )
                Spacer(modifier = Modifier.weight(1f))
            }
            addedNote?.let { note ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = note,
                        style = MytvType.caption.copy(color = MytvColors.Green),
                        modifier = Modifier.weight(1f).testTag("profile_added_note"),
                    )
                    MytvIconButton(
                        icon = MytvIcons.Close,
                        description = stringResource(R.string.close),
                        onClick = onDismissAddedNote,
                        iconSize = 16.dp,
                        tint = MytvColors.TextMuted,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(visibleSources, key = { it.id }) { source ->
                    val disabled = source.id in disabledSourceIds
                    val fetchedAt by produceState<Long?>(initialValue = null, source.id, source.url) {
                        value = runCatching { lastFetchedAt(source) }.getOrNull()
                    }
                    SourceCard(
                        source = source,
                        disabled = disabled,
                        active = source.id == activeSourceId,
                        fetchedAt = fetchedAt,
                        expiresAt = if (source.id == activeSourceId) accountExpiresAtMillis else null,
                        onClick = {
                            if (disabled) sheet = SourceSheet.Actions(source) else onOpenSource(source)
                        },
                        onMenu = { sheet = SourceSheet.Actions(source) },
                    )
                }
            }

            MytvPillButton(
                label = stringResource(
                    if (updatingAll) R.string.updating else R.string.mytv_update_all,
                ),
                onClick = onUpdateAll,
                enabled = !updatingAll,
                style = MytvPillStyle.WHITE,
                leadingIcon = MytvIcons.Refresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("mytv_update_all"),
            )
        }
    }

    when (addDialog) {
        SourcesDialog.XTREAM -> XtreamLoginDialog(
            connectionTester = connectionTester,
            onDismiss = { addDialog = null },
            onSave = { added ->
                addDialog = null
                onSaveSource(added)
            },
        )

        SourcesDialog.M3U -> M3uSourceDialog(
            onDismiss = { addDialog = null },
            onSave = { added ->
                addDialog = null
                onSaveSource(added)
            },
        )

        null -> Unit
    }

    when (val current = sheet) {
        is SourceSheet.Actions -> SourceActionsSheet(
            source = current.source,
            disabled = current.source.id in disabledSourceIds,
            onDismiss = { sheet = null },
            onAction = { action ->
                val target = current.source
                when (action) {
                    SourceAction.UPDATE -> {
                        sheet = null
                        onUpdateSource(target)
                    }

                    SourceAction.UPDATE_EPG -> {
                        sheet = null
                        onUpdateEpg(target)
                    }

                    SourceAction.CLEAR_EPG -> {
                        sheet = null
                        onClearEpg(target)
                    }

                    SourceAction.TOGGLE_DISABLED -> {
                        sheet = null
                        onToggleDisabled(target)
                    }

                    SourceAction.EDIT -> {
                        sheet = null
                        onEditSource(target)
                    }

                    SourceAction.DELETE -> sheet = SourceSheet.Delete(target)

                    SourceAction.INFO -> sheet = SourceSheet.Info(target)

                    SourceAction.OPEN -> {
                        sheet = null
                        if (target.id !in disabledSourceIds) onOpenSource(target)
                    }

                    SourceAction.CANCEL -> sheet = null
                }
            },
        )

        is SourceSheet.Info -> SourceInfoDialog(
            source = current.source,
            disabled = current.source.id in disabledSourceIds,
            onDismiss = { sheet = null },
        )

        is SourceSheet.Delete -> AlertDialog(
            onDismissRequest = { sheet = null },
            containerColor = MytvColors.CardRaised,
            title = {
                Text(
                    text = stringResource(R.string.sources_delete_title),
                    style = MytvType.cardTitle,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.sources_delete_body, current.source.name),
                    style = MytvType.body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = current.source
                        sheet = null
                        onDeleteSource(target)
                    },
                    modifier = Modifier.testTag("btn_confirm_delete"),
                ) {
                    Text(
                        text = stringResource(R.string.delete),
                        style = MytvType.button.copy(color = MytvColors.Red),
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { sheet = null },
                    modifier = Modifier.testTag("btn_cancel_delete"),
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        style = MytvType.button.copy(color = MytvColors.TextSecondary),
                    )
                }
            },
        )

        null -> Unit
    }
}

/** The plus-icon pill that opens the Xtream or M3U form; used on both the empty and the list screen. */
@Composable
private fun AddSourceButton(
    @androidx.annotation.StringRes labelRes: Int,
    style: MytvPillStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MytvPillButton(
        label = stringResource(labelRes),
        onClick = onClick,
        style = style,
        leadingIcon = MytvIcons.Plus,
        modifier = modifier,
    )
}

@Composable
private fun SourceCard(
    source: PlaylistSource,
    disabled: Boolean,
    active: Boolean,
    fetchedAt: Long?,
    expiresAt: Long?,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    MytvCard(
        modifier = Modifier
            .fillMaxWidth()
            .mytvFocus(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("source_${source.id}"),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .border(
                        width = 2.dp,
                        color = if (disabled) MytvColors.FieldBorder else MytvColors.Accent,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (!disabled) {
                    Icon(
                        imageVector = MytvIcons.Check,
                        contentDescription = stringResource(R.string.mytv_source_enabled),
                        tint = MytvColors.Accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    style = MytvType.cardTitle.copy(
                        fontSize = 15.sp,
                        color = if (disabled) MytvColors.TextMuted else MytvColors.TextPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(if (source.type == SourceType.XTREAM) "XCAPI" else "M3U")
                        append(" · ")
                        append(
                            if (fetchedAt != null && fetchedAt > 0) {
                                stringResource(R.string.mytv_last_update, formatSourceDate(fetchedAt))
                            } else {
                                stringResource(R.string.mytv_never_updated)
                            },
                        )
                    },
                    style = MytvType.caption.copy(fontSize = 11.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (disabled) {
                    Text(
                        text = stringResource(R.string.mytv_disabled),
                        style = MytvType.caption.copy(fontSize = 11.sp, color = MytvColors.TextMuted),
                    )
                } else if (expiresAt != null && expiresAt > 0) {
                    Text(
                        text = stringResource(R.string.mytv_expires, formatSourceDate(expiresAt)),
                        style = MytvType.caption.copy(fontSize = 11.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (active) {
                    Text(
                        text = stringResource(R.string.mytv_current_source),
                        style = MytvType.caption.copy(
                            fontSize = 10.sp,
                            color = MytvColors.Accent,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }
            MytvIconButton(
                icon = Icons.Filled.MoreVert,
                description = stringResource(R.string.mytv_source_menu),
                onClick = onMenu,
                tint = MytvColors.TextMuted,
                modifier = Modifier.testTag("source_menu_${source.id}"),
            )
            Icon(
                imageVector = MytvIcons.ChevronRight,
                contentDescription = null,
                tint = MytvColors.TextMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private enum class SourceAction {
    OPEN, UPDATE, UPDATE_EPG, CLEAR_EPG, TOGGLE_DISABLED, EDIT, DELETE, INFO, CANCEL,
}

@Composable
private fun SourceActionsSheet(
    source: PlaylistSource,
    disabled: Boolean,
    onDismiss: () -> Unit,
    onAction: (SourceAction) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color(0xB3000000)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MytvColors.CardRaised)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp)
                    .testTag("mytv_source_sheet"),
            ) {
                Text(
                    text = source.name,
                    style = MytvType.cardTitle.copy(fontSize = 15.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
                if (!disabled) {
                    SheetItem(
                        label = stringResource(R.string.mytv_action_open),
                        tag = "source_action_open",
                        onClick = { onAction(SourceAction.OPEN) },
                    )
                }
                SheetItem(
                    label = stringResource(R.string.mytv_action_update),
                    tag = "source_action_update",
                    onClick = { onAction(SourceAction.UPDATE) },
                )
                SheetItem(
                    label = stringResource(R.string.mytv_update_epg),
                    tag = "source_action_update_epg",
                    onClick = { onAction(SourceAction.UPDATE_EPG) },
                )
                SheetItem(
                    label = stringResource(R.string.mytv_action_clear_epg),
                    tag = "source_action_clear_epg",
                    onClick = { onAction(SourceAction.CLEAR_EPG) },
                )
                SheetItem(
                    label = stringResource(
                        if (disabled) R.string.mytv_action_enable else R.string.mytv_action_disable,
                    ),
                    tag = "source_action_toggle",
                    onClick = { onAction(SourceAction.TOGGLE_DISABLED) },
                )
                SheetItem(
                    label = stringResource(R.string.mytv_action_edit),
                    tag = "btn_edit_profile",
                    onClick = { onAction(SourceAction.EDIT) },
                )
                SheetItem(
                    label = stringResource(R.string.mytv_action_delete),
                    tag = "btn_delete_profile",
                    tint = MytvColors.Red,
                    onClick = { onAction(SourceAction.DELETE) },
                )
                SheetItem(
                    label = stringResource(R.string.mytv_action_info),
                    tag = "source_action_info",
                    onClick = { onAction(SourceAction.INFO) },
                )
                SheetItem(
                    label = stringResource(R.string.cancel),
                    tag = "source_action_cancel",
                    tint = MytvColors.TextSecondary,
                    onClick = { onAction(SourceAction.CANCEL) },
                )
            }
        }
    }
}

@Composable
private fun SheetItem(
    label: String,
    tag: String,
    onClick: () -> Unit,
    tint: androidx.compose.ui.graphics.Color = MytvColors.TextPrimary,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .mytvFocus(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MytvType.body.copy(color = tint, fontSize = 15.sp),
        )
    }
}

@Composable
private fun SourceInfoDialog(
    source: PlaylistSource,
    disabled: Boolean,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color(0xB3000000)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 560.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MytvColors.CardRaised)
                    .padding(18.dp)
                    .testTag("mytv_source_info"),
            ) {
                Text(
                    text = stringResource(R.string.mytv_action_info),
                    style = MytvType.tab.copy(fontWeight = FontWeight.SemiBold),
                )
                Spacer(modifier = Modifier.height(8.dp))
                MytvInfoRow(stringResource(R.string.settings_name), source.name)
                MytvInfoRow(
                    stringResource(R.string.settings_type),
                    if (source.type == SourceType.XTREAM) "XCAPI (Xtream Codes)" else "M3U",
                )
                MytvInfoRow(stringResource(R.string.settings_server), source.url)
                MytvInfoRow(
                    stringResource(R.string.settings_user),
                    source.username.orEmpty().ifBlank { "—" },
                )
                MytvInfoRow(stringResource(R.string.mytv_portal_id), source.id)
                MytvInfoRow(
                    stringResource(R.string.mytv_status),
                    stringResource(
                        if (disabled) R.string.mytv_disabled else R.string.mytv_enabled,
                    ),
                )
                Spacer(modifier = Modifier.height(10.dp))
                MytvPillButton(
                    label = stringResource(R.string.close),
                    onClick = onDismiss,
                    style = MytvPillStyle.WHITE,
                    modifier = Modifier.fillMaxWidth().testTag("mytv_source_info_close"),
                )
            }
        }
    }
}

/** "2026-12-22 14:05" for the sources card. */
internal fun formatSourceDate(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
