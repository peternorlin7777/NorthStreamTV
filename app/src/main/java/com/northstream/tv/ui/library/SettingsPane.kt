package com.northstream.tv.ui.library

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.ui.components.accountSummary
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.components.BannerTone
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.PageHeader
import com.northstream.tv.ui.components.StatusBanner
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.sources.M3uSourceDialog
import com.northstream.tv.ui.sources.XtreamLoginDialog
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Danger
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type

/** Profile and account settings, including the security notes for stored credentials. */
@Composable
fun SettingsPane(
    source: PlaylistSource,
    account: Loadable<XtreamAccount>,
    favoritesCount: Int,
    versionName: String,
    onRetryAccount: () -> Unit,
    onEditProfile: () -> Unit,
    /** Verification for the Xtream form, the same tester the start screen uses. */
    connectionTester: XtreamConnectionTester,
    /** A profile added here: stored by the shell. Settings stays on screen. */
    onAddProfile: (PlaylistSource) -> Unit,
    onDeleteProfile: () -> Unit,
    onOpenDemo: () -> Unit,
    onClearFavorites: () -> Unit,
    onClearContinueWatching: () -> Unit,
    continueWatchingCount: Int,
    showContinueWatching: Boolean,
    onShowContinueWatchingChange: (Boolean) -> Unit,
    refreshIntervalHours: Int,
    onRefreshIntervalChange: (Int) -> Unit,
    /** True while a catalog refresh runs; the interval cannot be changed then. */
    catalogsLoading: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    // Which add form is open. Both forms are the ones the start screen already uses, so the
    // validation, the focus chain and the encrypted save are exactly the same code.
    var addDialog by remember { mutableStateOf<AddProfileDialog?>(null) }
    // The viewer stays in settings after adding, so this line is the confirmation that it worked.
    var addedProfileName by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Space.lg),
    ) {
        PageHeader(title = stringResource(R.string.settings_title))

        Section(stringResource(R.string.settings_profile)) {
            InfoRow(stringResource(R.string.settings_name), source.name)
            InfoRow(stringResource(R.string.settings_type), "Xtream Codes")
            InfoRow(stringResource(R.string.settings_server), source.url)
            InfoRow(stringResource(R.string.settings_user), source.username.orEmpty().ifBlank { "—" })
            InfoRow(
                label = stringResource(R.string.settings_password),
                value = if (source.password.isNullOrEmpty()) {
                    stringResource(R.string.settings_password_missing)
                } else {
                    stringResource(R.string.settings_password_saved)
                },
                highlight = source.password.isNullOrEmpty(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(
                    label = stringResource(R.string.settings_edit_profile),
                    onClick = onEditProfile,
                    modifier = Modifier.testTag("btn_edit_profile"),
                )
                TvButton(
                    label = stringResource(R.string.settings_delete_profile),
                    onClick = { confirmDelete = true },
                    modifier = Modifier.testTag("btn_delete_profile"),
                )
            }
            // A second profile is added from here, not from a profile picker: the start screen's
            // forms are reused unchanged, and nothing is opened after the save.
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(
                    label = stringResource(R.string.settings_add_xtream),
                    onClick = { addDialog = AddProfileDialog.XTREAM },
                    modifier = Modifier.testTag("btn_add_profile_xtream"),
                )
                TvButton(
                    label = stringResource(R.string.settings_add_m3u),
                    onClick = { addDialog = AddProfileDialog.M3U },
                    modifier = Modifier.testTag("btn_add_profile_m3u"),
                )
            }
            addedProfileName?.let { added ->
                Text(
                    text = stringResource(R.string.settings_profile_added, added),
                    style = Type.caption.copy(color = TextPrimary),
                    modifier = Modifier.testTag("profile_added_note"),
                )
            }
        }

        Section(stringResource(R.string.settings_account)) {
            when (account) {
                Loadable.Loading -> Text(
                    text = stringResource(R.string.settings_loading_account),
                    style = Type.body.copy(color = TextMuted),
                )

                is Loadable.Failed -> {
                    StatusBanner(
                        message = account.message.text(),
                        tone = BannerTone.ERROR,
                        modifier = Modifier.testTag("account_error"),
                    )
                    TvButton(
                        label = stringResource(R.string.retry),
                        onClick = onRetryAccount,
                        modifier = Modifier.testTag("btn_retry_account"),
                    )
                }

                is Loadable.Ready -> {
                    val info = account.value
                    StatusBanner(
                        message = accountSummary(info),
                        tone = if (info.isActive) BannerTone.SUCCESS else BannerTone.WARNING,
                        modifier = Modifier.testTag("account_status"),
                    )
                    InfoRow(
                        stringResource(R.string.settings_status),
                        info.status.ifBlank { stringResource(R.string.settings_unknown) },
                    )
                    InfoRow(
                        stringResource(R.string.settings_user_server),
                        info.username.ifBlank { "—" },
                    )
                    InfoRow(
                        stringResource(R.string.settings_connections),
                        stringResource(
                            R.string.settings_connections_value,
                            info.activeConnections ?: 0,
                            info.maxConnections ?: "?",
                        ),
                    )
                    InfoRow(
                        stringResource(R.string.settings_format),
                        info.allowedOutputFormats.joinToString(", ").ifBlank {
                            stringResource(R.string.settings_format_provider)
                        },
                    )
                    info.timezone?.let {
                        InfoRow(stringResource(R.string.settings_server_timezone), it)
                    }
                }
            }
        }

        Section(stringResource(R.string.settings_catalogs)) {
            Text(
                text = stringResource(R.string.settings_catalogs_explanation),
                style = Type.caption,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CatalogSettings.OPTIONS.forEach { hours ->
                    TvButton(
                        label = intervalLabel(hours),
                        onClick = { onRefreshIntervalChange(hours) },
                        enabled = !catalogsLoading,
                        selected = hours == refreshIntervalHours,
                        modifier = Modifier.testTag("btn_refresh_interval_$hours"),
                    )
                }
            }
            InfoRow(
                stringResource(R.string.interval_renews),
                stringResource(
                    R.string.settings_interval_after,
                    intervalLabel(refreshIntervalHours).lowercase(),
                ),
            )
        }

        Section(stringResource(R.string.settings_favorites)) {
            InfoRow(
                stringResource(R.string.settings_saved_favorites),
                pluralStringResource(
                    R.plurals.settings_item_count,
                    favoritesCount,
                    favoritesCount,
                ),
            )
            TvButton(
                label = stringResource(R.string.settings_clear_favorites),
                onClick = onClearFavorites,
                modifier = Modifier.testTag("btn_clear_favorites"),
            )
        }

        Section(stringResource(R.string.settings_continue)) {
            InfoRow(
                stringResource(R.string.settings_show_continue),
                stringResource(
                    if (showContinueWatching) R.string.settings_on else R.string.settings_off,
                ),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(
                    label = stringResource(R.string.settings_on),
                    onClick = { onShowContinueWatchingChange(true) },
                    selected = showContinueWatching,
                    modifier = Modifier.testTag("btn_show_continue_on"),
                )
                TvButton(
                    label = stringResource(R.string.settings_off),
                    onClick = { onShowContinueWatchingChange(false) },
                    selected = !showContinueWatching,
                    modifier = Modifier.testTag("btn_show_continue_off"),
                )
            }
            InfoRow(
                stringResource(R.string.settings_saved_positions),
                pluralStringResource(
                    R.plurals.settings_item_count,
                    continueWatchingCount,
                    continueWatchingCount,
                ),
            )
            Text(
                text = stringResource(R.string.settings_continue_explanation),
                style = Type.caption,
            )
            TvButton(
                label = stringResource(R.string.settings_clear_continue),
                onClick = onClearContinueWatching,
                modifier = Modifier.testTag("btn_clear_continue"),
            )
        }

        Section(stringResource(R.string.settings_test)) {
            Text(
                text = stringResource(R.string.settings_demo_explanation),
                style = Type.body.copy(color = TextMuted),
            )
            TvButton(
                label = stringResource(R.string.settings_open_demo),
                onClick = onOpenDemo,
                modifier = Modifier.testTag("btn_open_demo"),
            )
        }

        Section(stringResource(R.string.settings_security)) {
            Text(
                text = stringResource(R.string.settings_security_explanation),
                style = Type.body.copy(color = TextMuted),
            )
        }

        Section(stringResource(R.string.settings_about)) {
            InfoRow(
                stringResource(R.string.settings_app),
                "${stringResource(R.string.app_name)} $versionName",
            )
            InfoRow(
                stringResource(R.string.settings_playback),
                stringResource(R.string.settings_playback_engine),
            )
        }
    }

    if (confirmDelete) {
        Dialog(onDismissRequest = { confirmDelete = false }) {
            val dialogShape = RoundedCornerShape(Radius.lg)
            BoxWithConstraints {
                Surface(
                    shape = dialogShape,
                    colors = SurfaceDefaults.colors(
                        containerColor = SurfaceDark,
                        contentColor = TextPrimary,
                    ),
                    modifier = Modifier
                        .border(1.dp, GlassEdge, dialogShape)
                        .heightIn(max = maxHeight),
                ) {
                Column {
                    // The profile name can be long and is read at 2x text: the body scrolls while
                    // the cancel/delete row stays visible and focusable.
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(Space.xl),
                        verticalArrangement = Arrangement.spacedBy(Space.md),
                    ) {
                    Text(
                        text = stringResource(R.string.settings_delete_title),
                        style = Type.headline,
                    )
                    Text(
                        text = stringResource(R.string.settings_delete_body, source.name),
                        style = Type.body,
                    )
                    }
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.padding(start = Space.xl, end = Space.xl, bottom = Space.xl),
                        horizontalArrangement = Arrangement.spacedBy(Space.md),
                        verticalArrangement = Arrangement.spacedBy(Space.sm),
                    ) {
                        // The dialog owns the focus while it is open: without a request the remote
                        // kept pointing at the button behind it and OK did nothing.
                        val cancelFocus = remember { FocusRequester() }
                        LaunchedEffect(Unit) { cancelFocus.requestFocusWhenReady() }
                        TvButton(
                            label = stringResource(R.string.cancel),
                            onClick = { confirmDelete = false },
                            variant = ButtonVariant.GHOST,
                            modifier = Modifier
                                .focusRequester(cancelFocus)
                                .testTag("btn_cancel_delete"),
                        )
                        TvButton(
                            label = stringResource(R.string.delete),
                            onClick = {
                                confirmDelete = false
                                onDeleteProfile()
                            },
                            variant = ButtonVariant.PRIMARY,
                            modifier = Modifier.testTag("btn_confirm_delete"),
                        )
                    }
                    }
                }
            }
        }
    }

    when (addDialog) {
        AddProfileDialog.XTREAM -> XtreamLoginDialog(
            connectionTester = connectionTester,
            onDismiss = { addDialog = null },
            onSave = { added ->
                addDialog = null
                addedProfileName = added.name
                onAddProfile(added)
            },
        )

        AddProfileDialog.M3U -> M3uSourceDialog(
            onDismiss = { addDialog = null },
            onSave = { added ->
                addDialog = null
                addedProfileName = added.name
                onAddProfile(added)
            },
        )

        null -> Unit
    }
}

