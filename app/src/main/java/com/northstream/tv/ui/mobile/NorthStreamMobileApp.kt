package com.northstream.tv.ui.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.northstream.tv.R
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.DemoPlaylist
import com.northstream.tv.data.local.MytvSourceStateStore
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.PlaybackSession
import com.northstream.tv.ui.browse.BrowseScreen
import com.northstream.tv.ui.library.ProfileViewModelHost
import com.northstream.tv.ui.library.ReleaseProfileViewModelStore
import com.northstream.tv.ui.library.workspaceKey
import com.northstream.tv.ui.mytv.MytvEditPortalScreen
import com.northstream.tv.ui.mytv.MytvRoot
import com.northstream.tv.ui.mytv.MytvSourcesScreen
import com.northstream.tv.ui.player.Media3PlayerScreen
import com.northstream.tv.ui.savePlaybackProgress
import kotlinx.coroutines.launch

private sealed interface MobileScreen {
    data object Sources : MobileScreen
    data class Browse(val source: PlaylistSource) : MobileScreen
    data class Library(val source: PlaylistSource) : MobileScreen
}

/**
 * Phone shell: the same state-based navigation and single-player overlay as the TV app, now with
 * the MYTVOnline+-shaped screens in [MytvSourcesScreen] (start and content sources) and
 * [MytvRoot] (the profile workspace). Profiles, favourites, positions, catalogs and playback are
 * the same stored objects the old phone workspace used; the M3U/demo browser and the TV shell are
 * unchanged.
 */
