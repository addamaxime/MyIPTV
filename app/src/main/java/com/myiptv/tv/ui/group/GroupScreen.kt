@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.group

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.domain.model.StreamSort
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.BackButton
import com.myiptv.tv.ui.components.ChannelRow
import com.myiptv.tv.ui.components.DialogOption
import com.myiptv.tv.ui.components.EmptyState
import com.myiptv.tv.ui.components.FilterChip
import com.myiptv.tv.ui.components.LoadingIndicator
import com.myiptv.tv.ui.components.OptionsDialog
import com.myiptv.tv.ui.components.PosterCard
import com.myiptv.tv.ui.components.ScreenColumn
import com.myiptv.tv.ui.components.ratingLabel
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppText
import kotlinx.coroutines.launch

/**
 * Contenu d'un groupe (paginé) : liste de lignes pour les chaînes, grille de grandes affiches
 * (titre et note dessous) pour les films et les séries.
 */
@Composable
fun GroupScreen(
    onBack: () -> Unit,
    onPlay: (StreamItem, String) -> Unit,
    onOpenCatchup: (StreamItem) -> Unit,
    onSearch: (ContentType, String) -> Unit,
    viewModel: GroupViewModel = hiltViewModel(),
) {
    val category by viewModel.category.collectAsStateWithLifecycle()
    val pagingItems = viewModel.streams.collectAsLazyPagingItems()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    var menuFor by remember { mutableStateOf<StreamItem?>(null) }
    val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = viewModel.lastFocusedIndex)
    val scope = rememberCoroutineScope()

    val backRequester = remember { FocusRequester() }
    val restoreRequester = remember { FocusRequester() }
    val hasItems = pagingItems.itemCount > 0
    val isLive = viewModel.type == ContentType.LIVE
    val unit = when (viewModel.type) {
        ContentType.LIVE -> "chaînes"
        ContentType.VOD -> "films"
        ContentType.SERIES -> "séries"
    }

    // Tant que le groupe charge (ou s'il est vide), le focus est sur « Retour ».
    LaunchedEffect(hasItems) {
        if (hasItems) restoreRequester.requestFocusWithRetry(attempts = 15) else backRequester.requestFocusWithRetry()
    }

    fun Modifier.trackFocus(index: Int): Modifier = this
        .then(
            if (index == viewModel.lastFocusedIndex.coerceIn(0, pagingItems.itemCount - 1)) {
                Modifier.focusRequester(restoreRequester)
            } else {
                Modifier
            },
        )
        .onFocusChanged { if (it.isFocused || it.hasFocus) viewModel.onFocused(index) }

    ScreenColumn {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BackButton("Retour", onClick = onBack, modifier = Modifier.focusRequester(backRequester))
            Column(Modifier.weight(1f)) {
                Text(category?.displayName ?: "", style = AppText.Title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${category?.channelCount ?: pagingItems.itemCount} $unit", style = AppText.Caption)
            }
            if (!isLive) {
                ActionButton("Rechercher", onClick = { onSearch(viewModel.type, viewModel.remoteId) }, icon = Icons.Filled.Search)
            }
            // Favori du groupe lui-même, accessible avec la flèche haut depuis la liste.
            category?.let { current ->
                ActionButton(
                    text = if (current.isFavorite) "Retirer le groupe des favoris" else "Ajouter le groupe aux favoris",
                    onClick = viewModel::toggleGroupFavorite,
                    icon = Icons.Filled.Star,
                )
            }
        }
        if (isLive) {
            Text("OK : regarder · ▶ puis ⋮ : favoris et options", style = AppText.Caption, modifier = Modifier.padding(top = 8.dp))
        } else {
            Row(
                Modifier.padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Trier :", style = AppText.Caption)
                StreamSort.values().forEach { option ->
                    FilterChip(option.label, selected = option == sort) {
                        viewModel.setSort(option)
                        scope.launch { gridState.scrollToItem(0) }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        when {
            hasItems && isLive -> LazyColumn(
                state = rememberLazyListState(initialFirstVisibleItemIndex = (viewModel.lastFocusedIndex - 3).coerceAtLeast(0)),
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
            ) {
                items(count = pagingItems.itemCount, key = pagingItems.itemKey { it.id }) { index ->
                    val item = pagingItems[index]
                    if (item == null) {
                        Box(Modifier.fillMaxWidth().height(74.dp))
                    } else {
                        ChannelRow(
                            item = item,
                            guide = viewModel.guide,
                            badge = if (item.tvArchive) "Replay" else null,
                            isFavorite = item.remoteId in favoriteIds,
                            onClick = { onPlay(item, viewModel.playContext) },
                            onLongClick = { menuFor = item },
                            modifier = Modifier.trackFocus(index),
                        )
                    }
                }
            }
            hasItems -> LazyVerticalGrid(
                columns = GridCells.Adaptive(156.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 18.dp, bottom = 32.dp, start = 8.dp, end = 8.dp),
            ) {
                // Sans clé : après un tri, la grille reste en haut au lieu de suivre l'ancien premier titre.
                items(count = pagingItems.itemCount) { index ->
                    val item = pagingItems[index]
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        if (item == null) {
                            Box(Modifier.height(310.dp))
                        } else {
                            // Les favoris sont dans la fiche (OK), ou en appui long / touche Menu.
                            PosterCard(
                                title = item.name,
                                imageUrl = item.icon,
                                subtitle = ratingLabel(item.rating) ?: "Pas de note",
                                isFavorite = item.remoteId in favoriteIds,
                                onClick = { onPlay(item, viewModel.playContext) },
                                onLongClick = { menuFor = item },
                                modifier = Modifier.trackFocus(index),
                            )
                        }
                    }
                }
            }
            pagingItems.loadState.refresh is LoadState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }
            else -> EmptyState("Ce groupe est vide.")
        }
    }
    menuFor?.let { item ->
        val isFavorite = item.remoteId in favoriteIds
        OptionsDialog(
            title = item.name,
            options = listOfNotNull(
                DialogOption(if (isLive) "Regarder" else "Ouvrir") { onPlay(item, viewModel.playContext) },
                if (isLive && item.tvArchive) DialogOption("Revoir un programme (replay)") { onOpenCatchup(item) } else null,
                DialogOption(if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris") { viewModel.toggleFavorite(item) },
            ),
            onDismiss = { menuFor = null },
        )
    }
}