/** Which add-profile form is open. */
private enum class AddProfileDialog { XTREAM, M3U }

@Composable
private fun intervalLabel(hours: Int): String = when (hours) {
    24 -> stringResource(R.string.interval_24)
    72 -> stringResource(R.string.interval_72)
    168 -> stringResource(R.string.interval_week)
    else -> stringResource(R.string.interval_hours, hours)
}

/**
 * One settings block: a lit card with an accent bar, a heading and evenly spaced rows.
 *
 * Before this, sections were loose text on the bare background, which is what made a settings screen
 * with this much real information (account, catalogs, favourites, security) read like a dump rather
 * than a product.
 */
@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(Radius.md)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Glass)
            .background(Brush.verticalGradient(listOf(Color(0x0FFFFFFF), Color.Transparent)))
            .border(1.dp, GlassEdge, shape)
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(width = 3.dp, height = 16.dp)
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(Accent),
            )
            Spacer(modifier = Modifier.width(Space.sm))
            Text(text = title, style = Type.section)
        }
        Spacer(modifier = Modifier.height(Space.xxs))
        content()
    }
}

@Composable
private fun InfoRow(label: String, value: String, highlight: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .testTag("info_$label"),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = Type.caption,
            modifier = Modifier.width(200.dp),
        )
        Text(
            text = value,
            style = Type.body.copy(color = if (highlight) Danger else TextPrimary),
            modifier = Modifier.weight(1f),
        )
    }
}
