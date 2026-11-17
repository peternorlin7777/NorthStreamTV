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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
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
) {
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Inställningar",
            style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
        )

        Section("Profil") {
            InfoRow("Namn", source.name)
            InfoRow("Typ", "Xtream Codes")
            InfoRow("Server", source.url)
            InfoRow("Användare", source.username.orEmpty().ifBlank { "—" })
            InfoRow(
                label = "Lösenord",
                value = if (source.password.isNullOrEmpty()) {
                    "Saknas – redigera profilen och ange lösenordet igen"
                } else {
                    "Sparat, krypterat med Android Keystore"
                },
                highlight = source.password.isNullOrEmpty(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(
                    label = "Redigera profil",
                    onClick = onEditProfile,
                    modifier = Modifier.testTag("btn_edit_profile"),
                )
                TvButton(
                    label = "Ta bort profil",
                    onClick = { confirmDelete = true },
                    modifier = Modifier.testTag("btn_delete_profile"),
                )
            }
        }

        Section("Konto") {
            when (account) {
                Loadable.Loading -> Text(
                    text = "Hämtar kontoinformation…",
                    style = TextStyle(fontSize = 13.sp, color = TextMuted),
                )

                is Loadable.Failed -> {
                    StatusBanner(
                        message = account.message,
                        tone = BannerTone.ERROR,
                        modifier = Modifier.testTag("account_error"),
                    )
                    TvButton(
                        label = "Försök igen",
                        onClick = onRetryAccount,
                        modifier = Modifier.testTag("btn_retry_account"),
                    )
                }

                is Loadable.Ready -> {
                    val info = account.value
                    StatusBanner(
                        message = info.summary,
                        tone = if (info.isActive) BannerTone.SUCCESS else BannerTone.WARNING,
                        modifier = Modifier.testTag("account_status"),
                    )
                    InfoRow("Status", info.status.ifBlank { "okänd" })
                    InfoRow("Användare (server)", info.username.ifBlank { "—" })
                    InfoRow(
                        "Anslutningar",
                        "${info.activeConnections ?: 0} aktiva av ${info.maxConnections ?: "?"} tillåtna",
                    )
                    InfoRow(
                        "Format",
                        info.allowedOutputFormats.joinToString(", ").ifBlank { "anges av servern" },
                    )
                    info.timezone?.let { InfoRow("Serverns tidszon", it) }
                }
            }
        }

        Section("Kataloger") {
            Text(
                text = "Kanaler, filmer och serier sparas på enheten och hämtas automatiskt igen " +
                    "först när de är äldre än det intervall du väljer. Knappen Hämta nu i rubriken " +
                    "för Live-TV, Filmer och Serier hämtar dem direkt.",
                style = TextStyle(fontSize = 12.sp, color = TextMuted),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CatalogSettings.OPTIONS.forEach { hours ->
                    TvButton(
                        label = CatalogSettings.label(hours),
                        onClick = { onRefreshIntervalChange(hours) },
                        selected = hours == refreshIntervalHours,
                        modifier = Modifier.testTag("btn_refresh_interval_$hours"),
                    )
                }
            }
            InfoRow(
                "Förnyas automatiskt",
                "efter ${CatalogSettings.label(refreshIntervalHours).lowercase()}",
            )
        }

        Section("Favoriter") {
            InfoRow("Sparade favoriter", "$favoritesCount st")
            TvButton(
                label = "Rensa favoriter",
                onClick = onClearFavorites,
                modifier = Modifier.testTag("btn_clear_favorites"),
            )
        }

        Section("Fortsätt titta") {
            InfoRow("Sparade positioner", "$continueWatchingCount st")
            Text(
                text = "Positioner sparas per profil utan strömadresser, så inga inloggningsuppgifter " +
                    "hamnar i historiken.",
                style = TextStyle(fontSize = 12.sp, color = TextMuted),
            )
            TvButton(
                label = "Rensa fortsätt titta",
                onClick = onClearContinueWatching,
                modifier = Modifier.testTag("btn_clear_continue"),
            )
        }

        Section("Test") {
            Text(
                text = "Demokanalerna är öppna testströmmar och fungerar utan konto.",
                style = TextStyle(fontSize = 13.sp, color = TextMuted),
            )
            TvButton(
                label = "Öppna demokanaler",
                onClick = onOpenDemo,
                modifier = Modifier.testTag("btn_open_demo"),
            )
        }

        Section("Säkerhet") {
            Text(
                text = "Lösenordet sparas krypterat i Android Keystore och skickas bara till din " +
                    "leverantörs server. Appen loggar aldrig lösenord eller fullständiga " +
                    "strömadresser.",
                style = TextStyle(fontSize = 13.sp, color = TextMuted),
            )
        }

        Section("Om") {
            InfoRow("App", "NorthStream TV $versionName")
            InfoRow("Avspelning", "Media3 / ExoPlayer (HLS, DASH, MP4, MKV)")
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
                        text = "Ta bort profilen?",
                        style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                    )
                    Text(
                        text = "”${source.name}” och dess sparade uppgifter tas bort från enheten. " +
                            "Favoriter för profilen tas också bort.",
                        style = TextStyle(fontSize = 14.sp, color = TextMuted),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvButton(
                            label = "Avbryt",
                            onClick = { confirmDelete = false },
                            modifier = Modifier.testTag("btn_cancel_delete"),
                        )
                        TvButton(
                            label = "Ta bort",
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
