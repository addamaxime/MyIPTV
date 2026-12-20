@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.vod

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
    val pagingItems = viewModel.items.collectAsLazyPagingItems()
    var menuFor by remember { mutableStateOf<Category?>(null) }
    // Catégorie ouverte en plein écran (null = liste des catégories).
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var lastCategoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    val openedCategory = categories.firstOrNull { it.remoteId == opened }
    val railRequester = remember { FocusRequester() }
    val categoryRequester = remember { FocusRequester() }
    val firstItemRequester = remember { FocusRequester() }
    val categoryListState = rememberLazyListState()
    val isMovies = viewModel.type == ContentType.VOD

    BackHandler(enabled = opened != null) { opened = null }

    // Focus : sur la catégorie (la dernière ouverte, sinon la première) quand la liste est affichée.
    LaunchedEffect(opened, categories.isNotEmpty()) {
        if (opened == null) {
            if (categories.isNotEmpty()) categoryRequester.requestFocusWithRetry() else railRequester.requestFocusWithRetry()
        }
    }
    // Focus : sur la première affiche quand une catégorie vient d'être ouverte.
    val hasItems = pagingItems.itemCount > 0
    LaunchedEffect(opened, hasItems) {
        if (opened != null && hasItems) firstItemRequester.requestFocusWithRetry(attempts = 20)
    }

    Row(Modifier.fillMaxSize().background(AppColors.Background)) {
        SideRail(
            selected = if (isMovies) RailDestination.MOVIES else RailDestination.SERIES,
            onSelect = onNavigate,
            selectedRequester = railRequester,
        )
        Column(Modifier.fillMaxSize().padding(start = 24.dp, end = AppDimens.ScreenHorizontal, top = AppDimens.ScreenVertical)) {
            Text(
                openedCategory?.displayName ?: if (isMovies) "Films" else "Séries",
                style = AppText.Display,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (categories.isEmpty()) {
                EmptyState(if (isMovies) "Aucun film dans cette playlist." else "Aucune série dans cette playlist.")
                return@Column
            }

            if (opened == null) {
                // Étape 1 : liste des catégories sur toute la largeur.
                LazyColumn(
                    state = categoryListState,
                    modifier = Modifier.fillMaxSize().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp, start = 4.dp, end = 4.dp),
                ) {
                    items(categories, key = { it.id }) { category ->
                        val isTarget = category.id == (lastCategoryId ?: categories.first().id)
                        FocusSurface(
                            onClick = {
                                lastCategoryId = category.id
                                viewModel.select(category)
                                opened = category.remoteId
                            },
                            onLongClick = { menuFor = category },
                            onMenu = { menuFor = category },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                                .then(if (isTarget) Modifier.focusRequester(categoryRequester) else Modifier),
                            focusedScale = 1.02f,
                        ) {
                            Row(
                                Modifier.fillMaxSize().padding(horizontal = 20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    (if (category.isFavorite) "★ " else "") + category.displayName,
                                    style = AppText.BodyStrong,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "${category.channelCount} ${if (isMovies) "films" else "séries"}",
                                    style = AppText.Caption,
                                )
                            }
                        }
                    }
                }
            } else {
                // Étape 2 : affiches de la catégorie ouverte sur toute la largeur (Retour = liste).
                Box(Modifier.fillMaxSize().padding(top = 12.dp)) {
                    when {
                        hasItems -> LazyVerticalGrid(
                            columns = GridCells.Adaptive(184.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(top = 12.dp, bottom = 48.dp, start = 8.dp, end = 8.dp),
                        ) {
                            items(count = pagingItems.itemCount, key = pagingItems.itemKey { it.id }) { index ->
                                val item = pagingItems[index]
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                                    if (item == null) {
                                        Box(Modifier.width(160.dp).height(290.dp))
                                    } else {
                                        PosterCard(
                                            title = item.name,
                                            imageUrl = item.icon,
                                            subtitle = item.rating?.let { "★ $it" },
                                            onClick = { onOpen(item) },
                                            modifier = if (index == 0) Modifier.focusRequester(firstItemRequester) else Modifier,
                                        )
                                    }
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
