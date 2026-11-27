@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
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
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.components.EmptyState
import com.myiptv.tv.ui.components.FocusSurface
import com.myiptv.tv.ui.components.GroupActionsDialog
import com.myiptv.tv.ui.components.LoadingIndicator
import com.myiptv.tv.ui.components.PosterCard
import com.myiptv.tv.ui.components.RailDestination
import com.myiptv.tv.ui.components.SideRail
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppDimens
import com.myiptv.tv.ui.theme.AppText

@Composable
fun VodBrowseScreen(
    onNavigate: (RailDestination) -> Unit,
    onOpen: (StreamItem) -> Unit,
    viewModel: VodBrowseViewModel = hiltViewModel(),
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val pagingItems = viewModel.items.collectAsLazyPagingItems()
    var menuFor by remember { mutableStateOf<Category?>(null) }
    val railRequester = remember { FocusRequester() }
    val firstCategoryRequester = remember { FocusRequester() }
    val isMovies = viewModel.type == ContentType.VOD
    val effectiveSelected = selected ?: categories.firstOrNull()?.remoteId

    LaunchedEffect(categories.isNotEmpty()) {
        if (categories.isNotEmpty()) firstCategoryRequester.requestFocusWithRetry() else railRequester.requestFocusWithRetry()
    }

    Row(Modifier.fillMaxSize().background(AppColors.Background)) {
        SideRail(
            selected = if (isMovies) RailDestination.MOVIES else RailDestination.SERIES,
            onSelect = onNavigate,
            selectedRequester = railRequester,
        )
        Column(Modifier.fillMaxSize().padding(start = 24.dp, end = AppDimens.ScreenHorizontal, top = AppDimens.ScreenVertical)) {
            Text(if (isMovies) "Films" else "Séries", style = AppText.Display)
            if (categories.isEmpty()) {
                EmptyState(if (isMovies) "Aucun film dans cette playlist." else "Aucune série dans cette playlist.")
                return@Column
            }
            Row(Modifier.fillMaxSize().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                LazyColumn(
                    modifier = Modifier.width(300.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
                ) {
                    items(categories, key = { it.id }) { category ->
                        val isSelected = category.remoteId == effectiveSelected
                        FocusSurface(
                            onClick = { viewModel.select(category) },
                            onLongClick = { menuFor = category },
                            onMenu = { menuFor = category },
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (category == categories.first()) Modifier.focusRequester(firstCategoryRequester) else Modifier)
                                .onFocusChanged { if (it.isFocused) viewModel.select(category) },
                            focusedScale = 1.03f,
                            containerColor = if (isSelected) AppColors.Primary.copy(alpha = 0.25f) else AppColors.Surface,
                        ) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    (if (category.isFavorite) "★ " else "") + category.displayName,
                                    style = AppText.Body,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(category.channelCount.toString(), style = AppText.Caption)
                            }
                        }
                    }
                }

                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when {
                        pagingItems.itemCount > 0 -> LazyVerticalGrid(
                            columns = GridCells.Adaptive(170.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            contentPadding = PaddingValues(8.dp),
                        ) {
                            items(count = pagingItems.itemCount, key = pagingItems.itemKey { it.id }) { index ->
                                val item = pagingItems[index]
                                if (item == null) {
                                    Box(Modifier.width(160.dp).height(290.dp))
                                } else {
                                    PosterCard(
                                        title = item.name,
                                        imageUrl = item.icon,
                                        subtitle = item.rating?.let { "★ $it" },
                                        onClick = { onOpen(item) },
                                    )
                                }
                            }
                        }
                        pagingItems.loadState.refresh is LoadState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            LoadingIndicator()
                        }
                        else -> EmptyState("Catégorie vide.")
                    }
                }
            }
        }
    }

    menuFor?.let { category ->
        GroupActionsDialog(category = category, actions = viewModel, onDismiss = { menuFor = null })
    }
}
