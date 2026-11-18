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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.CatalogRefresh
import com.northstream.tv.ui.library.CatalogSort
import com.northstream.tv.ui.library.CatalogUiState
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.valueOrNull
import com.northstream.tv.ui.theme.TextMuted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Phone catalog: a poster grid with the controls that need a touch target — search, group chips,
 * the favourites filter and a sort menu. Filtering and sorting run off the UI thread and keep the
 * previous result on screen, so a large provider catalog never freezes typing.
 */
@Composable
fun <T> MobileCatalogScreen(
    title: String,
    state: Loadable<CatalogData<T>>,
    emptyMessage: String,
    emptyHint: String?,
    favoriteScope: String,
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
) {
    val allItems = state.valueOrNull()?.items.orEmpty()
    val categories = remember(state) {
        state.valueOrNull()?.categories?.map { it.name }?.distinct().orEmpty()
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
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { onUiStateChange(uiState.copy(query = it)) },
                            placeholder = { Text(searchHint) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("${testTagPrefix}_search"),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = onlyFavorites,
                                onClick = {
                                    onUiStateChange(uiState.copy(onlyFavorites = !onlyFavorites))
                                },
                                label = {
                                    Text(
                                        stringResource(
                                            if (onlyFavorites) {
                                                R.string.catalog_favorites_on
                                            } else {
                                                R.string.catalog_favorites_off
                                            },
                                        ),
                                    )
                                },
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            SortMenu(sort = sort, onSortChange = onSortChange)
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item(key = "all") {
                                FilterChip(
                                    selected = selectedCategory == null,
                                    onClick = {
                                        onUiStateChange(uiState.copy(category = null))
                                    },
                                    label = { Text(stringResource(R.string.catalog_all_groups)) },
                                )
                            }
                            items(categories, key = { it }) { category ->
                                FilterChip(
                                    selected = selectedCategory == category,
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
                                    label = { Text(category) },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.catalog_count,
                                    visible.size,
                                    allItems.size,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                modifier = Modifier.weight(1f),
                            )
                            if (refresh.available) {
                                TextButton(
                                    onClick = refresh.onRefresh,
                                    enabled = !refresh.busy,
                                ) {
                                    Text(
                                        stringResource(
                                            if (refresh.busy) {
                                                R.string.updating
                                            } else {
                                                R.string.update_now
                                            },
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    if (visible.isEmpty()) {
                        EmptyPane(
                            message = stringResource(R.string.catalog_no_hits),
                            hint = stringResource(R.string.catalog_no_hits_hint),
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(104.dp),
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 24.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            gridItems(visible, key = { itemKey(it) }) { item ->
                                val key = itemKey(item)
                                MobilePosterCard(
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

@Composable
private fun SortMenu(
    sort: CatalogSort<*>,
    onSortChange: (ContentSort) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Text(
                stringResource(
                    R.string.sort_button,
                    stringResource(sort.selected.shortLabelRes),
                ),
            )
        }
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

