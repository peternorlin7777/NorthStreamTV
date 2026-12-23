package com.northstream.tv.ui.mytv

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.GroupKey
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.m3u.M3uUrl
import com.northstream.tv.data.m3u.M3uUrlProblem
import com.northstream.tv.data.xtream.XtreamLoginDraft
import com.northstream.tv.data.xtream.XtreamLoginValidator
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.LibraryViewModel
import com.northstream.tv.ui.library.valueOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// --- Settings root -----------------------------------------------------------------------------

/**
 * Inställningar in the MYTVOnline+ look: four dark-grey cards with icon rows, and "Logga ut" last.
 * Every row leads to a real function the app already has - nothing is a dead end and nothing is
 * locked behind a premium plan.
 */
@Composable
fun MytvSettingsScreen(
    versionName: String,
    onBack: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenEpg: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenPlayback: () -> Unit,
    onOpenParental: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenPrefs: () -> Unit,
    onOpenHelp: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mobile_settings"),
    ) {
        MytvTopBar(
            title = stringResource(R.string.settings_title),
            onBack = onBack,
            backTestTag = "mytv_settings_back",
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "card1") {
                MytvCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        SettingsRow(
                            icon = MytvIcons.Globe,
                            label = stringResource(R.string.mytv_content_sources),
                            onClick = onOpenSources,
                            testTag = "mytv_settings_sources",
                        )
                        SettingsRow(
                            icon = MytvIcons.Folder,
                            label = stringResource(R.string.mytv_manage_groups),
                            onClick = onOpenGroups,
                            testTag = "mytv_settings_groups",
                        )
                        SettingsRow(
                            icon = MytvIcons.Info,
                            label = stringResource(R.string.mytv_epg_info),
                            onClick = onOpenEpg,
                            testTag = "mytv_settings_epg",
                        )
                        SettingsRow(
                            icon = MytvIcons.Delete,
                            label = stringResource(R.string.mytv_clear_history),
                            onClick = onClearHistory,
                            testTag = "mytv_settings_clear_history",
                        )
                        SettingsRow(
                            icon = MytvIcons.Globe,
                            label = stringResource(R.string.mytv_app_language),
                            value = stringResource(R.string.mytv_language_system),
                        )
                    }
                }
            }
            item(key = "card2") {
                MytvCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        SettingsRow(
                            icon = MytvIcons.Music,
                            label = stringResource(R.string.mytv_audio_subtitles),
                            onClick = onOpenAudio,
                            testTag = "mytv_settings_audio",
                        )
                        SettingsRow(
                            icon = MytvIcons.ScreenPlay,
                            label = stringResource(R.string.mytv_player_options),
                            onClick = onOpenPlayback,
                            testTag = "mytv_settings_playback",
                        )
                    }
                }
            }
            item(key = "card3") {
                MytvCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        SettingsRow(
                            icon = MytvIcons.People,
                            label = stringResource(R.string.mytv_parental_options),
                            onClick = onOpenParental,
                            testTag = "mytv_settings_parental",
                        )
                        SettingsRow(
                            icon = MytvIcons.Backup,
                            label = stringResource(R.string.mytv_backup_restore),
                            onClick = onOpenBackup,
                            testTag = "mytv_settings_backup",
                        )
                        SettingsRow(
                            icon = MytvIcons.Settings,
                            label = stringResource(R.string.mytv_user_prefs),
                            onClick = onOpenPrefs,
                            testTag = "mytv_settings_prefs",
                        )
                        SettingsRow(
                            icon = MytvIcons.Help,
                            label = stringResource(R.string.mytv_help_info),
                            onClick = onOpenHelp,
                            testTag = "mytv_settings_help",
                        )
                    }
                }
            }
            item(key = "logout") {
                MytvCard(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    SettingsRow(
                        icon = MytvIcons.Logout,
                        label = stringResource(R.string.mytv_logout),
                        onClick = onLogout,
                        tint = MytvColors.TextPrimary,
                        testTag = "mytv_logout",
                    )
                }
            }
            item(key = "version") {
                Text(
                    text = "${stringResource(R.string.app_name)} $versionName",
                    style = MytvType.caption,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    label: String,
    onClick: (() -> Unit)? = null,
    value: String? = null,
    tint: Color = MytvColors.TextMuted,
    testTag: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .then(if (onClick != null) Modifier.mytvFocus(RoundedCornerShape(8.dp)) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MytvType.body.copy(
                color = MytvColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            ),
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Text(text = value, style = MytvType.caption)
            Spacer(modifier = Modifier.width(4.dp))
        }
        if (onClick != null) {
            Icon(
                imageVector = MytvIcons.ChevronRight,
                contentDescription = null,
                tint = MytvColors.TextMuted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

// --- Användarpreferenser -----------------------------------------------------------------------

/**
 * Användarpreferenser: the continue-watching switch, the refresh interval and the cleanup
 * buttons. Everything here maps to a real setting that already exists in [CatalogSettings],
 * [com.northstream.tv.data.local.FavoritesStore] and
 * [com.northstream.tv.data.local.ContinueWatchingStore].
 */
@Composable
fun MytvUserPrefsScreen(
    favoritesCount: Int,
    continueCount: Int,
    showContinue: Boolean,
    onShowContinueChange: (Boolean) -> Unit,
    refreshIntervalHours: Int,
    onRefreshIntervalChange: (Int) -> Unit,
    catalogsLoading: Boolean,
    onClearFavorites: () -> Unit,
    onClearContinue: () -> Unit,
    onOpenDemo: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_user_prefs"),
    ) {
        MytvTopBar(
            title = stringResource(R.string.mytv_user_prefs),
            onBack = onBack,
            backTestTag = "mytv_prefs_back",
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MytvCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.mytv_continue_watching),
                        style = MytvType.cardTitle,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_continue_explanation),
                        style = MytvType.caption,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MytvPillButton(
                            label = stringResource(R.string.settings_on),
                            onClick = { onShowContinueChange(true) },
                            style = if (showContinue) MytvPillStyle.WHITE else MytvPillStyle.DARK,
                            modifier = Modifier.weight(1f).testTag("btn_show_continue_on"),
                        )
                        MytvPillButton(
                            label = stringResource(R.string.settings_off),
                            onClick = { onShowContinueChange(false) },
                            style = if (!showContinue) MytvPillStyle.WHITE else MytvPillStyle.DARK,
                            modifier = Modifier.weight(1f).testTag("btn_show_continue_off"),
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    MytvInfoRow(
                        label = stringResource(R.string.settings_saved_positions),
                        value = pluralStringResource(
                            R.plurals.settings_item_count,
                            continueCount,
                            continueCount,
                        ),
                    )
                    MytvPillButton(
                        label = stringResource(R.string.settings_clear_continue),
                        onClick = onClearContinue,
                        style = MytvPillStyle.OUTLINE,
                        modifier = Modifier.fillMaxWidth().testTag("btn_clear_continue"),
                    )
                }
            }

            MytvCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.settings_catalogs),
                        style = MytvType.cardTitle,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_catalogs_explanation),
                        style = MytvType.caption,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val stackIntervals = maxWidth < 360.dp || LocalDensity.current.fontScale >= 1.5f
                        if (stackIntervals) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CatalogSettings.OPTIONS.forEach { hours ->
                                    RefreshIntervalButton(
                                        hours = hours,
                                        selected = hours == refreshIntervalHours,
                                        enabled = !catalogsLoading,
                                        onClick = { onRefreshIntervalChange(hours) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CatalogSettings.OPTIONS.forEach { hours ->
                                    RefreshIntervalButton(
                                        hours = hours,
                                        selected = hours == refreshIntervalHours,
                                        enabled = !catalogsLoading,
                                        onClick = { onRefreshIntervalChange(hours) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    MytvInfoRow(
                        label = stringResource(R.string.interval_renews),
                        value = stringResource(
                            R.string.settings_interval_after,
                            intervalLabel(refreshIntervalHours).lowercase(),
                        ),
                    )
                }
            }

            MytvCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.settings_favorites),
                        style = MytvType.cardTitle,
                    )
                    MytvInfoRow(
                        label = stringResource(R.string.settings_saved_favorites),
                        value = pluralStringResource(
                            R.plurals.settings_item_count,
                            favoritesCount,
                            favoritesCount,
                        ),
                    )
                    MytvPillButton(
                        label = stringResource(R.string.settings_clear_favorites),
                        onClick = onClearFavorites,
                        style = MytvPillStyle.OUTLINE,
                        modifier = Modifier.fillMaxWidth().testTag("btn_clear_favorites"),
                    )
                }
            }

            MytvCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.settings_test),
                        style = MytvType.cardTitle,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_demo_explanation),
                        style = MytvType.caption,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    MytvPillButton(
                        label = stringResource(R.string.settings_open_demo),
                        onClick = onOpenDemo,
                        style = MytvPillStyle.DARK,
                        modifier = Modifier.fillMaxWidth().testTag("btn_open_demo"),
                    )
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

