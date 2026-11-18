package com.northstream.tv.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.local.GroupKey
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.FocusRestoreRequest
import com.northstream.tv.ui.components.GroupSavePill
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.MediaCard
import com.northstream.tv.ui.components.NavPill
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Category rail + searchable grid used by Filmer and Serier (and by any future poster catalog).
 *
 * Filtering happens locally so typing and category changes are instant and work the same on a
 * touch screen and with a D-pad. Only visible cards are composed, and the filter result is
 * memoised so a large movie catalog is never re-filtered by focus moves or image loads.
 *
 * The filter state is controlled by [LibraryScreen] and [focusRestore] re-selects the card the
 * user came from, which is what makes a trip to a detail pane or the player lossless.
 */
@Composable
fun <T> CatalogPane(
    title: String,
    state: Loadable<CatalogData<T>>,
    emptyMessage: String,
    favoriteScope: String,
    groupScope: GroupScope,
    favorites: Set<String>,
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
    poster: Boolean = false,
    emptyHint: String? = null,
    searchHint: String? = null,
    testTagPrefix: String = "catalog",
    focusRestore: FocusRestoreRequest = FocusRestoreRequest(),
    refresh: CatalogRefresh = CatalogRefresh(),
    sort: CatalogSort<T>? = null,
    onSortChange: (ContentSort) -> Unit = {},
) {
    var focusGranted by remember { mutableStateOf(false) }
    val resolvedSearchHint = searchHint ?: stringResource(R.string.catalog_search_hint)

    val firstCategoryFocus = remember { FocusRequester() }
    val restoreRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val categoryState = rememberLazyListState()
    val selectedCategoryFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }

    val query = uiState.query
    val selectedCategory = uiState.category
    val onlyFavorites = uiState.onlyFavorites

    val categories = remember(state) {
        state.valueOrNull()?.categories?.map { it.name }?.distinct().orEmpty()
    }
    val categoryFilter = rememberCategoryFilter(categories)
    // -1 means "Alla" or a group the provider no longer sends.
    val selectedCategoryIndex = selectedCategory?.let { categoryFilter.matches.indexOf(it) } ?: -1

    val allItems = state.valueOrNull()?.items.orEmpty()
    val sorter = sort
    val needsFilter = query.isNotBlank() || selectedCategory != null || onlyFavorites
    val needsSort = sorter != null && sorter.selected != ContentSort.DEFAULT

    // A movie catalog can hold a hundred thousand entries, so filtering and sorting run off the
    // UI thread after a short debounce. The previous result stays on screen while the next one is
    // computed, so the grid never blanks out between keystrokes, and with no filter and the
    // provider's order the list is used as it is.
    var visible by remember(allItems) { mutableStateOf(allItems) }
    LaunchedEffect(allItems, query, selectedCategory, onlyFavorites, favorites, sorter?.selected) {
        visible = if (!needsFilter && !needsSort) {
            allItems
        } else {
            withContext(Dispatchers.Default) {
                delay(FILTER_DEBOUNCE_MILLIS)
                val matching = if (!needsFilter) {
                    allItems
                } else {
                    allItems.filter { item ->
                        val key = itemKey(item)
                        val matchesCategory =
                            selectedCategory == null || itemGroup(item) == selectedCategory
                        val matchesQuery = query.isBlank() ||
                            itemTitle(item).contains(query.trim(), ignoreCase = true)
                        val matchesFavorite = !onlyFavorites || favorites.contains("$favoriteScope:$key")
                        matchesCategory && matchesQuery && matchesFavorite
                    }
                }
                sorter?.apply(matching) ?: matching
            }
        }
    }

    // Restore the exact card the user came back from (detail pane or player) without reloading
    // anything: the grid scrolls to it and focus lands on it.
    LaunchedEffect(focusRestore.token, visible) {
        val key = focusRestore.key ?: return@LaunchedEffect
        val index = visible.indexOfFirst { itemKey(it) == key }
        if (index >= 0) {
            gridState.scrollToItem(index)
            restoreRequester.requestFocusWhenReady()
        }
    }

    // A category can already be selected when the pane opens, which is what happens when a saved
    // group is opened from Favoriter. The rail then scrolls to that group and focus lands on it,
    // so the viewer sees which group is being shown instead of the top of a very long list.
    // Keyed on the selected category, not on its index: typing in the category filter must not
    // pull focus out of the field and scroll the rail away under the viewer.
    LaunchedEffect(state, onlyFavorites, focusRestore.key, selectedCategory) {
        val index = selectedCategory?.let { categoryFilter.matches.indexOf(it) } ?: -1
        when {
            state is Loadable.Failed -> retryFocus.requestFocusWhenReady()
            state is Loadable.Ready && focusRestore.key == null && index >= 0 -> {
                categoryState.scrollToItem(index + 2)
                if (!focusGranted) focusGranted = selectedCategoryFocus.requestFocusWhenReady()
            }
            state is Loadable.Ready && !focusGranted && focusRestore.key == null ->
                focusGranted = firstCategoryFocus.requestFocusWhenReady()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
            )
            Text(
                text = when (state) {
                    is Loadable.Ready -> buildString {
                        append(stringResource(R.string.catalog_count, visible.size, allItems.size))
                        refresh.lastFetchedAtMillis?.let { fetchedAt ->
                            append(" · ")
                            append(
                                stringResource(
                                    R.string.catalog_fetched_at,
                                    formatFetchedAt(fetchedAt),
                                ),
                            )
                        }
                    }
                    is Loadable.Failed -> stringResource(R.string.error_short)
                    Loadable.Loading -> stringResource(R.string.catalog_loading_short)
                },
                style = TextStyle(fontSize = 13.sp, color = TextMuted),
            )
            Spacer(modifier = Modifier.weight(1f))
            if (sorter != null) {
                SortButton(
                    sort = sorter,
                    onSortChange = onSortChange,
                    title = title,
                    testTagPrefix = testTagPrefix,
                )
            }
            TvTextField(
                value = query,
                onValueChange = { onUiStateChange(uiState.copy(query = it)) },
                label = resolvedSearchHint,
                modifier = Modifier
                    .width(280.dp)
                    .testTag("field_search"),
            )
            TvButton(
                label = stringResource(
                    if (onlyFavorites) R.string.catalog_favorites_on else R.string.catalog_favorites_off,
                ),
                onClick = { onUiStateChange(uiState.copy(onlyFavorites = !onlyFavorites)) },
                modifier = Modifier.testTag("btn_fav_filter"),
            )
            // The catalogs are downloaded again by themselves only after 72 hours; this is the
            // manual shortcut for when the provider has added something in between.
            if (refresh.available) {
                TvButton(
                    label = stringResource(
                        if (refresh.busy) R.string.updating else R.string.update_now,
                    ),
                    onClick = refresh.onRefresh,
                    enabled = !refresh.busy,
                    modifier = Modifier.testTag("btn_refresh_catalog"),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        when (state) {
            Loadable.Loading -> LoadingPane(
                message = stringResource(R.string.catalog_loading, title),
                modifier = Modifier.weight(1f),
            )

            is Loadable.Failed -> ErrorPane(
                title = stringResource(R.string.catalog_error, title),
                message = state.message.text(),
                hint = stringResource(R.string.catalog_error_hint),
                onRetry = onRetry,
                retryFocus = retryFocus,
                modifier = Modifier.weight(1f),
                testTag = "btn_retry",
            )

            is Loadable.Ready -> {
                if (state.value.items.isEmpty()) {
                    EmptyPane(
                        message = emptyMessage,
                        hint = emptyHint,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        CategoryColumn(
                            categories = categoryFilter.matches,
                            filterQuery = categoryFilter.query,
                            onFilterChange = categoryFilter.onQueryChange,
                            selected = selectedCategory,
                            onSelect = { onUiStateChange(uiState.copy(category = it)) },
                            firstFocusRequester = firstCategoryFocus,
                            selectedFocusRequester = selectedCategoryFocus,
                            listState = categoryState,
                            groupScope = groupScope,
                            favorites = favorites,
                            onToggleGroupFavorite = onToggleFavorite,
                        )
                        Spacer(modifier = Modifier.width(20.dp))
                        if (visible.isEmpty()) {
                            EmptyPane(
                                message = stringResource(R.string.catalog_no_hits),
                                hint = stringResource(R.string.catalog_no_hits_hint),
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = if (poster) 168.dp else 200.dp),
                                state = gridState,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                contentPadding = PaddingValues(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(visible, key = { _, item -> itemKey(item) }) { _, item ->
                                    val key = itemKey(item)
                                    val favoriteKey = "$favoriteScope:$key"
                                    MediaCard(
                                        title = itemTitle(item),
                                        subtitle = itemSubtitle(item),
                                        imageUrl = itemImage(item),
                                        favorite = favorites.contains(favoriteKey),
                                        poster = poster,
                                        onClick = { onItemClick(item) },
                                        onToggleFavorite = { onToggleFavorite(favoriteKey) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (focusRestore.key != null && key == focusRestore.key) {
                                                    Modifier.focusRequester(restoreRequester)
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                        testTag = "${testTagPrefix}_item_$key",
                                        favoriteTestTag = "${testTagPrefix}_fav_$key",
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val FILTER_DEBOUNCE_MILLIS = 120L

@Composable
private fun CategoryColumn(
    categories: List<String>,
    filterQuery: String,
    onFilterChange: (String) -> Unit,
    selected: String?,
    onSelect: (String?) -> Unit,
    firstFocusRequester: FocusRequester,
    selectedFocusRequester: FocusRequester,
    listState: LazyListState,
    groupScope: GroupScope,
    favorites: Set<String>,
    onToggleGroupFavorite: (String) -> Unit,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .width(214.dp)
            .fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        contentPadding = PaddingValues(end = 10.dp, bottom = 16.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.catalog_categories),
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                ),
                maxLines = 1,
                modifier = Modifier.padding(start = 6.dp, bottom = 10.dp),
            )
        }
        item {
            TvTextField(
                value = filterQuery,
                onValueChange = onFilterChange,
                label = stringResource(R.string.catalog_filter_groups),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .testTag("category_filter"),
            )
        }
        item {
            NavPill(
                label = stringResource(R.string.catalog_all_groups),
                selected = selected == null,
                onClick = { onSelect(null) },
                trailing = categories.size.takeIf { it > 0 }?.toString(),
                modifier = Modifier
                    .focusRequester(firstFocusRequester)
                    .testTag("category_all"),
            )
        }
        if (categories.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.catalog_no_groups),
                    style = TextStyle(fontSize = 12.sp, color = TextMuted),
                    modifier = Modifier.padding(start = 6.dp, top = 4.dp),
                )
            }
        }
        items(categories, key = { it }) { category ->
            val groupKey = GroupKey.of(groupScope, category)
            val selectedCategory = selected == category
            Column {
                NavPill(
                    label = category,
                    selected = selectedCategory,
                    onClick = { onSelect(category) },
                    starred = groupKey != null && favorites.contains(groupKey.key),
                    modifier = Modifier
                        .then(
                            if (selectedCategory) {
                                Modifier.focusRequester(selectedFocusRequester)
                            } else {
                                Modifier
                            },
                        )
                        .testTag("category_$category"),
                )
                // The save action sits under the selected category, so it is one press away even
                // in a provider list with hundreds of groups, and the rows keep one focus stop each.
                if (selectedCategory && groupKey != null) {
                    GroupSavePill(
                        saved = favorites.contains(groupKey.key),
                        onClick = { onToggleGroupFavorite(groupKey.key) },
                        testTag = "category_group_save",
                        modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                    )
                }
            }
        }
    }
}
