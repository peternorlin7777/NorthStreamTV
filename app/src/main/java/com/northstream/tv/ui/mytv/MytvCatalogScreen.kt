package com.northstream.tv.ui.mytv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.northstream.tv.R
import com.northstream.tv.core.text
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.CatalogSort
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.groupFavoriteKey
import com.northstream.tv.ui.library.orderGroups
import com.northstream.tv.ui.library.valueOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * VOD and TV Serier in the MYTVOnline+ layout: the category list first (no "Välj Grupp" and no
 * chips), then the poster grid with the "‹ Grupp: name" row, the count pill and the sort icon.
 *
 * Filtering and sorting run off the UI thread and keep the previous result on screen while a new
 * answer is computed, so a 250 000-title catalog never freezes typing or scrolling.
 */
@Composable
fun <T> MytvCatalogScreen(
    kindTitle: String,
    state: Loadable<CatalogData<T>>,
    favorites: Set<String>,
    groupScope: GroupScope,
    selectedGroup: String?,
    onSelectGroup: (String?) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onRetry: () -> Unit,
    itemKey: (T) -> String,
    itemTitle: (T) -> String,
    itemImage: (T) -> String?,
    itemGroup: (T) -> String,
    sort: CatalogSort<T>,
    onSortChange: (ContentSort) -> Unit,
    onItemClick: (T) -> Unit,
    modifier: Modifier = Modifier,
    emptyMessage: String? = null,
    testTagPrefix: String = "mytv_catalog",
    header: (@Composable () -> Unit)? = null,
) {
    val allItems = state.valueOrNull()?.items.orEmpty()
    val categories = remember(state) {
        state.valueOrNull()?.categories?.map { it.name }?.distinct().orEmpty()
    }
    val orderedCategories = remember(categories, favorites, groupScope) {
        orderGroups(categories, groupScope, favorites)
    }

    val visible by produceState(allItems, allItems, selectedGroup, sort.selected) {
        value = if (selectedGroup == null) {
            allItems
        } else {
            withContext(Dispatchers.Default) {
                val matching = allItems.filter { itemGroup(it) == selectedGroup }
                sort.apply(matching)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("${testTagPrefix}_root"),
    ) {
        when (state) {
            Loadable.Loading -> MytvLoading(
                message = stringResource(R.string.catalog_loading, kindTitle),
                modifier = Modifier.weight(1f),
            )

            is Loadable.Failed -> MytvError(
                title = stringResource(R.string.catalog_error, kindTitle),
                message = state.message.text(),
                onRetry = onRetry,
                modifier = Modifier.weight(1f),
            )

            is Loadable.Ready -> {
                if (allItems.isEmpty()) {
                    CatalogHeader(header, kindTitle, onOpenSearch)
                    CatalogNotices(state = state.value, modifier = Modifier)
                    if (!state.value.outOfMemory) {
                        MytvEmpty(
                            message = emptyMessage ?: stringResource(R.string.catalog_no_hits),
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else if (selectedGroup == null) {
                    CatalogHeader(header, kindTitle, onOpenSearch)
                    CatalogNotices(state = state.value, modifier = Modifier)
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                    ) {
                        items(orderedCategories, key = { it }) { category ->
                            val groupKey = groupFavoriteKey(groupScope, category)
                            MytvCategoryRow(
                                title = category,
                                favorite = groupKey != null && favorites.contains(groupKey),
                                onToggleFavorite = if (groupKey != null) {
                                    { onToggleFavorite(groupKey) }
                                } else {
                                    null
                                },
                                onClick = { onSelectGroup(category) },
                                testTag = "${testTagPrefix}_group_$category",
                                starTestTag = "${testTagPrefix}_group_star_$category",
                            )
                        }
                    }
                } else {
                    header?.invoke()
                    MytvGroupHeader(
                        groupName = selectedGroup,
                        count = visible.size,
                        sort = sort,
                        onSortChange = onSortChange,
                        onBack = { onSelectGroup(null) },
                        backTestTag = "${testTagPrefix}_group_back",
                    )
                    CatalogNotices(state = state.value, modifier = Modifier)
                    if (visible.isEmpty()) {
                        MytvEmpty(
                            message = stringResource(R.string.catalog_no_hits),
                            hint = stringResource(R.string.catalog_no_hits_hint),
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            val columns = when {
                                maxWidth >= 900.dp -> 7
                                maxWidth >= 600.dp -> 5
                                else -> 3
                            }
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 6.dp,
                                    bottom = 24.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                gridItems(visible, key = { itemKey(it) }) { item ->
                                    MytvPosterCard(
                                        title = itemTitle(item),
                                        imageUrl = itemImage(item),
                                        onClick = { onItemClick(item) },
                                        modifier = Modifier.fillMaxWidth(),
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

/** The library's own two-tab header when given, otherwise the plain title bar. */
@Composable
private fun CatalogHeader(
    header: (@Composable () -> Unit)?,
    kindTitle: String,
    onOpenSearch: () -> Unit,
) {
    if (header != null) {
        header()
    } else {
        MytvTopBar(
            title = kindTitle,
            actions = {
                MytvIconButton(
                    icon = MytvIcons.Search,
                    description = stringResource(R.string.search),
                    onClick = onOpenSearch,
                )
            },
        )
    }
}

/** Quiet one-line notes about a partial or saved catalog. */
@Composable
private fun CatalogNotices(state: CatalogData<*>, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = 16.dp)) {
        if (state.outOfMemory) {
            Text(
                text = stringResource(R.string.catalog_out_of_memory),
                style = MytvType.caption,
                modifier = Modifier.padding(vertical = 2.dp),
            )
        } else if (state.truncated) {
            Text(
                text = stringResource(R.string.catalog_truncated),
                style = MytvType.caption,
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
        if (state.servedFromCache) {
            Text(
                text = stringResource(R.string.catalog_saved_copy),
                style = MytvType.caption,
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
    }
}
