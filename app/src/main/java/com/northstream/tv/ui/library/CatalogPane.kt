package com.northstream.tv.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.local.GroupKey
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.components.GroupSavePill
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.MetaChipRow
import com.northstream.tv.ui.components.PageHeader
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.isLargeText
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.Background
import com.northstream.tv.ui.theme.CardRatio
import com.northstream.tv.ui.theme.CardSize
import com.northstream.tv.ui.theme.Motion
import com.northstream.tv.ui.theme.PanelEdge
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Rating
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceRaised
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.TextSecondary
import com.northstream.tv.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Receiver-style catalog: the provider's groups in a plain text column, the focused title in a
 * backdrop hero and the group's posters on one horizontal rail underneath.
 *
 * The rail on the far left identifies the section, this column picks the group and the right side
 * is content only — the same three-step layout a set-top box uses. Searching, ordering, the
 * favourites filter and the manual download keep their old behaviour but live as compact controls
 * above the group list, so the artwork area stays free of toolbars.
 *
 * Filtering happens locally so typing and category changes are instant and work the same on a
 * touch screen and with a D-pad. Only visible posters are composed, and the filter result is
 * memoised so a large movie catalog is never re-filtered by focus moves or image loads.
 *
 * The filter state is controlled by [LibraryScreen] and [focusRestore] re-selects the poster the
 * user came from, which is what makes a trip to a detail pane or the player lossless.
 */
