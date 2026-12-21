@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.data.repository.ContinueItem
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.Episode
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.BackButton
import com.myiptv.tv.ui.components.DialogOption
import com.myiptv.tv.ui.components.EmptyState
import com.myiptv.tv.ui.components.FavoriteGroupsRow
import com.myiptv.tv.ui.components.FilterChip
import com.myiptv.tv.ui.components.GroupActionsDialog
import com.myiptv.tv.ui.components.GroupRow
import com.myiptv.tv.ui.components.OptionsDialog
import com.myiptv.tv.ui.components.PosterCard
import com.myiptv.tv.ui.components.SectionTitle
import com.myiptv.tv.ui.components.favoriteKey
import com.myiptv.tv.ui.components.rememberFavoriteGroupsState
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppDimens
import com.myiptv.tv.ui.theme.AppText
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Écran « Films & Séries », en plein écran : recherche propre aux films et séries, pastilles
 * Tout / Films / Séries, puis la liste des catégories. Retour ramène à l'accueil à deux blocs.
 */
@Composable
fun VodBrowseScreen(
    onBack: () -> Unit,
    onOpenCategory: (Category) -> Unit,
    onSearch: () -> Unit,
    onOpenItem: (StreamItem) -> Unit,
    onResumeMovie: (StreamItem) -> Unit,
    onResumeEpisode: (StreamItem, Episode) -> Unit,
    viewModel: VodBrowseViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val categories = ui.categories
    val favoriteCategories = ui.favoriteCategories
    val continueWatching = ui.continueWatching
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    var menuFor by remember { mutableStateOf<Category?>(null) }
    var continueMenu by remember { mutableStateOf<ContinueItem?>(null) }

    fun resume(entry: ContinueItem) {
        if (entry.episodeId == null) {
            onResumeMovie(entry.item)
        } else {
            // Fiche de la série inaccessible : on ouvre la série pour choisir l'épisode.
            viewModel.resolveEpisode(entry) { episode -> if (episode != null) onResumeEpisode(entry.item, episode) else onOpenItem(entry.item) }
        }
    }
    // Repli du focus quand la playlist n'a ni film ni série : le bouton de recherche.
    val searchRequester = remember { FocusRequester() }
    val restoreRequester = remember { FocusRequester() }

    // Élément à refocaliser : le dernier utilisé, sinon le premier groupe favori, sinon le premier « Continuer à regarder »,
    // sinon la première catégorie.
    val targetKey = viewModel.lastFocusedKey?.takeIf { key ->
        categories.any { it.browseKey() == key } || favoriteCategories.any { it.favoriteKey() == key } || continueWatching.any { "cw-${it.key}" == key }
    } ?: favoriteCategories.firstOrNull()?.favoriteKey() ?: continueWatching.firstOrNull()?.let { "cw-${it.key}" } ?: categories.firstOrNull()?.browseKey()

    fun Modifier.trackFocus(key: String): Modifier = this
        .then(if (key == targetKey) Modifier.focusRequester(restoreRequester) else Modifier)
        .onFocusChanged { if (it.isFocused || it.hasFocus) viewModel.lastFocusedKey = key }

    val listState = rememberLazyListState()
    val favoriteRow = rememberFavoriteGroupsState(favoriteCategories)
    val scope = rememberCoroutineScope()

    LaunchedEffect(ui.loaded, targetKey != null) {
        if (!ui.loaded) return@LaunchedEffect
        if (targetKey != null) restoreRequester.requestFocusWithRetry() else searchRequester.requestFocusWithRetry()
    }

    Box(Modifier.fillMaxSize().background(AppColors.Background)) {
        Column(Modifier.fillMaxSize().padding(start = AppDimens.ScreenHorizontal, end = AppDimens.ScreenHorizontal, top = AppDimens.ScreenVertical)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                BackButton("Accueil", onClick = onBack)
                Text("Films & Séries", style = AppText.Display, maxLines = 1, modifier = Modifier.weight(1f))
                ActionButton("Rechercher un film ou une série", onClick = onSearch, icon = Icons.Filled.Search, modifier = Modifier.focusRequester(searchRequester))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)) {
                BrowseMode.values().forEach { m ->
                    FilterChip(m.label, selected = m == mode) {
                        viewModel.setMode(m)
                        scope.launch { listState.scrollToItem(0) }
                    }
                }
            }

            if (!ui.loaded) return@Column
            // Tous les groupes peuvent être masqués : « Continuer à regarder » reste alors accessible.
            if (categories.isEmpty() && continueWatching.isEmpty()) {
                EmptyState(
                    when (mode) {
                        BrowseMode.ALL -> "Aucun film ni série dans cette playlist."
                        BrowseMode.MOVIES -> "Aucun film dans cette playlist."
                        BrowseMode.SERIES -> "Aucune série dans cette playlist."
                    },
                )
                return@Column
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
            ) {
                // Toujours présent : en haut de liste, une rangée ajoutée apparaît dessous au lieu de rester cachée au-dessus.
                item(key = "top") { Spacer(Modifier.height(1.dp)) }
                if (favoriteCategories.isNotEmpty()) {
                    item(key = "fav-title") { SectionTitle("Groupes favoris") }
                    item(key = "fav-row") {
                        FavoriteGroupsRow(
                            groups = favoriteCategories,
                            state = favoriteRow,
                            onOpen = onOpenCategory,
                            onMenu = { menuFor = it },
                            cardModifier = { key -> Modifier.trackFocus(key) },
                        )
                    }
                }
                if (continueWatching.isNotEmpty()) {
                    item(key = "cw-title") { SectionTitle("Continuer à regarder") }
                    item(key = "cw-row") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 16.dp)) {
                            items(continueWatching, key = { "cw-${it.key}" }) { entry ->
                                val key = "cw-${entry.key}"
                                val percent = (entry.point.fraction * 100).roundToInt()
                                PosterCard(
                                    title = entry.item.name,
                                    imageUrl = entry.item.icon,
                                    subtitle = (if (entry.episodeId != null) "Épisode en cours" else "Film") + " · $percent %",
                                    onClick = { resume(entry) },
                                    onLongClick = { continueMenu = entry },
                                    modifier = Modifier.trackFocus(key),
                                )
                            }
                        }
                    }
                }
                if (categories.isNotEmpty()) item(key = "cat-title") { SectionTitle("Tous les groupes (${categories.size})") }
                items(categories, key = { it.browseKey() }) { category ->
                    val key = category.browseKey()
                    GroupRow(
                        category = category,
                        onClick = { onOpenCategory(category) },
                        onMenu = {
                            favoriteRow.onOtherMenu()
                            menuFor = category
                        },
                        modifier = Modifier
                            .padding(vertical = 4.dp)
                            .then(if (key == categories.first().browseKey()) Modifier.focusRequester(favoriteRow.fallbackRequester) else Modifier)
                            .trackFocus(key),
                    )
                }
            }
        }
    }

    menuFor?.let { category ->
        GroupActionsDialog(category = category, actions = viewModel, onDismiss = { menuFor = null })
    }
    continueMenu?.let { entry ->
        OptionsDialog(
            title = entry.item.name,
            options = listOf(
                DialogOption("Reprendre") { resume(entry) },
                DialogOption(if (entry.episodeId != null) "Ouvrir la série" else "Ouvrir la fiche") { onOpenItem(entry.item) },
                DialogOption("Retirer de l'historique") { viewModel.forget(entry) },
            ),
            onDismiss = { continueMenu = null },
        )
    }
}
