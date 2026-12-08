package com.northstream.tv.ui.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.data.DemoPlaylist
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.m3u.M3uUrl
import com.northstream.tv.data.m3u.M3uUrlProblem
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.ui.DeviceForm
import com.northstream.tv.ui.components.AppBackdrop
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.SectionLabel
import com.northstream.tv.ui.components.StatusBadge
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.deviceForm
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Danger
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.Type
import java.util.UUID
import kotlinx.coroutines.launch

private enum class SourceDialog { M3U, XTREAM }

/**
 * Start screen: saved profiles, demo content and the two add-source forms.
 *
 * This is the first thing a viewer sees, so it is laid out like a welcome screen rather than a form:
 * a large wordmark and one line about what the app is, the three ways in (Xtream first, because it
 * is the account most people have), and the saved profiles as cards. A receiver has a wide screen,
 * so the profiles sit beside the welcome copy instead of below it; a phone stacks the two.
 */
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
    // The profile a "Ta bort" press is asking about. The row never deletes anything itself: the
    // dialog further down is the only place the deletion is confirmed, so one mistaken remote
    // press cannot take the profile and everything saved with it.
    var deleteTarget by remember { mutableStateOf<PlaylistSource?>(null) }
    val m3uFocus = remember { FocusRequester() }
    val xtreamFocus = remember { FocusRequester() }
    val demoFocus = remember { FocusRequester() }
    // One requester per saved profile, in list order: one for the card and one for its delete
    // control. They are built for the list that is on screen right now, so an empty list has no
    // requesters at all and the chain below points at nothing instead of at a missing node.
    val rowFocus = remember(sources) { sources.map { FocusRequester() } }
    val rowDeleteFocus = remember(sources) { sources.map { FocusRequester() } }
    // The two-column list is lazy, so a row that is scrolled out of view is not composed and its
    // requester would not be attached. Only rows that are really in the tree are used as targets.
    val profileListState = rememberLazyListState()
    val visibleRows by remember {
        derivedStateOf { profileListState.layoutInfo.visibleItemsInfo.map { it.index }.toSet() }
    }
    val scope = rememberCoroutineScope()

    fun requestDelete(source: PlaylistSource) {
        deleteTarget = source
    }

    fun cancelDelete() {
        val source = deleteTarget ?: return
        deleteTarget = null
        // Back to the control that asked, so the remote does not start over at the top of the
        // screen when the answer is "not this one".
        val index = sources.indexOfFirst { it.id == source.id }
        if (index >= 0) scope.launch { rowDeleteFocus[index].requestFocusWhenReady() }
    }

    fun confirmDelete() {
        // Read and clear before deleting: the dialog is gone before anything happens, so a second
        // OK press (or a doubled key event) cannot run the deletion twice.
        val source = deleteTarget ?: return
        deleteTarget = null
        // Another pane may have removed the profile while the dialog was open.
        if (sources.none { it.id == source.id }) return
        onDeleteSource(source)
    }

    // A profile that disappears while the dialog is open must not leave the dialog behind.
    LaunchedEffect(sources) {
        val target = deleteTarget
        if (target != null && sources.none { it.id == target.id }) deleteTarget = null
    }

    LaunchedEffect(Unit) {
        if (!m3uFocus.requestFocusWhenReady()) {
            xtreamFocus.requestFocusWhenReady()
        }
    }

    // Which of the two products this window belongs to: a receiver keeps the two-column start
    // screen, a touch window follows the same window classes as the rest of the phone UI. Asked
    // from the platform (ui mode and the leanback/television features — see [deviceForm]), never
    // guessed from a screen size or a density.
    val context = LocalContext.current
    val television = remember(context) { context.deviceForm() == DeviceForm.TELEVISION }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Read once here: further down the composition is nested in Row/Column scopes, where the
        // implicit `maxWidth` of this scope would be ambiguous.
        val windowWidth = maxWidth
        // The window, not the device: a rotation, a split-screen pane or a resized desktop window
        // is just a new size, and the arrangement follows it without restarting anything.
        val layout = remember(television, windowWidth) {
            sourcesLayoutFor(television = television, widthDp = windowWidth.value)
        }

        AppBackdrop()

        when (layout) {
            SourcesLayout.TWO_COLUMN -> Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = Space.xxxl, vertical = Space.xxxl),
            ) {
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    // The welcome column scrolls instead of losing content. Its FlowRow clips the
                    // items that do not fit its height, so a short window used to drop "Open demo
                    // channels" from the composition entirely — not just from the visible area.
                    // Scrolling gives the FlowRow unbounded height, so every action stays in the
                    // tree and a focused one is scrolled into view. The trust note stays outside,
                    // pinned to the bottom, where the old weight spacer ended.
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Welcome(
                            xtreamFocus = xtreamFocus,
                            m3uFocus = m3uFocus,
                            demoFocus = demoFocus,
                            firstProfileFocus = rowFocus.firstOrNull()?.takeIf { 0 in visibleRows },
                            compact = false,
                            onXtream = { dialog = SourceDialog.XTREAM },
                            onM3u = { dialog = SourceDialog.M3U },
                            onDemo = onOpenDemo,
                        )
                    }
                    TrustNote()
                }
                Spacer(modifier = Modifier.width(Space.xxl))
                // 40 % of the window, floored at 320 dp: the profile cards stay readable and the
                // welcome column keeps room for its wordmark and its actions instead of being
                // squeezed to a sliver on a narrow window. See [profileColumnWidthDp].
                Column(
                    modifier = Modifier
                        .width(profileColumnWidthDp(windowWidth.value).dp)
                        .fillMaxHeight(),
                ) {
                    ProfileList(
                        sources = sources,
                        onOpenSource = onOpenSource,
                        onRequestDelete = ::requestDelete,
                        modifier = Modifier.fillMaxHeight(),
                        tileFocus = rowFocus,
                        deleteFocus = rowDeleteFocus,
                        welcomeFocus = demoFocus,
                        visibleRows = visibleRows,
                        state = profileListState,
                    )
                }
            }

            SourcesLayout.ONE_COLUMN -> Column(
                // One scroll for the whole page. The welcome copy and the profiles are two parts of
                // the same screen here, so neither can push the other out of the window — which is
                // what used to clip the profile row on a short window. The list is drawn as plain
                // rows because a second scroll surface inside this one would fight it for the
                // D-pad.
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = Space.lg)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = Space.lg),
            ) {
                Welcome(
                    xtreamFocus = xtreamFocus,
                    m3uFocus = m3uFocus,
                    demoFocus = demoFocus,
                    // Every row is in the tree here (the page scrolls, the list does not), so the
                    // demo can point straight at the first card.
                    firstProfileFocus = rowFocus.firstOrNull(),
                    compact = true,
                    onXtream = { dialog = SourceDialog.XTREAM },
                    onM3u = { dialog = SourceDialog.M3U },
                    onDemo = onOpenDemo,
                )
                Spacer(modifier = Modifier.height(Space.xl))
                ProfileList(
                    sources = sources,
                    onOpenSource = onOpenSource,
                    onRequestDelete = ::requestDelete,
                    modifier = Modifier.fillMaxWidth(),
                    scrollable = false,
                    tileFocus = rowFocus,
                    deleteFocus = rowDeleteFocus,
                    welcomeFocus = demoFocus,
                )
                // The last card must clear the navigation bar / gesture area of the window.
                Spacer(modifier = Modifier.height(Space.xl))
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

    deleteTarget?.let { target ->
        ConfirmDeleteDialog(
            source = target,
            onCancel = ::cancelDelete,
            onConfirm = ::confirmDelete,
        )
    }
}