@Composable
fun <T> CatalogPane(
    title: String,
    state: Loadable<CatalogData<T>>,
    emptyMessage: String,
    favoriteScope: String,
    groupScope: GroupScope,
    favorites: FavoriteKeys,
    onToggleFavorite: (String) -> Unit,
    onRetry: () -> Unit,
    itemKey: (T) -> String,
    itemTitle: (T) -> String,
    itemSubtitle: (T) -> String?,
    itemImage: (T) -> String?,
    itemGroup: (T) -> String,
    onItemClick: (T) -> Unit,
    uiState: CatalogUiState,
    onUiStateChange: (CatalogUiState) -> Unit,
    modifier: Modifier = Modifier,
    itemRating: (T) -> String? = { null },
    itemPlot: (T) -> String? = { null },
    itemMeta: (@Composable (T) -> List<String?>) ? = null,
    emptyHint: String? = null,
    searchHint: String? = null,
    testTagPrefix: String = "catalog",
    focusRestore: FocusRestoreRequest = FocusRestoreRequest(),
    refresh: CatalogRefresh = CatalogRefresh(),
    sort: CatalogSort<T>? = null,
    onSortChange: (ContentSort) -> Unit = {},
) {
    val resolvedSearchHint = searchHint ?: stringResource(R.string.catalog_search_hint)

    val retryFocus = remember { FocusRequester() }

    val query = uiState.query
    val selectedCategory = uiState.category
    val onlyFavorites = uiState.onlyFavorites

    val categories = remember(state) {
        state.valueOrNull()?.categories?.map { it.name }?.distinct().orEmpty()
    }
    val categoryFilter = rememberCategoryFilter(categories)
    // Favourite groups first in this catalog's own scope, with the provider's order kept inside
    // both halves. A Live-TV star cannot reach this rail: the scope is part of the key.
    val orderedGroupNames = remember(categoryFilter.matches, favorites, groupScope) {
        orderGroups(categoryFilter.matches, groupScope, favorites.asSet())
    }

    val allItems = state.valueOrNull()?.items.orEmpty()
    val sorter = sort
    val needsFilter = query.isNotBlank() || selectedCategory != null || onlyFavorites
    val needsSort = sorter != null && sorter.selected != ContentSort.DEFAULT

    // A movie catalog can hold a hundred thousand entries, so filtering and sorting run off the
    // UI thread after a short debounce. The previous result stays on screen while the next one is
    // computed, so the rail never blanks out between keystrokes, and with no filter and the
    // provider's order the list is used as it is.
    var visible by remember(allItems) { mutableStateOf(allItems) }
    // Favourites only change what the filter produces while the favourite filter is on. Starring
    // anything anywhere in the workspace used to restart this effect, so a catalog with an active
    // search or sort was re-filtered and re-sorted for a star that the current result never
    // depends on. The null key keeps the effect (and its debounce) asleep in that case.
    val favouriteFilterKey = if (onlyFavorites) favorites else null
    LaunchedEffect(
        allItems,
        query,
        selectedCategory,
        onlyFavorites,
        favouriteFilterKey,
        sorter?.selected,
    ) {
        visible = if (!needsFilter && !needsSort) {
            allItems
        } else {
            withContext(Dispatchers.Default) {
                delay(FILTER_DEBOUNCE_MILLIS)
                val matching = if (!needsFilter) {
                    // No filter at all: hand the loaded list straight through instead of building
                    // an identical copy of it.
                    allItems
                } else {
                    val trimmedQuery = query.trim()
                    allItems.filter { item ->
                        val key = itemKey(item)
                        val matchesCategory =
                            selectedCategory == null || itemGroup(item) == selectedCategory
                        val matchesQuery = trimmedQuery.isEmpty() ||
                            itemTitle(item).contains(trimmedQuery, ignoreCase = true)
                        val matchesFavorite = !onlyFavorites || favorites.contains("$favoriteScope:$key")
                        matchesCategory && matchesQuery && matchesFavorite
                    }
                }
                sorter?.apply(matching) ?: matching
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // The section names itself, the same way Guide, Favorites, Search and Settings do. The
        // rail shrinks to icons once the focus is in the content and this column starts with a
        // count, so without a header nothing on screen says which catalog is open (12.1). No
        // actions: the controls stay in their column, untouched.
        PageHeader(
            title = title,
            modifier = Modifier.testTag("${testTagPrefix}_header"),
        )

        Spacer(modifier = Modifier.height(Space.sm))

        when (state) {
            Loadable.Loading -> {
                Text(
                    text = stringResource(R.string.catalog_loading_short),
                    style = Type.caption,
                )
                LoadingPane(
                    message = stringResource(R.string.catalog_loading, title),
                    modifier = Modifier.weight(1f),
                )
            }

            is Loadable.Failed -> {
                LaunchedEffect(state.message) { retryFocus.requestFocusWhenReady() }
                ErrorPane(
                    title = stringResource(R.string.catalog_error, title),
                    message = state.message.text(),
                    hint = stringResource(R.string.catalog_error_hint),
                    onRetry = onRetry,
                    retryFocus = retryFocus,
                    modifier = Modifier.weight(1f),
                    testTag = "btn_retry",
                )
            }

            is Loadable.Ready -> {
                if (state.value.items.isEmpty()) {
                    // A memory failure with no rows left is not "the provider has no films": the
                    // memory text is shown here too, so the cause is never hidden behind an
                    // ordinary empty state.
                    EmptyPane(
                        message = if (state.value.outOfMemory) {
                            stringResource(R.string.catalog_out_of_memory)
                        } else {
                            emptyMessage
                        },
                        hint = emptyHint,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Row(modifier = Modifier.fillMaxSize()) {
                        CategoryColumn(
                            categories = orderedGroupNames,
                            providerOrder = categoryFilter.matches,
                            filterQuery = categoryFilter.query,
                            onFilterChange = categoryFilter.onQueryChange,
                            selected = selectedCategory,
                            onSelect = { onUiStateChange(uiState.copy(category = it)) },
                            groupScope = groupScope,
                            favorites = favorites,
                            onToggleGroupFavorite = onToggleFavorite,
                            count = visible.size,
                            total = allItems.size,
                            fetchedAt = refresh.lastFetchedAtMillis,
                            query = query,
                            onQueryChange = { onUiStateChange(uiState.copy(query = it)) },
                            searchHint = resolvedSearchHint,
                            onlyFavorites = onlyFavorites,
                            onToggleFavorites = {
                                onUiStateChange(uiState.copy(onlyFavorites = !onlyFavorites))
                            },
                            refresh = refresh,
                            sort = sorter,
                            sortTitle = title,
                            onSortChange = onSortChange,
                            testTagPrefix = testTagPrefix,
                            focusCategoryOnOpen = focusRestore.key == null,
                        )
                        Spacer(modifier = Modifier.width(22.dp))
                        CatalogContent(
                            visible = visible,
                            heading = selectedCategory ?: stringResource(R.string.catalog_all_groups),
                            itemKey = itemKey,
                            itemTitle = itemTitle,
                            itemImage = itemImage,
                            itemRating = itemRating,
                            itemPlot = itemPlot,
                            itemMeta = itemMeta,
                            favorites = favorites,
                            favoriteScope = favoriteScope,
                            onToggleFavorite = onToggleFavorite,
                            onItemClick = onItemClick,
                            focusRestore = focusRestore,
                            testTagPrefix = testTagPrefix,
                            emptyMessage = stringResource(R.string.catalog_no_hits),
                            emptyHint = stringResource(R.string.catalog_no_hits_hint),
                            truncated = state.valueOrNull()?.truncated == true,
                            outOfMemory = state.valueOrNull()?.outOfMemory == true,
                            servedFromCache = state.valueOrNull()?.servedFromCache == true,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Quiet one-line notes above the rail: why the list is short, and whether it is a saved copy.
 *
 * They are separate from the empty state on purpose - a capped or memory-cut list is usable, and
 * a stored copy is not the result of the download the viewer just asked for.
 */
@Composable
private fun CatalogNotes(
    outOfMemory: Boolean,
    truncated: Boolean,
    servedFromCache: Boolean,
    testTagPrefix: String,
) {
    if (outOfMemory) {
        Text(
            text = stringResource(R.string.catalog_out_of_memory),
            style = Type.caption.copy(color = TextMuted),
            modifier = Modifier
                .padding(bottom = Space.sm)
                .testTag("${testTagPrefix}_out_of_memory"),
        )
    } else if (truncated) {
        Text(
            text = stringResource(R.string.catalog_truncated),
            style = Type.caption.copy(color = TextMuted),
            modifier = Modifier
                .padding(bottom = Space.sm)
                .testTag("${testTagPrefix}_truncated"),
        )
    }
    if (servedFromCache) {
        Text(
            text = stringResource(R.string.catalog_saved_copy),
            style = Type.caption.copy(color = TextMuted),
            modifier = Modifier
                .padding(bottom = Space.sm)
                .testTag("${testTagPrefix}_saved_copy"),
        )
    }
}

private const val FILTER_DEBOUNCE_MILLIS = 120L

/**
 * The number of titles in the current selection, shown next to the rail heading.
 *
 * Short and language-free on purpose: it is a count, not a sentence, so it needs no new string and
 * reads the same in every language.
 */
private fun cursorCount(size: Int): String = size.toString()

@Composable
private fun <T> CatalogContent(
    visible: List<T>,
    heading: String,
    itemKey: (T) -> String,
    itemTitle: (T) -> String,
    itemImage: (T) -> String?,
    itemRating: (T) -> String?,
    itemPlot: (T) -> String?,
    itemMeta: (@Composable (T) -> List<String?>) ?,
    favorites: FavoriteKeys,
    favoriteScope: String,
    onToggleFavorite: (String) -> Unit,
    onItemClick: (T) -> Unit,
    focusRestore: FocusRestoreRequest,
    testTagPrefix: String,
    emptyMessage: String,
    emptyHint: String?,
    /** True when the provider had more titles than the app keeps; one quiet line says so. */
    truncated: Boolean = false,
    /** True when the read ran out of memory, which needs its own wording. */
    outOfMemory: Boolean = false,
    /** True when the list is the stored copy, not the answer to this download. */
    servedFromCache: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val rowState = rememberLazyListState()
    val restoreRequester = remember { FocusRequester() }
    var focusedKey by remember(visible) {
        mutableStateOf(visible.firstOrNull()?.let(itemKey))
    }

    // A filter can remove the poster the hero was showing; fall back to the first remaining title
    // instead of leaving an empty hero on screen.
    LaunchedEffect(visible) {
        if (visible.none { itemKey(it) == focusedKey }) {
            focusedKey = visible.firstOrNull()?.let(itemKey)
        }
    }

    // Restore the exact poster the user came back from (detail pane or player) without reloading
    // anything: the rail scrolls to it and focus lands on it.
    LaunchedEffect(focusRestore.token, visible) {
        val key = focusRestore.key ?: return@LaunchedEffect
        val index = visible.indexOfFirst { itemKey(it) == key }
        if (index >= 0) {
            focusedKey = key
            rowState.scrollToItem(index)
            restoreRequester.requestFocusWhenReady()
        }
    }

    if (visible.isEmpty()) {
        // A filter can hide every row while the catalog itself is incomplete. The notes stay on
        // screen, so "no hits" is never mistaken for the whole story.
        Column(modifier = modifier) {
            CatalogNotes(
                outOfMemory = outOfMemory,
                truncated = truncated,
                servedFromCache = servedFromCache,
                testTagPrefix = testTagPrefix,
            )
            EmptyPane(
                message = emptyMessage,
                hint = emptyHint,
                modifier = Modifier.weight(1f),
            )
        }
        return
    }

    val focused = visible.firstOrNull { itemKey(it) == focusedKey } ?: visible.first()
    val heroMeta = itemMeta?.invoke(focused).orEmpty()

    Column(modifier = modifier) {
        CatalogHero(
            title = itemTitle(focused),
            rating = itemRating(focused),
            meta = heroMeta,
            plot = itemPlot(focused),
            imageUrl = itemImage(focused),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Space.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = heading,
                style = Type.section,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = cursorCount(visible.size),
                style = Type.numeric,
            )
        }

        CatalogNotes(
            outOfMemory = outOfMemory,
            truncated = truncated,
            servedFromCache = servedFromCache,
            testTagPrefix = testTagPrefix,
        )

        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(end = 24.dp, bottom = 8.dp),
        ) {
            itemsIndexed(visible, key = { _, item -> itemKey(item) }) { _, item ->
                val key = itemKey(item)
                val favoriteKey = "$favoriteScope:$key"
                PosterTile(
                    title = itemTitle(item),
                    imageUrl = itemImage(item),
                    rating = itemRating(item),
                    favorite = favorites.contains(favoriteKey),
                    onClick = { onItemClick(item) },
                    onFocused = { focusedKey = key },
                    modifier = Modifier
                        .width(CardSize.poster)
                        .then(
                            if (focusRestore.key != null && key == focusRestore.key) {
                                Modifier.focusRequester(restoreRequester)
                            } else {
                                Modifier
                            },
                        ),
                    testTag = "${testTagPrefix}_item_$key",
                )
            }
        }
    }
}

/**
 * The focused title above the poster rail: artwork on the right, washed out into the receiver
 * background, with the provider's own title, rating, year, runtime, genre and plot on the left.
 */
@Composable
private fun CatalogHero(
    title: String,
    rating: String?,
    meta: List<String?>,
    plot: String?,
    imageUrl: String?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Radius.lg)

    Box(
        modifier = modifier
            .clip(shape)
            .background(SurfaceDark.copy(alpha = 0.4f))
            .border(1.dp, PanelEdge, shape)
            .testTag("catalog_hero"),
    ) {
        if (!imageUrl.isNullOrBlank()) {
            // Providers usually ship a portrait cover only. Keeping it on the right half and
            // cropping to that area gives the wide backdrop of the reference layout without
            // stretching the artwork across the whole hero.
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.58f),
            )
        }

        // Two scrims instead of one: the horizontal one keeps the copy readable when the artwork
        // is bright on the left, the vertical one seats the hero on the background below.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Background.copy(alpha = 0.97f),
                        0.38f to Background.copy(alpha = 0.9f),
                        0.68f to Background.copy(alpha = 0.25f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.55f to Color.Transparent,
                        1f to Background.copy(alpha = 0.92f),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(0.68f)
                .heightIn(max = 330.dp)
                .padding(start = Space.xl, end = Space.lg, top = Space.lg, bottom = Space.lg),
            verticalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            Text(
                text = title,
                style = Type.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.md),
            ) {
                rating?.let { value ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(Radius.xs))
                            .background(Rating.copy(alpha = 0.16f))
                            .border(1.dp, Rating.copy(alpha = 0.4f), RoundedCornerShape(Radius.xs))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "★ $value",
                            style = Type.caption.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Rating,
                            ),
                            maxLines = 1,
                        )
                    }
                }
                MetaChipRow(values = meta)
            }

            plot?.trim()?.takeIf { it.isNotEmpty() }?.let { description ->
                Text(
                    text = description,
                    style = Type.body,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("catalog_hero_plot"),
                )
            }
        }
    }
}

