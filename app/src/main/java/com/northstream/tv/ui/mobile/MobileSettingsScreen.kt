package com.northstream.tv.ui.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.accountSummary
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.sources.M3uSourceDialog
import com.northstream.tv.ui.sources.XtreamLoginDialog
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Danger
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.Success
import com.northstream.tv.ui.theme.TextSecondary
import com.northstream.tv.ui.theme.Type
import com.northstream.tv.ui.theme.Warning

/**
 * Phone settings: the same profile, account, catalog and cleanup actions as the TV pane, grouped
 * into soft cards that scroll vertically and use normal touch buttons instead of the 10-foot
 * layout.
 *
 * Each card has one heading in the section scale, information rows with the label muted and the
 * value readable, and destructive actions kept visually quiet.
 */
@Composable
fun MobileSettingsScreen(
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
    refreshIntervalHours: Int,
    onRefreshIntervalChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    // The same two forms the start screen uses: one validation, one encrypted save.
    var addDialog by remember { mutableStateOf<AddProfileDialog?>(null) }
    // Staying in settings is the point, so the added profile is confirmed here instead of on a
    // screen the viewer was sent to.
    var addedProfileName by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier.testTag("mobile_settings"),
        contentPadding = PaddingValues(start = Space.lg, end = Space.lg, top = Space.sm, bottom = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        item(key = "profile") {
            SettingsCard(title = stringResource(R.string.settings_profile)) {
                MobileInfoRow(stringResource(R.string.settings_name), source.name)
                MobileInfoRow(stringResource(R.string.settings_type), "Xtream Codes")
                MobileInfoRow(stringResource(R.string.settings_server), source.url)
                MobileInfoRow(
                    stringResource(R.string.settings_user),
                    source.username.orEmpty().ifBlank { "—" },
                )
                MobileInfoRow(
                    label = stringResource(R.string.settings_password),
                    value = if (source.password.isNullOrEmpty()) {
                        stringResource(R.string.settings_password_missing)
                    } else {
                        stringResource(R.string.settings_password_saved)
                    },
                    highlight = source.password.isNullOrEmpty(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    TvButton(
                        label = stringResource(R.string.settings_edit_profile),
                        onClick = onEditProfile,
                        variant = ButtonVariant.SECONDARY,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_edit_profile"),
                    )
                    TvButton(
                        label = stringResource(R.string.settings_delete_profile),
                        onClick = { confirmDelete = true },
                        variant = ButtonVariant.GHOST,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_delete_profile"),
                    )
                }
                // A second profile is added from here, not from a profile picker.
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    TvButton(
                        label = stringResource(R.string.settings_add_xtream),
                        onClick = { addDialog = AddProfileDialog.XTREAM },
                        variant = ButtonVariant.SECONDARY,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_add_profile_xtream"),
                    )
                    TvButton(
                        label = stringResource(R.string.settings_add_m3u),
                        onClick = { addDialog = AddProfileDialog.M3U },
                        variant = ButtonVariant.GHOST,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_add_profile_m3u"),
                    )
                }
                addedProfileName?.let { added ->
                    Text(
                        text = stringResource(R.string.settings_profile_added, added),
                        style = Type.caption,
                        color = Success,
                        modifier = Modifier.testTag("profile_added_note"),
                    )
                }
            }
        }

        item(key = "account") {
            SettingsCard(title = stringResource(R.string.settings_account)) {
                when (account) {
                    Loadable.Loading -> Text(
                        text = stringResource(R.string.settings_loading_account),
                        style = Type.caption,
                    )

                    is Loadable.Failed -> {
                        Text(
                            text = account.message.text(),
                            style = Type.caption.copy(color = Danger),
                        )
                        TvButton(
                            label = stringResource(R.string.retry),
                            onClick = onRetryAccount,
                            variant = ButtonVariant.GHOST,
                            modifier = Modifier.testTag("btn_retry_account"),
                        )
                    }

                    is Loadable.Ready -> {
                        val info = account.value
                        Text(
                            text = accountSummary(info),
                            style = Type.body.copy(
                                color = if (info.isActive) Success else Warning,
                            ),
                        )
                        MobileInfoRow(
                            stringResource(R.string.settings_status),
                            info.status.ifBlank { stringResource(R.string.settings_unknown) },
                        )
                        MobileInfoRow(
                            stringResource(R.string.settings_user_server),
                            info.username.ifBlank { "—" },
                        )
                        MobileInfoRow(
                            stringResource(R.string.settings_connections),
                            stringResource(
                                R.string.settings_connections_value,
                                info.activeConnections ?: 0,
                                info.maxConnections ?: "?",
                            ),
                        )
                        MobileInfoRow(
                            stringResource(R.string.settings_format),
                            info.allowedOutputFormats.joinToString(", ").ifBlank {
                                stringResource(R.string.settings_format_provider)
                            },
                        )
                        info.timezone?.let {
                            MobileInfoRow(stringResource(R.string.settings_server_timezone), it)
                        }
                    }
                }
            }
        }

        item(key = "catalogs") {
            SettingsCard(title = stringResource(R.string.settings_catalogs)) {
                Text(
                    text = stringResource(R.string.settings_catalogs_explanation),
                    style = Type.caption,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    CatalogSettings.OPTIONS.forEach { hours ->
                        MobileFilterChip(
                            selected = hours == refreshIntervalHours,
                            label = intervalLabel(hours),
                            onClick = { onRefreshIntervalChange(hours) },
                            modifier = Modifier.testTag("btn_refresh_interval_$hours"),
                        )
                    }
                }
                MobileInfoRow(
                    stringResource(R.string.interval_renews),
                    stringResource(
                        R.string.settings_interval_after,
                        intervalLabel(refreshIntervalHours).lowercase(),
                    ),
                )
            }
        }

        item(key = "favorites") {
            SettingsCard(title = stringResource(R.string.settings_favorites)) {
                MobileInfoRow(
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
                    variant = ButtonVariant.GHOST,
                    modifier = Modifier.testTag("btn_clear_favorites"),
                )
            }
        }

        item(key = "continue") {
            SettingsCard(title = stringResource(R.string.settings_continue)) {
                MobileInfoRow(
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
                    variant = ButtonVariant.GHOST,
                    modifier = Modifier.testTag("btn_clear_continue"),
                )
            }
        }

        item(key = "demo") {
            SettingsCard(title = stringResource(R.string.settings_test)) {
                Text(
                    text = stringResource(R.string.settings_demo_explanation),
                    style = Type.caption,
                )
                TvButton(
                    label = stringResource(R.string.settings_open_demo),
                    onClick = onOpenDemo,
                    variant = ButtonVariant.GHOST,
                    modifier = Modifier.testTag("btn_open_demo"),
                )
            }
        }

        item(key = "security") {
            SettingsCard(title = stringResource(R.string.settings_security)) {
                Text(
                    text = stringResource(R.string.settings_security_explanation),
                    style = Type.caption,
                )
            }
        }

        item(key = "about") {
            SettingsCard(title = stringResource(R.string.settings_about)) {
                MobileInfoRow(
                    stringResource(R.string.settings_app),
                    "${stringResource(R.string.app_name)} $versionName",
                )
                MobileInfoRow(
                    stringResource(R.string.settings_playback),
                    stringResource(R.string.settings_playback_engine),
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            shape = RoundedCornerShape(Radius.lg),
            title = { Text(stringResource(R.string.settings_delete_title)) },
            text = { Text(stringResource(R.string.settings_delete_body, source.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDeleteProfile()
                    },
                    modifier = Modifier.testTag("btn_confirm_delete"),
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmDelete = false },
                    modifier = Modifier.testTag("btn_cancel_delete"),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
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
private fun SettingsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    MobileCard {
        Text(text = title, style = Type.section, color = Accent)
        content()
    }
}

@Composable
private fun MobileInfoRow(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = Type.caption,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = Type.body.copy(color = if (highlight) Danger else TextSecondary),
            modifier = Modifier.weight(1.5f),
        )
    }
}

@Composable
private fun intervalLabel(hours: Int): String = when (hours) {
    24 -> stringResource(R.string.interval_24)
    72 -> stringResource(R.string.interval_72)
    168 -> stringResource(R.string.interval_week)
    else -> stringResource(R.string.interval_hours, hours)
}

