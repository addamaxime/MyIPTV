@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.group

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.myiptv.tv.ui.components.ChannelRow
import com.myiptv.tv.ui.components.DialogOption
import com.myiptv.tv.ui.components.EmptyState
import com.myiptv.tv.ui.components.LoadingIndicator
import com.myiptv.tv.ui.components.OptionsDialog
import com.myiptv.tv.ui.components.ScreenColumn
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppText

/** Liste des chaînes d'un groupe (paginée). */
@Composable
fun GroupScreen(
    onPlay: (StreamItem, String) -> Unit,
    onOpenCatchup: (StreamItem) -> Unit = {},
    viewModel: GroupViewModel = hiltViewModel(),
) {
    val category by viewModel.category.collectAsStateWithLifecycle()
    val pagingItems = viewModel.streams.collectAsLazyPagingItems()
    val nowTitles by viewModel.nowTitles.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    var menuFor by remember { mutableStateOf<StreamItem?>(null) }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (viewModel.lastFocusedIndex - 3).coerceAtLeast(0))
    val restoreRequester = remember { FocusRequester() }
    val hasItems = pagingItems.itemCount > 0
    val isLive = viewModel.type == ContentType.LIVE
    val unit = when (viewModel.type) {
        ContentType.LIVE -> "chaînes"
        ContentType.VOD -> "films"
        ContentType.SERIES -> "séries"
    }

    LaunchedEffect(hasItems) {
        if (hasItems) restoreRequester.requestFocusWithRetry(attempts = 15)
    }

    ScreenColumn {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                category?.displayName ?: "",
                style = AppText.Display,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("${category?.channelCount ?: pagingItems.itemCount} $unit", style = AppText.Caption)
        }
        Text(
            if (isLive) "OK : regarder · appui long ou Menu : favoris" else "OK : ouvrir la fiche · appui long ou Menu : favoris", style = AppText.Caption, modifier = Modifier.padding(bottom = 12.dp))

        when {
            hasItems -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
            ) {
                items(count = pagingItems.itemCount, key = pagingItems.itemKey { it.id }) { index ->
                    val item = pagingItems[index]
                    if (item == null) {
                        Box(Modifier.fillMaxWidth().height(74.dp))
                    } else {
                        val restoreIndex = viewModel.lastFocusedIndex.coerceIn(0, pagingItems.itemCount - 1)
                        ChannelRow(
                            item = item,
                            nowTitle = if (isLive) nowTitles[item.id] else item.rating?.let { "★ $it" },
                            badge = if (isLive && item.tvArchive) "Replay" else null,
                            showNumber = isLive,
                            isFavorite = item.remoteId in favoriteIds,
                            onClick = { onPlay(item, viewModel.playContext) },
                            onLongClick = { menuFor = item },
                            modifier = Modifier
                                .then(if (index == restoreIndex) Modifier.focusRequester(restoreRequester) else Modifier)
                                .onFocusChanged { if (it.isFocused || it.hasFocus) viewModel.onFocused(item, index) },
                        )
                    }
                }
            }
            pagingItems.loadState.refresh is LoadState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }
            else -> EmptyState(if (isLive) "Aucune chaîne dans ce groupe." else "Catégorie vide.")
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