/** Wordmark, one line of copy and the ways into the app. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Welcome(
    xtreamFocus: FocusRequester,
    m3uFocus: FocusRequester,
    demoFocus: FocusRequester,
    /** The first saved profile, or `null` when there is none to go down to. */
    firstProfileFocus: FocusRequester?,
    compact: Boolean,
    onXtream: () -> Unit,
    onM3u: () -> Unit,
    onDemo: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
        Text(
            text = stringResource(R.string.app_name),
            style = if (compact) Type.title else Type.display,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.sources_subtitle),
            style = Type.body,
        )

        Spacer(modifier = Modifier.height(Space.sm))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Space.md),
            verticalArrangement = Arrangement.spacedBy(Space.sm),
        ) {
            TvButton(
                label = stringResource(R.string.sources_add_xtream),
                onClick = onXtream,
                variant = ButtonVariant.PRIMARY,
                modifier = Modifier
                    .focusRequester(xtreamFocus)
                    // The three ways in are an explicit chain. Compose's own search does not find the
                    // action below or above inside the scrolling column (phase 9.7c), so the order
                    // is spelled out here the same way the sign-in dialog does it.
                    .focusProperties { down = m3uFocus }
                    .testTag("btn_add_xtream"),
            )
            TvButton(
                label = stringResource(R.string.sources_add_m3u),
                onClick = onM3u,
                variant = ButtonVariant.GHOST,
                modifier = Modifier
                    .focusRequester(m3uFocus)
                    .focusProperties {
                        up = xtreamFocus
                        down = demoFocus
                    }
                    .testTag("btn_add_m3u"),
            )
            TvButton(
                label = stringResource(R.string.sources_open_demo),
                onClick = onDemo,
                variant = ButtonVariant.GHOST,
                modifier = Modifier
                    .focusRequester(demoFocus)
                    .focusProperties {
                        up = m3uFocus
                        // Down continues into the saved profiles; with none, Compose's default
                        // search applies and there is nothing to point at.
                        down = firstProfileFocus ?: FocusRequester.Default
                    }
                    .testTag("btn_demo"),
            )
        }
    }
}

