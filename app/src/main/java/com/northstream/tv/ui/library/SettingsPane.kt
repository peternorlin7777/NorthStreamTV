package com.northstream.tv.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.XtreamAccount
import com.northstream.tv.ui.components.BannerTone
import com.northstream.tv.ui.components.StatusBanner
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

/** Profile and account settings, including the security notes for stored credentials. */
@Composable
fun SettingsPane(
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
    /** The phone shell already puts the section name in its app bar. */
    showTitle: Boolean = true,
) {
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (showTitle) {
            Text(
                text = stringResource(R.string.settings_title),
                style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
            )
        }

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
        }

        Section(stringResource(R.string.settings_account)) {
            when (account) {
                Loadable.Loading -> Text(
                    text = stringResource(R.string.settings_loading_account),
                    style = TextStyle(fontSize = 13.sp, color = TextMuted),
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
                style = TextStyle(fontSize = 12.sp, color = TextMuted),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CatalogSettings.OPTIONS.forEach { hours ->
                    TvButton(
                        label = intervalLabel(hours),
                        onClick = { onRefreshIntervalChange(hours) },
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
                stringResource(R.string.settings_saved_positions),
                pluralStringResource(
                    R.plurals.settings_item_count,
                    continueWatchingCount,
                    continueWatchingCount,
                ),
            )
            Text(
                text = stringResource(R.string.settings_continue_explanation),
                style = TextStyle(fontSize = 12.sp, color = TextMuted),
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
                style = TextStyle(fontSize = 13.sp, color = TextMuted),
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
                style = TextStyle(fontSize = 13.sp, color = TextMuted),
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
            Surface(
                shape = RoundedCornerShape(16.dp),
                colors = SurfaceDefaults.colors(
                    containerColor = SurfaceDark,
                    contentColor = TextPrimary,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(26.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_delete_title),
                        style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                    )
                    Text(
                        text = stringResource(R.string.settings_delete_body, source.name),
                        style = TextStyle(fontSize = 14.sp, color = TextMuted),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvButton(
                            label = stringResource(R.string.cancel),
                            onClick = { confirmDelete = false },
                            modifier = Modifier.testTag("btn_cancel_delete"),
                        )
                        TvButton(
                            label = stringResource(R.string.delete),
                            onClick = {
                                confirmDelete = false
                                onDeleteProfile()
                            },
                            modifier = Modifier.testTag("btn_confirm_delete"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun intervalLabel(hours: Int): String = when (hours) {
    24 -> stringResource(R.string.interval_24)
    72 -> stringResource(R.string.interval_72)
    168 -> stringResource(R.string.interval_week)
    else -> stringResource(R.string.interval_hours, hours)
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Accent),
        )
        content()
        Spacer(modifier = Modifier.height(2.dp))
    }
}

@Composable
private fun InfoRow(label: String, value: String, highlight: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("info_$label"),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = TextStyle(fontSize = 13.sp, color = TextMuted),
            modifier = Modifier.width(190.dp),
        )
        Text(
            text = value,
            style = TextStyle(
                fontSize = 13.sp,
                color = if (highlight) androidx.compose.ui.graphics.Color(0xFFFF8A80) else TextPrimary,
            ),
        )
    }
}
