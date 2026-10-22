package com.northstream.tv.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.northstream.tv.ui.components.ChannelLogo
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.FocusableTile
import com.northstream.tv.ui.components.LoadingPane
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.components.TvTextField
import com.northstream.tv.ui.components.requestFocusWhenReady
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

/**
 * Category rail + searchable grid used by Live-TV, Filmer and Serier.
 *
 * Filtering happens locally so typing and category changes are instant and work the same on a
 * touch screen and with a D-pad.
 */
@Composable
fun <T> CatalogPane(
    title: String,
    state: Loadable<CatalogData<T>>,
    emptyMessage: String,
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
    modifier: Modifier = Modifier,
    poster: Boolean = false,
    emptyHint: String? = null,
    searchHint: String = "Sök…",
    testTagPrefix: String = "catalog",
) {
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var onlyFavorites by remember { mutableStateOf(false) }
    var focusGranted by remember { mutableStateOf(false) }

    val firstCategoryFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }

    val allItems = state.valueOrNull()?.items.orEmpty()
    // A movie catalog can hold tens of thousands of entries, so filtering is only repeated when
    // a filter input really changes instead of on every recomposition (focus moves, images
    // arriving, the other sections loading). With no active filter the original list is reused.
    val filtered = remember(allItems, query, selectedCategory, onlyFavorites, favorites) {
        if (query.isBlank() && selectedCategory == null && !onlyFavorites) {
            allItems
        } else {
            allItems.filter { item ->
                val key = itemKey(item)
                val matchesCategory = selectedCategory == null || itemGroup(item) == selectedCategory
                val matchesQuery =
                    query.isBlank() || itemTitle(item).contains(query.trim(), ignoreCase = true)
                val matchesFavorite = !onlyFavorites || favorites.contains("$favoriteScope:$key")
                matchesCategory && matchesQuery && matchesFavorite
            }
        }
    }

    LaunchedEffect(state, onlyFavorites) {
        when {
            state is Loadable.Ready && !focusGranted ->
                focusGranted = firstCategoryFocus.requestFocusWhenReady()
            state is Loadable.Failed -> retryFocus.requestFocusWhenReady()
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
                    is Loadable.Ready -> "${filtered.size} av ${allItems.size}"
                    is Loadable.Failed -> "fel"
                    Loadable.Loading -> "laddar…"
                },
                style = TextStyle(fontSize = 13.sp, color = TextMuted),
            )
            Spacer(modifier = Modifier.weight(1f))
            TvTextField(
                value = query,
                onValueChange = { query = it },
                label = searchHint,
                modifier = Modifier
                    .width(280.dp)
                    .testTag("field_search"),
            )
            TvButton(
                label = if (onlyFavorites) "★ Favoriter" else "☆ Favoriter",
                onClick = { onlyFavorites = !onlyFavorites },
                modifier = Modifier.testTag("btn_fav_filter"),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        when (state) {
            Loadable.Loading -> LoadingPane(
                message = "Hämtar $title från servern…",
                modifier = Modifier.weight(1f),
            )

            is Loadable.Failed -> ErrorPane(
                title = "Kunde inte hämta $title",
                message = state.message,
                hint = "Kontrollera nätverket och att profilen fortfarande är giltig.",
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
                            categories = state.value.categories.map { it.name }.distinct(),
                            selected = selectedCategory,
                            onSelect = { selectedCategory = it },
                            firstFocusRequester = firstCategoryFocus,
                        )
                        Spacer(modifier = Modifier.width(20.dp))
                        if (filtered.isEmpty()) {
                            EmptyPane(
                                message = "Inga träffar",
                                hint = "Prova en annan kategori, en annan sökning eller stäng av favoritfiltret.",
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = if (poster) 168.dp else 200.dp),
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                contentPadding = PaddingValues(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                items(filtered, key = { itemKey(it) }) { item ->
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

@Composable
private fun CategoryColumn(
    categories: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
    firstFocusRequester: FocusRequester,
) {
    LazyColumn(
        modifier = Modifier
            .width(220.dp)
            .fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 8.dp),
    ) {
        item {
            FocusableTile(
                onClick = { onSelect(null) },
                selected = selected == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(firstFocusRequester)
                    .testTag("category_all"),
            ) {
                Text(
                    text = "Alla",
                    style = TextStyle(fontSize = 15.sp, color = TextPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        items(categories, key = { it }) { category ->
            FocusableTile(
                onClick = { onSelect(category) },
                selected = selected == category,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("category_$category"),
            ) {
                Text(
                    text = category,
                    style = TextStyle(fontSize = 15.sp, color = TextPrimary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MediaCard(
    title: String,
    subtitle: String?,
    imageUrl: String?,
    favorite: Boolean,
    poster: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    testTag: String,
    favoriteTestTag: String,
) {
    FocusableTile(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        contentPadding = 8,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (poster) 180.dp else 104.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                .background(SurfaceDark),
            contentAlignment = Alignment.Center,
        ) {
            if (imageUrl.isNullOrBlank()) {
                ChannelLogo(
                    logoUrl = null,
                    name = title,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = if (poster) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = title,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextPrimary),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = subtitle.orEmpty(),
                style = TextStyle(fontSize = 11.sp, color = TextMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .testTag(favoriteTestTag)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleFavorite)
                    .semantics {
                        contentDescription = if (favorite) "Ta bort favorit" else "Lägg till favorit"
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (favorite) "★" else "☆",
                    style = TextStyle(fontSize = 16.sp, color = if (favorite) Accent else TextMuted),
                )
            }
        }
    }
}