/** Saved profiles: the cards a viewer actually presses, so they get the weight. */
@Composable
private fun ProfileList(
    sources: List<PlaylistSource>,
    onOpenSource: (PlaylistSource) -> Unit,
    /** Asks for a confirmation; the deletion itself happens in `SourcesScreen`. */
    onRequestDelete: (PlaylistSource) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Whether the list owns its scroll. The two-column layout gives it a bounded height and lets it
     * scroll itself; the one-column layout scrolls the whole page, so there it renders plain rows
     * — a list inside that scroll would be a second, nested scroll surface.
     */
    scrollable: Boolean = true,
    /** Focus requesters per row, in [sources] order (built by `SourcesScreen`). */
    tileFocus: List<FocusRequester>,
    deleteFocus: List<FocusRequester>,
    /** The demo action: what UP from the first row goes back to. */
    welcomeFocus: FocusRequester,
    /** Rows a lazy list has composed right now; `null` when every row is in the tree. */
    visibleRows: Set<Int>? = null,
    /** The state of the lazy list, so the caller can tell which rows it has composed. */
    state: LazyListState? = null,
) {
    Column(modifier = modifier) {
        SectionLabel(
            text = stringResource(R.string.sources_your_profiles),
            detail = if (sources.isEmpty()) null else sources.size.toString(),
        )
        Spacer(modifier = Modifier.height(Space.md))
        Text(
            text = stringResource(R.string.sources_storage_note, sources.size),
            style = Type.caption,
        )
        Spacer(modifier = Modifier.height(Space.md))

        if (sources.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.md))
                    .background(Color(0x0FFFFFFF))
                    .padding(Space.lg),
            ) {
                Text(
                    text = stringResource(R.string.sources_empty),
                    style = Type.body,
                )
            }
            return@Column
        }

        if (scrollable) {
            val listState = state ?: rememberLazyListState()
            LazyColumn(
                modifier = Modifier.weight(1f),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                itemsIndexed(sources, key = { _, source -> source.id }) { index, source ->
                    SourceRow(
                        source = source,
                        onOpen = { onOpenSource(source) },
                        onDelete = { onRequestDelete(source) },
                        tileFocus = tileFocus[index],
                        deleteFocus = deleteFocus[index],
                        upTarget = upTargetFor(index, visibleRows, tileFocus, welcomeFocus),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                sources.forEachIndexed { index, source ->
                    SourceRow(
                        source = source,
                        onOpen = { onOpenSource(source) },
                        onDelete = { onRequestDelete(source) },
                        tileFocus = tileFocus[index],
                        deleteFocus = deleteFocus[index],
                        // Plain rows: every row is composed, so the chain is complete.
                        upTarget = upTargetFor(index, null, tileFocus, welcomeFocus),
                    )
                }
            }
        }
    }
}

/**
 * What UP from row [index] goes back to: the demo action for the first row, the row above otherwise.
 *
 * `null` leaves the move to Compose. A lazy list only composes the rows that are on screen, and a
 * [FocusRequester] that was never attached throws when it is used as a destination, so the row above
 * is only wired when it is really in the tree ([visibleRows]).
 */
private fun upTargetFor(
    index: Int,
    visibleRows: Set<Int>?,
    tileFocus: List<FocusRequester>,
    welcomeFocus: FocusRequester,
): FocusRequester? = when {
    index == 0 -> welcomeFocus
    visibleRows == null || index - 1 in visibleRows -> tileFocus[index - 1]
    else -> null
}

@Composable
private fun SourceRow(
    source: PlaylistSource,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    tileFocus: FocusRequester,
    deleteFocus: FocusRequester,
    /** The card above this row, or the demo action for the first row. */
    upTarget: FocusRequester?,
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
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        FocusableTile(
            onClick = onOpen,
            modifier = Modifier
                .weight(1f)
                .focusRequester(tileFocus)
                .focusProperties { upTarget?.let { up = it } }
                .testTag("source_${source.id}"),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(text = typeLabel)
                Spacer(modifier = Modifier.width(Space.sm))
                if (isDemo) StatusBadge(text = demoLabel, color = Accent)
            }
            Spacer(modifier = Modifier.height(Space.sm))
            Text(
                text = source.name,
                style = Type.section,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(Space.xxs))
            Text(
                text = buildString {
                    source.username?.takeIf { it.isNotBlank() }?.let { append(it).append(" · ") }
                    append(source.url)
                },
                style = Type.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TvButton(
            label = stringResource(R.string.sources_delete),
            onClick = onDelete,
            variant = ButtonVariant.GHOST,
            modifier = Modifier
                .focusRequester(deleteFocus)
                // Up from the control beside the card goes back to that card. Left/right stay
                // natural, so the row still reads the way it is drawn.
                .focusProperties { up = tileFocus }
                .testTag("btn_delete_${source.id}"),
        )
    }
}

