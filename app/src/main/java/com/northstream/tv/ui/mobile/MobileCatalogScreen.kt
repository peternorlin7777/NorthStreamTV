package com.northstream.tv.ui.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text as TvText
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.CatalogRefresh
import com.northstream.tv.ui.library.CatalogSort
import com.northstream.tv.ui.library.CatalogUiState
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.groupFavoriteKey
import com.northstream.tv.ui.library.orderGroups
import com.northstream.tv.ui.library.valueOrNull
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.Type
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Phone catalog: a poster grid with the controls that need a touch target — search, group chips,
 * the favourites filter and a sort menu.
 *
 * Filtering and sorting run off the UI thread and keep the previous result on screen, so a large
 * provider catalog never freezes typing. The header states what the section is and how many titles
 * are showing; the controls sit on one line each instead of a Material toolbar.
 */
@Composable
fun <T> MobileCatalogScreen(
    title: String,
    state: Loadable<CatalogData<T>>,
    emptyMessage: String,
    emptyHint: String?,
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
    sort: CatalogSort<T>,
    onSortChange: (ContentSort) -> Unit,
    searchHint: String,
    modifier: Modifier = Modifier,
    itemRating: (T) -> String? = { null },
    refresh: CatalogRefresh = CatalogRefresh(),
    testTagPrefix: String = "mobile_catalog",
    /** Low windows put the header controls on one row; see [mobileLayoutFor]. */
    compactHeader: Boolean = false,
    /** Bumped when a detail view closes: the card that opened it takes focus back. */
    focusRestoreToken: Int = 0,
    /** Key of the card that had focus last; see [focusRestoreToken]. */
    focusRestoreKey: String? = null,
    onItemFocused: (String) -> Unit = {},
    /** Columns from [mobileLayoutFor]; 0 keeps the adaptive grid a phone has always used. */
    gridColumns: Int = 0,
) {
    // One requester per item, so returning from a detail lands on the card that was left.
    val focusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    LaunchedEffect(focusRestoreToken) {
        if (focusRestoreToken == 0) return@LaunchedEffect
        val key = focusRestoreKey ?: return@LaunchedEffect
        // The grid composes its visible items over a few frames; wait for the card to exist.
        repeat(60) {
            val requester = focusRequesters[key]
            if (requester != null) {
                runCatching { requester.requestFocus() }
                return@LaunchedEffect
            }
            withFrameNanos { }
        }
    }

    val allItems = state.valueOrNull()?.items.orEmpty()
    val categories = remember(state) {
        state.valueOrNull()?.categories?.map { it.name }?.distinct().orEmpty()
    }
    // Saved groups first; the provider's order is kept inside both halves and the star of another
    // section can never order this rail, because the scope is part of the key.
    val orderedGroups = remember(categories, favorites, groupScope) {
        orderGroups(categories, groupScope, favorites)
    }

    val query = uiState.query
    val selectedCategory = uiState.category
    val onlyFavorites = uiState.onlyFavorites
    val needsFilter = query.isNotBlank() || selectedCategory != null || onlyFavorites
    val needsSort = sort.selected != ContentSort.DEFAULT

    val visible by produceState(
        initialValue = allItems,
        allItems,
        query,
        selectedCategory,
        onlyFavorites,
        favorites,
        sort.selected,
    ) {
        value = if (!needsFilter && !needsSort) {
            allItems
        } else {
            withContext(Dispatchers.Default) {
                val matching = if (!needsFilter) {
                    allItems
                } else {
                    allItems.filter { item ->
                        val key = itemKey(item)
                        val matchesCategory =
                            selectedCategory == null || itemGroup(item) == selectedCategory
                        val matchesQuery = query.isBlank() ||
                            itemTitle(item).contains(query.trim(), ignoreCase = true)
                        val matchesFavourite =
                            !onlyFavorites || favorites.contains("$favoriteScope:$key")
                        matchesCategory && matchesQuery && matchesFavourite
                    }
                }
                sort.apply(matching)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("${testTagPrefix}_$favoriteScope"),
    ) {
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
                modifier = Modifier.weight(1f),
            )

            is Loadable.Ready -> {
                if (allItems.isEmpty()) {
                    EmptyPane(
                        message = emptyMessage,
                        hint = emptyHint,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Column(modifier = Modifier.padding(horizontal = Space.lg)) {
                        if (compactHeader) {
                            // A short window cannot afford a stacked header: title, search and
                            // update share one row so the cards stay on screen.
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Space.md),
                            ) {
                                CatalogTitle(
                                    title = title,
                                    visibleCount = visible.size,
                                    totalCount = allItems.size,
                                    modifier = Modifier.weight(1f),
                                )
                                // The field shares the row with the title instead of claiming a
                                // fixed 280 dp: in a very narrow window both shrink, where the
                                // fixed width used to take the whole row and leave the title zero
                                // wide (M-07). Right aligned, so a wide window keeps the field
                                // exactly where it has always been.
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    MobileSearchField(
                                        value = query,
                                        onValueChange = {
                                            onUiStateChange(uiState.copy(query = it))
                                        },
                                        placeholder = searchHint,
                                        modifier = Modifier
                                            .widthIn(max = 280.dp)
                                            .testTag("${testTagPrefix}_search"),
                                    )
                                }
                                CatalogRefreshAction(refresh = refresh)
                            }

                            Spacer(modifier = Modifier.height(Space.sm))
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CatalogTitle(
                                    title = title,
                                    visibleCount = visible.size,
                                    totalCount = allItems.size,
                                    modifier = Modifier.weight(1f),
                                )
                                CatalogRefreshAction(refresh = refresh)
                            }

                            Spacer(modifier = Modifier.height(Space.md))

                            // A filter, not a document field: it keeps a readable width on a
                            // tablet instead of running the length of the content column.
                            MobileSearchField(
                                value = query,
                                onValueChange = { onUiStateChange(uiState.copy(query = it)) },
                                placeholder = searchHint,
                                modifier = Modifier
                                    .widthIn(max = 420.dp)
                                    .testTag("${testTagPrefix}_search"),
                            )

                            Spacer(modifier = Modifier.height(Space.md))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Space.sm),
                        ) {
                            MobileFilterChip(
                                selected = onlyFavorites,
                                label = stringResource(
                                    if (onlyFavorites) {
                                        R.string.catalog_favorites_on
                                    } else {
                                        R.string.catalog_favorites_off
                                    },
                                ),
                                onClick = {
                                    onUiStateChange(uiState.copy(onlyFavorites = !onlyFavorites))
                                },
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            SortMenu(sort = sort, onSortChange = onSortChange)
                        }

                        Spacer(modifier = Modifier.height(Space.sm))

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                            item(key = "all") {
                                MobileFilterChip(
                                    selected = selectedCategory == null,
                                    label = stringResource(R.string.catalog_all_groups),
                                    onClick = {
                                        onUiStateChange(uiState.copy(category = null))
                                    },
                                )
                            }
                            items(orderedGroups, key = { it }) { category ->
                                val groupKey = groupFavoriteKey(groupScope, category)
                                MobileFilterChip(
                                    selected = selectedCategory == category,
                                    label = category,
                                    onClick = {
                                        onUiStateChange(
                                            uiState.copy(
                                                category = if (selectedCategory == category) {
                                                    null
                                                } else {
                                                    category
                                                },
                                            ),
                                        )
                                    },
                                    starred = groupKey != null && favorites.contains(groupKey),
                                    onToggleStar = if (groupKey != null) {
                                        { onToggleFavorite(groupKey) }
                                    } else {
                                        null
                                    },
                                    starTestTag = "${testTagPrefix}_group_star_$category",
                                    labelTestTag = "${testTagPrefix}_group_$category",
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(Space.md))
                    }

                    if (visible.isEmpty()) {
                        EmptyPane(
                            message = stringResource(R.string.catalog_no_hits),
                            hint = stringResource(R.string.catalog_no_hits_hint),
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = if (gridColumns > 0) {
                                GridCells.Fixed(gridColumns)
                            } else {
                                GridCells.Adaptive(112.dp)
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(
                                start = Space.lg,
                                end = Space.lg,
                                top = Space.xs,
                                bottom = Space.xl,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(Space.md),
                            verticalArrangement = Arrangement.spacedBy(Space.lg),
                        ) {
                            gridItems(visible, key = { itemKey(it) }) { item ->
                                val key = itemKey(item)
                                val requester = focusRequesters.getOrPut(key) { FocusRequester() }
                                MobilePosterCard(
                                    modifier = Modifier.focusRequester(requester),
                                    onFocused = { onItemFocused(key) },
                                    title = itemTitle(item),
                                    subtitle = itemSubtitle(item),
                                    imageUrl = itemImage(item),
                                    rating = itemRating(item),
                                    favorite = favorites.contains("$favoriteScope:$key"),
                                    onClick = { onItemClick(item) },
                                    onToggleFavorite = {
                                        onToggleFavorite("$favoriteScope:$key")
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Title block of a catalog: what it is and how much of it is showing. */
@Composable
private fun CatalogTitle(
    title: String,
    visibleCount: Int,
    totalCount: Int,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        // One line each with an ellipsis, so a narrow header cannot grow the title vertically.
        Text(
            text = title.uppercase(),
            style = Type.eyebrow,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TvText(
            text = stringResource(R.string.catalog_count, visibleCount, totalCount),
            style = Type.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CatalogRefreshAction(refresh: CatalogRefresh) {
    if (refresh.available) {
        MobileTextAction(
            label = stringResource(
                if (refresh.busy) R.string.updating else R.string.update_now,
            ),
            onClick = refresh.onRefresh,
            enabled = !refresh.busy,
        )
    }
}

/**
 * Sort control: a chip-like trigger that opens the same menu as before. It stays a dropdown
 * because that is the touch-native pattern; only its surface changed.
 */
@Composable
private fun SortMenu(
    sort: CatalogSort<*>,
    onSortChange: (ContentSort) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TvButton(
            label = stringResource(
                R.string.sort_button,
                stringResource(sort.selected.shortLabelRes),
            ),
            onClick = { expanded = true },
            compact = true,
            variant = ButtonVariant.GHOST,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            sort.options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelRes)) },
                    onClick = {
                        expanded = false
                        onSortChange(option)
                    },
                )
            }
        }
    }
}