@Composable
fun NorthStreamMobileApp(
    container: AppContainer,
    /**
     * Open the only saved profile straight away. `true` only on a cold start (the activity was
     * created without saved state): a recreation, a return from the profile list or a profile that
     * was just deleted must still show the list.
     */
    autoOpenSingleProfile: Boolean = false,
) {
    val context = LocalContext.current
    val sourceStateStore = remember(context) { MytvSourceStateStore(context) }
    var sources by remember { mutableStateOf(container.sourceStore.load()) }
    var disabledSourceIds by remember { mutableStateOf(sourceStateStore.disabledIds()) }
    var screen by remember {
        mutableStateOf(initialScreen(sources, autoOpenSingleProfile, disabledSourceIds))
    }
    var playback by remember { mutableStateOf<PlaybackSession?>(null) }
    var playbackClosedToken by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf<String?>(null) }
    var editingSource by remember { mutableStateOf<PlaylistSource?>(null) }

    val contentRepository = remember(container) { container.contentRepository() }
    val connectionTester = remember(container) { container.connectionTester() }
    val continueWatchingStore = container.continueWatchingStore
    val scope = rememberCoroutineScope()

    fun closePlayback() {
        playback = null
        playbackClosedToken++
    }

    // The one deletion path: the same stores and the same cached catalogs as before.
    fun deleteSource(source: PlaylistSource) {
        container.favoritesStore.clear(source.id)
        continueWatchingStore.clear(source.id)
        scope.launch { container.catalogCache.clear(source) }
        disabledSourceIds = sourceStateStore.remove(source.id)
        sources = container.sourceStore.delete(source.id)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (val current = screen) {
            MobileScreen.Sources -> {
                // Same as the TV shell: the list means no profile is open.
                ReleaseProfileViewModelStore()
                MytvSourcesScreen(
                    sources = sources,
                    connectionTester = connectionTester,
                    disabledSourceIds = disabledSourceIds,
                    activeSourceId = null,
                    accountExpiresAtMillis = null,
                    lastFetchedAt = { target -> container.catalogCache.lastFetchedAt(target) },
                    updatingAll = false,
                    addedNote = note,
                    onDismissAddedNote = { note = null },
                    onOpenSource = { source ->
                        if (source.id !in disabledSourceIds) screen = screenFor(source)
                    },
                    onOpenDemo = { screen = MobileScreen.Browse(DemoPlaylist.source) },
                    onSaveSource = { source ->
                        sources = container.sourceStore.save(source)
                        note = context.getString(R.string.settings_profile_added, source.name)
                    },
                    onDeleteSource = { source -> deleteSource(source) },
                    onUpdateAll = {
                        scope.launch {
                            sources.forEach { target ->
                                runCatching { container.catalogCache.expire(target) }
                            }
                        }
                        note = context.getString(R.string.mytv_update_all_done)
                    },
                    onUpdateSource = { target ->
                        scope.launch { runCatching { container.catalogCache.expire(target) } }
                        note = context.getString(R.string.mytv_update_on_open, target.name)
                    },
                    onUpdateEpg = { note = context.getString(R.string.mytv_epg_fetch_on_open) },
                    onClearEpg = { note = context.getString(R.string.mytv_epg_nothing_to_clear) },
                    onToggleDisabled = { target ->
                        val disable = target.id !in disabledSourceIds
                        disabledSourceIds = sourceStateStore.setDisabled(target.id, disable)
                        note = context.getString(
                            if (disable) {
                                R.string.mytv_source_disabled_note
                            } else {
                                R.string.mytv_source_enabled_note
                            },
                            target.name,
                        )
                    },
                    onEditSource = { target -> editingSource = target },
                )
            }

            is MobileScreen.Browse -> BrowseScreen(
                source = current.source,
                repository = remember(container) { container.playlistRepository() },
                favoritesStore = container.favoritesStore,
                onBack = { screen = MobileScreen.Sources },
                onChannelClick = { channel ->
                    playback = PlaybackSession(
                        request = PlaybackRequests.live(current.source, channel),
                        sourceId = current.source.id,
                    )
                },
                onChannelPlay = { channel, channels ->
                    playback = PlaybackSession(
                        request = PlaybackRequests.live(current.source, channel),
                        sourceId = current.source.id,
                        liveSource = current.source,
                        liveChannels = channels,
                        liveIndex = channels.indexOfFirst { it.id == channel.id },
                    )
                },
            )

            // The same per-profile lifetime as the TV shell: a phone pays for the retained
            // catalogues just as much, and the stored copy makes the next visit local again.
            // Same as the TV shell: the workspace belongs to the profile and its connection.
            is MobileScreen.Library -> ProfileViewModelHost(current.source.workspaceKey()) {
                MytvRoot(
                    source = current.source,
                    repository = contentRepository,
                    container = container,
                    sources = sources,
                    onBack = { screen = MobileScreen.Sources },
                    onPlay = { session -> playback = session },
                    onOpenDemo = { screen = MobileScreen.Browse(DemoPlaylist.source) },
                    onProfileSaved = { stored ->
                        sources = container.sourceStore.save(stored)
                        // An edit keeps the profile's id and reopens the workspace on the new
                        // connection. A profile added in settings is new, so it is only stored:
                        // the viewer stays where they are and finds the card in the list.
                        if (stored.id == current.source.id) screen = MobileScreen.Library(stored)
                    },
                    onProfileDeleted = { screen = MobileScreen.Sources },
                    onDeleteSource = { target -> deleteSource(target) },
                    onSwitchProfile = { target ->
                        if (target.id !in disabledSourceIds) screen = screenFor(target)
                    },
                    onReloadSources = { sources = container.sourceStore.load() },
                    playbackClosedToken = playbackClosedToken,
                )
            }
        }

        editingSource?.let { target ->
            MytvEditPortalScreen(
                source = target,
                onSave = { updated ->
                    sources = container.sourceStore.save(updated)
                    editingSource = null
                    note = context.getString(R.string.mytv_profile_updated, updated.name)
                },
                onBack = { editingSource = null },
            )
        }

        playback?.let { session ->
            Media3PlayerScreen(
                request = session.request,
                resumePositionMs = continueWatchingStore.positionFor(
                    session.sourceId,
                    session.request.contentKey,
                ),
                onProgress = { positionMs, durationMs ->
                    savePlaybackProgress(
                        store = continueWatchingStore,
                        session = session,
                        positionMs = positionMs,
                        durationMs = durationMs,
                    )
                },
                onZap = if (session.canZap) {
                    { direction ->
                        val nextChannel = session.channelAfter(direction)
                        val source = session.liveSource
                        if (nextChannel != null && source != null) {
                            playback = session.copy(
                                request = PlaybackRequests.live(source, nextChannel),
                                liveIndex = session.liveChannels.indexOfFirst {
                                    it.id == nextChannel.id
                                },
                            )
                        }
                    }
                } else {
                    null
                },
                onBack = { closePlayback() },
                touchFirst = true,
                mytvStyle = true,
            )
        }
    }
}

/** The one routing rule: who opens the library and who opens the browser. */
private fun screenFor(source: PlaylistSource): MobileScreen =
    if (
        source.type == SourceType.XTREAM &&
        !source.url.startsWith(PlaylistDefaults.ASSET_SCHEME)
    ) {
        MobileScreen.Library(source)
    } else {
        MobileScreen.Browse(source)
    }

/**
 * The profile a cold start opens by itself: the only saved profile, and only when it is not
 * switched off in the sources menu. Null means the profile list is shown.
 */
internal fun autoOpenMytvProfile(
    sources: List<PlaylistSource>,
    autoOpenSingleProfile: Boolean,
    disabledSourceIds: Set<String>,
): PlaylistSource? {
    if (!autoOpenSingleProfile) return null
    val only = sources.singleOrNull() ?: return null
    return only.takeIf { it.id !in disabledSourceIds }
}

/**
 * Where the app starts: the only saved, enabled profile opens on a cold start, everything else
 * starts on the profile list. Decided once, when the shell is composed - never as a reaction to
 * the number of profiles - so that going back to the list can never be undone by the list itself.
 */
private fun initialScreen(
    sources: List<PlaylistSource>,
    autoOpenSingleProfile: Boolean,
    disabledSourceIds: Set<String>,
): MobileScreen {
    val only = autoOpenMytvProfile(sources, autoOpenSingleProfile, disabledSourceIds)
        ?: return MobileScreen.Sources
    return screenFor(only)
}