/** The one line that answers "is my password safe?" without a modal. */
@Composable
private fun TrustNote() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(Accent),
        )
        Spacer(modifier = Modifier.width(Space.sm))
        Text(
            text = stringResource(R.string.settings_security),
            style = Type.caption,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * M3U import stays available as a secondary option; Xtream is the primary flow.
 *
 * `internal` so settings can open the same form: one URL rule, one normalisation, one save, whether
 * the profile is added at the start or while another profile is open.
 */
@Composable
internal fun M3uSourceDialog(
    onDismiss: () -> Unit,
    onSave: (PlaylistSource) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val urlRequired = stringResource(R.string.error_url_required)
    val urlInvalid = stringResource(R.string.error_url_invalid)
    val defaultName = stringResource(R.string.m3u_name_default)
    val urlFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        urlFocus.requestFocusWhenReady()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        DialogCard(maxWidth = 640) {
            Text(
                text = stringResource(R.string.m3u_dialog_title),
                style = Type.headline,
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.md),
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
                    Text(text = message, style = Type.caption.copy(color = Danger))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.md, Alignment.End),
            ) {
                TvButton(
                    label = stringResource(R.string.cancel),
                    onClick = onDismiss,
                    variant = ButtonVariant.GHOST,
                    modifier = Modifier.testTag("btn_cancel"),
                )
                TvButton(
                    label = stringResource(R.string.save),
                    onClick = {
                        // The same rule the repository applies before it fetches: a blank field and
                        // an address that cannot be fetched are told apart, so the viewer knows
                        // whether to type something or to fix what is there.
                        val problem = M3uUrl.problem(url)
                        if (problem != null) {
                            error = if (problem == M3uUrlProblem.BLANK) urlRequired else urlInvalid
                            return@TvButton
                        }
                        onSave(
                            PlaylistSource(
                                id = UUID.randomUUID().toString(),
                                name = name.trim().ifBlank { defaultName },
                                type = SourceType.M3U,
                                url = M3uUrl.normalize(url),
                            ),
                        )
                    },
                    variant = ButtonVariant.PRIMARY,
                    modifier = Modifier.testTag("btn_save"),
                )
            }
        }
    }
}

/**
 * The dialog surface shared by both add-source forms: a glass card on a dimmed backdrop, with the
 * actions pinned to the bottom so they are always on screen (a TV dialog must never hide its only
 * button below a scroll fold).
 */
@Composable
private fun DialogCard(
    maxWidth: Int,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(Radius.lg)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC902050A)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = maxWidth.dp)
                .fillMaxHeight(0.9f)
                .clip(shape)
                .background(Glass)
                .background(Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color.Transparent)))
                .border(1.dp, GlassEdge, shape)
                .padding(Space.xl),
            verticalArrangement = Arrangement.spacedBy(Space.md),
            content = content,
        )
    }
}

/**
 * Asks before a saved profile is removed.
 *
 * Deleting a profile also takes its favorites, its watch history and its cached catalogs with it, so
 * the dialog names the profile and spells that out. "Avbryt" holds the initial focus and BACK
 * cancels too: the safe way out is the nearest one for a remote.
 */
@Composable
private fun ConfirmDeleteDialog(
    source: PlaylistSource,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancelFocus.requestFocusWhenReady() }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val shape = RoundedCornerShape(Radius.lg)
        Column(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .widthIn(max = 560.dp)
                .clip(shape)
                .background(Glass)
                .border(1.dp, GlassEdge, shape)
                .padding(Space.xl),
            verticalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            Text(
                text = stringResource(R.string.sources_delete_title),
                style = Type.headline,
            )
            Text(
                text = stringResource(R.string.sources_delete_body, source.name),
                style = Type.body,
            )
            Spacer(modifier = Modifier.height(Space.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.md, Alignment.End),
            ) {
                TvButton(
                    label = stringResource(R.string.cancel),
                    onClick = onCancel,
                    variant = ButtonVariant.GHOST,
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .testTag("btn_cancel_delete"),
                )
                TvButton(
                    label = stringResource(R.string.delete),
                    onClick = onConfirm,
                    variant = ButtonVariant.PRIMARY,
                    modifier = Modifier.testTag("btn_confirm_delete"),
                )
            }
        }
    }
}