// --- Hantera grupper ---------------------------------------------------------------------------

/** Hantera grupper: star or unstar any category so it sorts first in the catalog and Favorites. */
@Composable
fun MytvGroupsScreen(
    liveGroups: List<String>,
    movieGroups: List<String>,
    seriesGroups: List<String>,
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sections = listOf(
        Triple(GroupScope.LIVE, R.string.group_scope_live, liveGroups),
        Triple(GroupScope.MOVIES, R.string.group_scope_movies, movieGroups),
        Triple(GroupScope.SERIES, R.string.group_scope_series, seriesGroups),
    )
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_groups"),
    ) {
        MytvTopBar(
            title = stringResource(R.string.mytv_manage_groups),
            onBack = onBack,
            backTestTag = "mytv_groups_back",
        )
        if (sections.all { it.third.isEmpty() }) {
            MytvEmpty(
                message = stringResource(R.string.mytv_groups_empty),
                modifier = Modifier.weight(1f),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                sections.forEach { (scope, titleRes, groups) ->
                    if (groups.isNotEmpty()) {
                        item(key = "header_${scope.id}") {
                            Text(
                                text = stringResource(titleRes).uppercase(),
                                style = MytvType.caption.copy(
                                    letterSpacing = 1.2.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
                            )
                        }
                        groups.forEach { name ->
                            val key = GroupKey.of(scope, name)?.key
                            val favorite = key != null && favorites.contains(key)
                            item(key = "${scope.id}_$name") {
                                MytvCategoryRow(
                                    title = name,
                                    favorite = favorite,
                                    trailingChevron = false,
                                    onClick = { if (key != null) onToggleFavorite(key) },
                                    onToggleFavorite = if (key != null) {
                                        { onToggleFavorite(key) }
                                    } else {
                                        null
                                    },
                                    starTestTag = "mytv_groups_star_${scope.id}_$name",
                                    testTag = "mytv_groups_row_${scope.id}_$name",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- EPG-information ---------------------------------------------------------------------------

/** EPG-information: what the guide has, whether it is free, and a manual refresh. */
@Composable
fun MytvEpgInfoScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(viewModel) { viewModel.loadGuide() }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_epg_info"),
    ) {
        MytvTopBar(
            title = stringResource(R.string.mytv_epg_info),
            onBack = onBack,
            backTestTag = "mytv_epg_back",
        )
        com.northstream.tv.ui.library.GuideSection(viewModel) { live, guide, _, epg ->
            val channels = live.valueOrNull()?.items.orEmpty()
            val guideReady = (guide as? Loadable.Ready)?.value as? GuideResult.Ready
            val status = when (val current = guide) {
                null, Loadable.Loading -> stringResource(R.string.mytv_epg_loading)
                is Loadable.Failed -> current.message.text()
                is Loadable.Ready -> when (val result = current.value) {
                    is GuideResult.Ready -> stringResource(R.string.mytv_epg_ready, result.channels.size)
                    is GuideResult.Empty -> result.message.text()
                    is GuideResult.Failed -> result.message.text()
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MytvCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        MytvInfoRow(stringResource(R.string.mytv_epg_source), stringResource(R.string.mytv_epg_source_provider))
                        MytvInfoRow(stringResource(R.string.mytv_epg_status), status)
                        MytvInfoRow(
                            stringResource(R.string.mytv_epg_channels),
                            channels.size.toString(),
                        )
                        if (guideReady != null) {
                            MytvInfoRow(
                                stringResource(R.string.mytv_epg_window),
                                "${formatGuideDay(guideReady.windowStartMillis)} – ${formatGuideDay(guideReady.windowEndMillis)}",
                            )
                        }
                        MytvInfoRow(
                            stringResource(R.string.mytv_epg_cost),
                            stringResource(R.string.mytv_free),
                        )
                    }
                }
                MytvPillButton(
                    label = stringResource(R.string.mytv_update_epg),
                    onClick = viewModel::refreshGuide,
                    style = MytvPillStyle.WHITE,
                    modifier = Modifier.fillMaxWidth().testTag("mytv_epg_refresh"),
                )
                epg?.let { state ->
                    val channel = viewModel.guideChannel.value
                    if (channel != null) {
                        Text(
                            text = stringResource(
                                R.string.mytv_epg_selected,
                                channel.name,
                                when (state) {
                                    Loadable.Loading -> stringResource(R.string.mytv_epg_loading)
                                    is Loadable.Failed -> state.message.text()
                                    is Loadable.Ready -> state.value.entries.size.toString()
                                },
                            ),
                            style = MytvType.caption,
                        )
                    }
                }
            }
        }
    }
}

private fun formatGuideDay(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))

// --- Simple information pages ------------------------------------------------------------------

@Composable
fun MytvSimpleInfoScreen(
    @StringRes titleRes: Int,
    lines: List<String>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
    ) {
        MytvTopBar(
            title = stringResource(titleRes),
            onBack = onBack,
            backTestTag = "mytv_info_back",
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            lines.forEach { line ->
                Text(
                    text = line,
                    style = MytvType.body.copy(color = MytvColors.TextSecondary, lineHeight = 22.sp),
                )
            }
        }
    }
}

// --- Redigera portal ---------------------------------------------------------------------------

/**
 * "Redigera portal" (anteckningarna punkt 13): thin-bordered fields for portal nickname, URL with
 * an eye, the blue "Krävs inloggning?" switch, username, password, guide time offset, the ID in
 * grey, "Avancerade alternativ" and the two buttons "Uppdatera" and "Avsluta".
 *
 * Saving uses the same validator as the login form ([XtreamLoginValidator]) and stores through
 * the shell's existing `SourceStore` path, so passwords stay encrypted. The guide time offset is
 * shown as "Inget" (the provider's own times are used) because the app has no offset setting.
 */
@Composable
fun MytvEditPortalScreen(
    source: PlaylistSource,
    onSave: (PlaylistSource) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isXtream = source.type == SourceType.XTREAM
    BackHandler { onBack() }
    var name by remember(source.id) { mutableStateOf(source.name) }
    var url by remember(source.id) { mutableStateOf(source.url) }
    var username by remember(source.id) { mutableStateOf(source.username.orEmpty()) }
    var password by remember(source.id) { mutableStateOf(source.password.orEmpty()) }
    var showPassword by remember(source.id) { mutableStateOf(false) }
    var showUrl by remember(source.id) { mutableStateOf(true) }
    var requiresLogin by remember(source.id) {
        mutableStateOf(isXtream && (!source.username.isNullOrBlank() || !source.password.isNullOrBlank()))
    }
    var advanced by remember(source.id) { mutableStateOf(false) }
    var errors by remember(source.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    val nameRequired = stringResource(R.string.mytv_error_name_required)
    val urlRequired = stringResource(R.string.error_url_required)
    val urlInvalid = stringResource(R.string.error_url_invalid)
    val loginRequired = stringResource(R.string.mytv_error_login_required)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_edit_portal"),
    ) {
        MytvTopBar(
            title = stringResource(R.string.mytv_edit_portal),
            onBack = onBack,
            backTestTag = "mytv_edit_back",
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MytvLabeledField(
                label = stringResource(R.string.mytv_portal_nickname),
                value = name,
                onValueChange = {
                    name = it
                    errors = errors - "name"
                },
                fieldTestTag = "field_edit_name",
            )
            errors["name"]?.let { FieldError(it) }

            MytvLabeledField(
                label = stringResource(R.string.mytv_portal_url),
                value = url,
                onValueChange = {
                    url = it
                    errors = errors - "url"
                },
                keyboardType = KeyboardType.Uri,
                masked = !showUrl,
                showMask = true,
                fieldTestTag = "field_edit_url",
                trailingIcon = {
                    MytvIconButton(
                        icon = if (showUrl) MytvIcons.Eye else MytvIcons.EyeOff,
                        description = stringResource(R.string.mytv_show_url),
                        onClick = { showUrl = !showUrl },
                        iconSize = 18.dp,
                        tint = MytvColors.TextMuted,
                        modifier = Modifier.testTag("btn_toggle_edit_url"),
                    )
                },
            )
            errors["url"]?.let { FieldError(it) }

            if (isXtream) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.mytv_login_required),
                        style = MytvType.body.copy(color = MytvColors.TextPrimary, fontSize = 14.sp),
                        modifier = Modifier.weight(1f),
                    )
                    MytvSwitch(
                        checked = requiresLogin,
                        onCheckedChange = {
                            requiresLogin = it
                            errors = errors - "login"
                        },
                        modifier = Modifier.testTag("mytv_edit_login_switch"),
                        description = stringResource(R.string.mytv_login_required),
                    )
                }
                if (requiresLogin) {
                    MytvLabeledField(
                        label = stringResource(R.string.mytv_username),
                        value = username,
                        onValueChange = {
                            username = it
                            errors = errors - "login"
                        },
                        fieldTestTag = "field_edit_username",
                    )
                    MytvLabeledField(
                        label = stringResource(R.string.mytv_password),
                        value = password,
                        onValueChange = {
                            password = it
                            errors = errors - "login"
                        },
                        masked = true,
                        showMask = !showPassword,
                        keyboardType = KeyboardType.Password,
                        fieldTestTag = "field_edit_password",
                        trailingIcon = {
                            MytvIconButton(
                                icon = if (showPassword) MytvIcons.Eye else MytvIcons.EyeOff,
                                description = stringResource(R.string.mytv_show_password),
                                onClick = { showPassword = !showPassword },
                                iconSize = 18.dp,
                                tint = MytvColors.TextMuted,
                                modifier = Modifier.testTag("btn_toggle_edit_password"),
                            )
                        },
                    )
                    errors["login"]?.let { FieldError(it) }
                }
            }

            MytvLabeledField(
                label = stringResource(R.string.mytv_guide_offset),
                value = stringResource(R.string.mytv_guide_offset_none),
                onValueChange = {},
                readOnly = true,
                fieldTestTag = "field_edit_guide_offset",
            )
            MytvLabeledField(
                label = stringResource(R.string.mytv_portal_id),
                value = source.id,
                onValueChange = {},
                readOnly = true,
                fieldTestTag = "field_edit_id",
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .mytvFocus(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { advanced = !advanced }
                    .padding(vertical = 10.dp)
                    .testTag("mytv_edit_advanced"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.mytv_advanced_options),
                    style = MytvType.body.copy(
                        color = MytvColors.TextPrimary,
                        fontWeight = FontWeight.Medium,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (advanced) MytvIcons.ChevronDown else MytvIcons.ChevronRight,
                    contentDescription = null,
                    tint = MytvColors.TextMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (advanced) {
                MytvCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        MytvInfoRow(
                            label = stringResource(R.string.mytv_portal_type),
                            value = if (isXtream) "XCAPI" else "M3U",
                        )
                        MytvInfoRow(
                            label = stringResource(R.string.mytv_output_formats),
                            value = source.outputFormats.joinToString(", ")
                                .ifBlank { stringResource(R.string.settings_format_provider) },
                        )
                        MytvInfoRow(
                            label = stringResource(R.string.mytv_guide_offset),
                            value = stringResource(R.string.mytv_guide_offset_explanation),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            val stackButtons = maxWidth < 360.dp || LocalDensity.current.fontScale >= 1.5f
            val closeButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                MytvPillButton(
                    label = stringResource(R.string.mytv_close),
                    onClick = onBack,
                    style = MytvPillStyle.DARK,
                    modifier = buttonModifier.testTag("mytv_edit_close"),
                )
            }
            val saveButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                MytvPillButton(
                    label = stringResource(R.string.mytv_update),
                    onClick = {
                        val nextErrors = mutableMapOf<String, String>()
                        if (name.trim().isEmpty()) nextErrors["name"] = nameRequired
                        if (url.trim().isEmpty()) nextErrors["url"] = urlRequired
                        if (isXtream) {
                            if (requiresLogin) {
                                if (username.trim().isEmpty() || password.isEmpty()) {
                                    nextErrors["login"] = loginRequired
                                }
                            }
                        } else if (M3uUrl.problem(url) != null) {
                            nextErrors["url"] = if (M3uUrl.problem(url) == M3uUrlProblem.BLANK) {
                                urlRequired
                            } else {
                                urlInvalid
                            }
                        }
                        errors = nextErrors
                        if (nextErrors.isNotEmpty()) return@MytvPillButton

                        val updated = if (isXtream) {
                            if (requiresLogin) {
                                val draft = XtreamLoginDraft(
                                    name = name,
                                    server = url,
                                    username = username,
                                    password = password,
                                )
                                val validation = XtreamLoginValidator.validate(draft)
                                if (!validation.isValid) {
                                    errors = mapOf("login" to loginRequired)
                                    return@MytvPillButton
                                }
                                val created = XtreamLoginValidator.toSource(
                                    draft = draft,
                                    id = source.id,
                                    outputFormats = source.outputFormats,
                                )
                                if (created == null) {
                                    errors = mapOf("login" to loginRequired)
                                    return@MytvPillButton
                                }
                                created
                            } else {
                                // "Krävs inloggning?" off: keep the stored credentials untouched.
                                source.copy(name = name.trim(), url = url.trim())
                            }
                        } else {
                            source.copy(
                                name = name.trim(),
                                url = M3uUrl.normalize(url),
                            )
                        }
                        onSave(updated)
                    },
                    style = MytvPillStyle.WHITE,
                    modifier = buttonModifier.testTag("mytv_edit_save"),
                )
            }
            if (stackButtons) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    closeButton(Modifier.fillMaxWidth())
                    saveButton(Modifier.fillMaxWidth())
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    closeButton(Modifier.weight(1f))
                    saveButton(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun RefreshIntervalButton(
    hours: Int,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MytvPillButton(
        label = intervalLabel(hours),
        onClick = onClick,
        enabled = enabled,
        style = if (selected) MytvPillStyle.WHITE else MytvPillStyle.DARK,
        modifier = modifier.testTag("btn_refresh_interval_$hours"),
    )
}

@Composable
private fun FieldError(message: String) {
    Text(
        text = message,
        style = MytvType.caption.copy(color = MytvColors.Red),
        modifier = Modifier.padding(top = 2.dp),
    )
}
