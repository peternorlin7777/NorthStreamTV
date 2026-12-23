package com.northstream.tv.ui.mytv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.northstream.tv.R
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.local.MytvBackupManager
import com.northstream.tv.data.local.MytvRestoreResult
import com.northstream.tv.data.local.SourceStore
import com.northstream.tv.data.model.PlaylistSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Backup & Återst. (anteckningarna punkt 17): the backup icon in a dark circle, the heading, the
 * copy "Säkerhetskopiera dina data och återställ dem enkelt, när som helst." and the two buttons
 * "Säkerhetskopiering" and "Återställ".
 */
@Composable
fun MytvBackupScreen(
    sources: List<PlaylistSource>,
    sourceStore: SourceStore,
    favoritesStore: FavoritesStore,
    continueWatchingStore: ContinueWatchingStore,
    catalogSettings: CatalogSettings,
    disabledSourceIds: Set<String>,
    onRestored: (Set<String>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val manager = remember(context) { MytvBackupManager(context) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_backup"),
    ) {
        MytvTopBar(
            title = stringResource(R.string.mytv_backup_restore),
            onBack = onBack,
            backTestTag = "mytv_backup_back",
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(22.dp))
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(CircleShape)
                    .background(MytvColors.Card),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MytvIcons.Backup,
                    contentDescription = null,
                    tint = MytvColors.TextPrimary,
                    modifier = Modifier.size(46.dp),
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.mytv_backup_restore),
                style = MytvType.detailTitle.copy(fontSize = 22.sp),
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.mytv_backup_copy),
                style = MytvType.body.copy(color = MytvColors.TextSecondary, lineHeight = 21.sp),
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(26.dp))
            MytvPillButton(
                label = stringResource(R.string.mytv_backup_button),
                onClick = {
                    if (busy) return@MytvPillButton
                    busy = true
                    status = null
                    failed = false
                    scope.launch(Dispatchers.Main.immediate) {
                        val ok = manager.backup(
                            sources = sources,
                            favoritesStore = favoritesStore,
                            continueWatchingStore = continueWatchingStore,
                            catalogSettings = catalogSettings,
                            disabledSourceIds = disabledSourceIds,
                        )
                        failed = !ok
                        status = if (ok) {
                            context.getString(
                                R.string.mytv_backup_done,
                                manager.backupFile().absolutePath,
                            )
                        } else {
                            context.getString(R.string.mytv_backup_failed)
                        }
                        busy = false
                    }
                },
                enabled = !busy,
                style = MytvPillStyle.WHITE,
                leadingIcon = MytvIcons.Backup,
                modifier = Modifier.fillMaxWidth().testTag("mytv_backup_create"),
            )
            Spacer(modifier = Modifier.height(10.dp))
            MytvPillButton(
                label = stringResource(R.string.mytv_restore_button),
                onClick = {
                    if (busy) return@MytvPillButton
                    busy = true
                    status = null
                    failed = false
                    scope.launch(Dispatchers.Main.immediate) {
                        val result = manager.restore(
                            sourceStore = sourceStore,
                            favoritesStore = favoritesStore,
                            continueWatchingStore = continueWatchingStore,
                            catalogSettings = catalogSettings,
                        )
                        if (result is MytvRestoreResult.Restored) {
                            // Still on the main thread: the shell updates its Compose state here.
                            onRestored(result.disabledSourceIds)
                        }
                        failed = result !is MytvRestoreResult.Restored
                        status = when (result) {
                            MytvRestoreResult.NoFile -> context.getString(R.string.mytv_restore_no_file)
                            MytvRestoreResult.Invalid -> context.getString(R.string.mytv_restore_invalid)
                            is MytvRestoreResult.Restored -> context.getString(
                                R.string.mytv_restore_done,
                                result.sourceCount,
                            )
                        }
                        busy = false
                    }
                },
                enabled = !busy,
                style = MytvPillStyle.OUTLINE,
                modifier = Modifier.fillMaxWidth().testTag("mytv_restore_run"),
            )
            status?.let { message ->
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = message,
                    style = MytvType.caption.copy(
                        color = if (failed) MytvColors.Red else MytvColors.TextSecondary,
                    ),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag("mytv_backup_status"),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.mytv_backup_note),
                style = MytvType.caption.copy(fontSize = 11.sp),
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