/**
 * One poster on the rail: 2:3 artwork, the provider's rating in the lower corner and a one-line
 * title underneath. The focused poster gets the receiver's white ring and lifts slightly.
 */
@Composable
private fun PosterTile(
    title: String,
    imageUrl: String?,
    rating: String?,
    favorite: Boolean,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) Motion.FOCUS_SCALE else 1f,
        animationSpec = tween(Motion.FOCUS_MS),
        label = "posterScale",
    )
    val shape = RoundedCornerShape(Radius.md)

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(CardSize.posterInset.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(CardRatio.poster)
                .clip(shape)
                .background(SurfaceDark)
                // A tagged poster exposes its artwork, so a test can measure the shape itself.
                .then(if (testTag != null) Modifier.testTag("${testTag}_artwork") else Modifier)
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color = if (focused) Pill else PanelEdge,
                    shape = shape,
                ),
        ) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(listOf(SurfaceRaised, SurfaceDark)),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title.take(2).uppercase(),
                        style = Type.title.copy(color = TextMuted),
                    )
                }
            }

            // A short scrim at the bottom keeps the rating readable on a bright cover without
            // dimming the artwork itself.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.62f to Color.Transparent,
                            1f to Color(0x99060A11),
                        ),
                    ),
            )

            if (favorite) {
                Text(
                    text = "★",
                    style = Type.caption.copy(fontSize = 13.sp, color = Accent),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp),
                )
            }

            rating?.let { value ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(Radius.xs))
                        .background(Color(0xB3060A11))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = value,
                        style = Type.numeric.copy(fontSize = 11.sp, color = Rating, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(Space.sm))

        Text(
            text = title,
            style = Type.cardTitle.copy(
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
                color = if (focused) TextPrimary else TextSecondary,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Group column: the same plain text list as a receiver, with the compact catalog controls above
 * it. The selected group reads as a soft grey band (never a second white pill fighting the
 * focused row), and a saved group shows its star at the end of the row.
 */
@Composable
private fun CategoryColumn(
    categories: List<String>,
    /**
     * The same groups in the provider's own order, without the favourites-first reordering. It is
     * only used to work out which group follows the one a viewer just starred; the rail keeps
     * showing [categories].
     */
    providerOrder: List<String>,
    filterQuery: String,
    onFilterChange: (String) -> Unit,
    selected: String?,
    onSelect: (String?) -> Unit,
    groupScope: GroupScope,
    favorites: FavoriteKeys,
    onToggleGroupFavorite: (String) -> Unit,
    count: Int,
    total: Int,
    fetchedAt: Long?,
    query: String,
    onQueryChange: (String) -> Unit,
    searchHint: String,
    onlyFavorites: Boolean,
    onToggleFavorites: () -> Unit,
    refresh: CatalogRefresh,
    sort: CatalogSort<*>?,
    sortTitle: String,
    onSortChange: (ContentSort) -> Unit,
    testTagPrefix: String,
    focusCategoryOnOpen: Boolean,
) {
    val firstCategoryFocus = remember { FocusRequester() }
    val selectedCategoryFocus = remember { FocusRequester() }
    val categoryState = rememberLazyListState()
    var focusGranted by remember { mutableStateOf(false) }
    // A toggled star moves its group to the top of the rail. Once the new order is composed the
    // focus is handed to a named row: the same star after an undo, the next unstarred group after
    // a save. It is never restored by position, because the positions are exactly what changed.
    val starFocus = remember { FocusRequester() }
    val pillFocus = remember { FocusRequester() }
    var pendingStarFocus by remember { mutableStateOf<String?>(null) }
    var pendingPillFocus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(favorites, categories, pendingStarFocus, pendingPillFocus) {
        val starName = pendingStarFocus
        val pillName = pendingPillFocus
        val name = starName ?: pillName ?: return@LaunchedEffect
        val index = categories.indexOf(name)
        if (index >= 0) {
            // Two header rows precede the groups: the filter field and Alla.
            categoryState.scrollToItem(index + 2)
            if (starName != null) {
                starFocus.requestFocusWhenReady()
            } else {
                pillFocus.requestFocusWhenReady()
            }
        }
        pendingStarFocus = null
        pendingPillFocus = null
    }

    // A group can already be selected when the pane opens (a saved group from Favoriter), or the
    // viewer lands on a catalog whose rail should own the first press. Focus the selected row and
    // scroll it into view once; later typing or clicking must not pull focus back out of a field.
    LaunchedEffect(selected, categories, focusCategoryOnOpen) {
        if (focusGranted || !focusCategoryOnOpen) return@LaunchedEffect
        val index = selected?.let { categories.indexOf(it) } ?: -1
        if (index >= 0) {
            categoryState.scrollToItem(index + 2)
            focusGranted = selectedCategoryFocus.requestFocusWhenReady()
        } else {
            focusGranted = firstCategoryFocus.requestFocusWhenReady()
        }
    }

    val countText = buildString {
        append(stringResource(R.string.catalog_count, count, total))
        fetchedAt?.let { fetchedAtMillis ->
            append(" · ")
            append(stringResource(R.string.catalog_fetched_at, formatFetchedAt(fetchedAtMillis)))
        }
    }

    Column(
        modifier = Modifier
            .width(260.dp)
            .fillMaxHeight(),
    ) {
        Text(
            text = countText,
            style = Type.numeric,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(8.dp))

        TvTextField(
            value = query,
            onValueChange = onQueryChange,
            label = searchHint,
            showLabel = false,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("field_search"),
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (sort != null) {
            SortButton(
                sort = sort,
                onSortChange = onSortChange,
                title = sortTitle,
                testTagPrefix = testTagPrefix,
                compact = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TvButton(
                label = stringResource(
                    if (onlyFavorites) R.string.catalog_favorites_on else R.string.catalog_favorites_off,
                ),
                onClick = onToggleFavorites,
                compact = true,
                variant = ButtonVariant.GHOST,
                modifier = Modifier
                    .weight(1f)
                    .testTag("btn_fav_filter"),
            )
            if (refresh.available) {
                TvButton(
                    label = stringResource(
                        if (refresh.busy) R.string.updating else R.string.update_now,
                    ),
                    onClick = refresh.onRefresh,
                    enabled = !refresh.busy,
                    compact = true,
                    variant = ButtonVariant.GHOST,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_refresh_catalog"),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            state = categoryState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("category_groups"),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item {
                TvTextField(
                    value = filterQuery,
                    onValueChange = onFilterChange,
                    label = stringResource(R.string.catalog_filter_groups),
                    showLabel = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .testTag("category_filter"),
                )
            }
            item {
                CategoryRow(
                    label = stringResource(R.string.catalog_all_groups),
                    selected = selected == null,
                    starred = false,
                    onClick = { onSelect(null) },
                    modifier = Modifier
                        .focusRequester(firstCategoryFocus)
                        .testTag("category_all"),
                )
            }
            if (categories.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.catalog_no_groups),
                        style = TextStyle(fontSize = 12.sp, color = TextMuted),
                        modifier = Modifier.padding(start = 14.dp, top = 4.dp),
                    )
                }
            }
            items(categories, key = { it }) { category ->
                val groupKey = GroupKey.of(groupScope, category)
                val isSelected = selected == category
                Column {
                    // The star sits beside the row as its own focus stop, so left/right on the
                    // remote moves between the group and its favourite and OK toggles only that.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryRow(
                            label = category,
                            selected = isSelected,
                            starred = false,
                            onClick = { onSelect(category) },
                            modifier = Modifier
                                .weight(1f)
                                .then(
                                    if (isSelected) {
                                        Modifier.focusRequester(selectedCategoryFocus)
                                    } else {
                                        Modifier
                                    },
                                )
                                .testTag("category_$category"),
                        )
                        if (groupKey != null) {
                            GroupFavoriteStar(
                                starred = favorites.contains(groupKey.key),
                                onClick = {
                                    pendingStarFocus = focusAfterGroupStar(
                                        providerOrder = providerOrder,
                                        scope = groupScope,
                                        name = category,
                                        starred = favorites.contains(groupKey.key),
                                        favorites = favorites.asSet(),
                                    )
                                    onToggleGroupFavorite(groupKey.key)
                                },
                                testTag = "category_group_star_$category",
                                focusRequester = starFocus.takeIf {
                                    pendingStarFocus == category
                                },
                                modifier = Modifier.padding(end = 4.dp),
                            )
                        }
                    }
                    // The save action stays under the selected group, so it is one press away even
                    // in a provider list with hundreds of groups.
                    if (isSelected && groupKey != null) {
                        GroupSavePill(
                            saved = favorites.contains(groupKey.key),
                            onClick = {
                                pendingPillFocus = category
                                onToggleGroupFavorite(groupKey.key)
                            },
                            testTag = "category_group_save",
                            modifier = Modifier
                                .padding(start = 10.dp, top = 4.dp, bottom = 6.dp)
                                .then(
                                    if (pendingPillFocus == category) {
                                        Modifier.focusRequester(pillFocus)
                                    } else {
                                        Modifier
                                    },
                                ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Plain text row used by the group column (no pill, unlike the section rail).
 *
 * Selection is shown as a tinted band plus a short accent bar on the left edge, which keeps the
 * active group readable even when the focus is somewhere else in the column. Shared with Live-TV's
 * group list, so both catalogs descend from one visual language.
 */
@Composable
internal fun CategoryRow(
    label: String,
    selected: Boolean,
    starred: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Radius.sm)
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.01f else 1f,
        animationSpec = tween(Motion.FOCUS_MS),
        label = "categoryRowScale",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(
                when {
                    focused -> Pill.copy(alpha = 0.16f)
                    selected -> Accent.copy(alpha = 0.10f)
                    else -> Color.Transparent
                },
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = Space.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(Radius.pill))
                .background(if (selected || focused) Accent else Color.Transparent),
        )
        Text(
            text = label,
            style = Type.button.copy(
                fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected || focused) TextPrimary else TextSecondary,
            ),
            // A second line only once the text is enlarged: a group name that does not fit the
            // 208 dp column at 1,5x/2x wraps instead of turning into "Svensk dok…".
            maxLines = if (isLargeText()) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (starred) {
            Text(
                text = "★",
                style = Type.caption.copy(fontSize = 12.sp, color = Accent),
                maxLines = 1,
            )
        }
    }
}
