package com.northstream.tv.ui.mobile

import androidx.compose.foundation.background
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.components.accountSummary
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

private val SuccessColor = Color(0xFF9BE89B)
private val WarningColor = Color(0xFFFFD54F)
private val ErrorColor = Color(0xFFFF8A80)

/**
 * Phone settings: the same profile, account, catalog and cleanup actions as the TV pane, grouped
 * into Material 3 cards that scroll vertically and use normal touch buttons instead of the
 * 10-foot layout.
 */
@Composable
fun MobileSettingsScreen(
    source: PlaylistSource,
    account: Loadable<XtreamAccount>,
    favoritesCount: Int,
    versionName: String,
    onRetryAccount: () -> Unit,
    onEditProfile: () -> Unit,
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

    LazyColumn(
        modifier = modifier.testTag("mobile_settings"),
        contentPadding = PaddingValues(16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onEditProfile,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_edit_profile"),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_edit_profile),
                            maxLines = 1,
                        )
                    }
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_delete_profile"),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_delete_profile),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        item(key = "account") {
            SettingsCard(title = stringResource(R.string.settings_account)) {
                when (account) {
                    Loadable.Loading -> Text(
                        text = stringResource(R.string.settings_loading_account),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )

                    is Loadable.Failed -> {
                        Text(
                            text = account.message.text(),
                            style = MaterialTheme.typography.bodySmall,
                            color = ErrorColor,
                        )
                        TextButton(
                            onClick = onRetryAccount,
                            modifier = Modifier.testTag("btn_retry_account"),
                        ) {
                            Text(stringResource(R.string.retry))
                        }
                    }

                    is Loadable.Ready -> {
                        val info = account.value
                        Text(
                            text = accountSummary(info),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (info.isActive) SuccessColor else WarningColor,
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
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CatalogSettings.OPTIONS.forEach { hours ->
                        FilterChip(
                            selected = hours == refreshIntervalHours,
                            onClick = { onRefreshIntervalChange(hours) },
                            label = { Text(intervalLabel(hours)) },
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
                OutlinedButton(
                    onClick = onClearFavorites,
                    modifier = Modifier.testTag("btn_clear_favorites"),
                ) {
                    Text(stringResource(R.string.settings_clear_favorites))
                }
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
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                OutlinedButton(
                    onClick = onClearContinueWatching,
                    modifier = Modifier.testTag("btn_clear_continue"),
                ) {
                    Text(stringResource(R.string.settings_clear_continue))
                }
            }
        }

        item(key = "demo") {
            SettingsCard(title = stringResource(R.string.settings_test)) {
                Text(
                    text = stringResource(R.string.settings_demo_explanation),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                OutlinedButton(
                    onClick = onOpenDemo,
                    modifier = Modifier.testTag("btn_open_demo"),
                ) {
                    Text(stringResource(R.string.settings_open_demo))
                }
            }
        }

        item(key = "security") {
            SettingsCard(title = stringResource(R.string.settings_security)) {
                Text(
                    text = stringResource(R.string.settings_security_explanation),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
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
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = Accent,
        )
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
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (highlight) ErrorColor else TextPrimary,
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
