@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.home

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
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
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.data.importer.RefreshState
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.AppIcon
import com.myiptv.tv.ui.components.ChannelCard
import com.myiptv.tv.ui.components.DialogOption
import com.myiptv.tv.ui.components.EmptyState
import com.myiptv.tv.ui.components.FocusSurface
import com.myiptv.tv.ui.components.GroupActionsDialog
import com.myiptv.tv.ui.components.GroupCard
import com.myiptv.tv.ui.components.LoadingIndicator
import com.myiptv.tv.ui.components.OptionsDialog
import com.myiptv.tv.ui.components.ProgressBar
import com.myiptv.tv.ui.components.RailDestination
import com.myiptv.tv.ui.components.SectionTitle
import com.myiptv.tv.ui.components.SideRail
import com.myiptv.tv.ui.components.StatusChip
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.navigation.PlayContext
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppDimens
import com.myiptv.tv.ui.theme.AppText

@Composable
fun HomeScreen(
    onNavigate: (RailDestination) -> Unit,
    onOpenGroup: (Category) -> Unit,
    onPlay: (StreamItem, String) -> Unit,
    onAddAccount: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val refresh by viewModel.refreshState.collectAsStateWithLifecycle()
    var groupMenu by remember { mutableStateOf<Category?>(null) }
    var channelMenu by remember { mutableStateOf<StreamItem?>(null) }

    val railRequester = remember { FocusRequester() }
    val restoreRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    // Carte à refocaliser : la dernière utilisée, sinon la première de l'écran.
    val targetKey = remember(ui.loaded) { viewModel.lastFocusedKey ?: firstKey(ui) }
    fun Modifier.trackFocus(key: String): Modifier = this
        .then(if (key == targetKey) Modifier.focusRequester(restoreRequester) else Modifier)
        .onFocusChanged { if (it.isFocused || it.hasFocus) viewModel.lastFocusedKey = key }

    LaunchedEffect(ui.loaded) {
        if (ui.loaded && !restoreRequester.requestFocusWithRetry()) railRequester.requestFocusWithRetry()
    }

    // Signal « affichage complet » pour les mesures de démarrage (Macrobenchmark).
    ReportDrawnWhen { ui.loaded }

    val allGroups = remember(ui.groupRows) { ui.groupRows.flatten() }
    val favoriteIds = remember(ui.favoriteChannels) { ui.favoriteChannels.mapTo(HashSet()) { it.remoteId } }

    Row(Modifier.fillMaxSize().background(AppColors.Background)) {
        SideRail(selected = RailDestination.LIVE, onSelect = onNavigate, selectedRequester = railRequester)

        if (ui.loaded && ui.account == null) {
            Column(Modifier.fillMaxSize().padding(48.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Aucun compte configuré", style = AppText.Title)
                ActionButton("Ajouter un compte", onClick = onAddAccount, icon = Icons.Filled.Add, primary = true)
            }
            return@Row
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 32.dp, end = AppDimens.ScreenHorizontal, top = AppDimens.ScreenVertical, bottom = 48.dp),
        ) {
            item(key = "header") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("TV en direct", style = AppText.Display, modifier = Modifier.weight(1f))
                    ui.account?.let { StatusChip(it.name) }
                }
                RefreshBanner(refresh)
            }

            if (ui.favoriteGroups.isNotEmpty()) {
                item(key = "fav-groups-title") { SectionTitle("Groupes favoris") }
                item(key = "fav-groups") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                        items(ui.favoriteGroups, key = { "fg-${it.id}" }) { category ->
                            GroupCard(
                                category = category,
                                onClick = { onOpenGroup(category) },
                                onMenu = { groupMenu = category },
                                modifier = Modifier.width(280.dp).trackFocus("fg-${category.id}"),
                            )
                        }
                    }
                }
            }

            if (ui.favoriteChannels.isNotEmpty()) {
                item(key = "fav-channels-title") { SectionTitle("Chaînes favorites") }
                item(key = "fav-channels") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                        items(ui.favoriteChannels, key = { "fc-${it.id}" }) { item ->
                            ChannelCard(
                                item = item,
                                onClick = { onPlay(item, PlayContext.FAVORITES) },
                                onLongClick = { channelMenu = item },
                                modifier = Modifier.trackFocus("fc-${item.id}"),
                            )
                        }
                    }
                }
            }

            if (ui.recents.isNotEmpty()) {
                item(key = "recents-title") { SectionTitle("Récents") }
                item(key = "recents") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                        items(ui.recents, key = { "rc-${it.id}" }) { item ->
                            ChannelCard(
                                item = item,
                                onClick = { onPlay(item, PlayContext.RECENTS) },
                                onLongClick = { channelMenu = item },
                                modifier = Modifier.trackFocus("rc-${item.id}"),
                            )
                        }
                    }
                }
            }

            item(key = "groups-title") { SectionTitle("Tous les groupes (${ui.groupCount})") }
            if (ui.groupRows.isEmpty()) {
                item(key = "groups-empty") {
                    if (!ui.loaded || refresh is RefreshState.Running) {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    } else {
                        EmptyState("Aucun groupe. Forcez un rafraîchissement depuis les réglages.")
                    }
                }
            }
            items(allGroups, key = { "g-${it.id}" }) { category ->
                GroupListItem(
                    category = category,
                    onClick = { onOpenGroup(category) },
                    onMenu = { groupMenu = category },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp, horizontal = 4.dp)
                        .trackFocus("g-${category.id}"),
                )
            }
        }
    }

    groupMenu?.let { category ->
        GroupActionsDialog(category = category, actions = viewModel, onDismiss = { groupMenu = null })
    }
    channelMenu?.let { item ->
        val isFavorite = item.remoteId in favoriteIds
        OptionsDialog(
            title = item.name,
            options = listOf(
                DialogOption("Regarder") { onPlay(item, PlayContext.category(item.categoryRemoteId)) },
                DialogOption(if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris") {
                    viewModel.toggleChannelFavorite(item)
                },
            ),
            onDismiss = { channelMenu = null },
        )
    }
}

/** Ligne de la liste « Tous les groupes » : nom à gauche, nombre de chaînes à droite. */
@Composable
private fun GroupListItem(
    category: Category,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusSurface(
        onClick = onClick,
        onLongClick = onMenu,
        onMenu = onMenu,
        focusedScale = 1.02f,
        modifier = modifier.height(60.dp),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (category.isFavorite) {
                AppIcon(Icons.Filled.Star, tint = AppColors.Favorite, size = 20.dp)
                Spacer(Modifier.width(12.dp))
            }
            Text(
                category.displayName,
                style = AppText.BodyStrong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("${category.channelCount} chaînes", style = AppText.Caption)
        }
    }
}

@Composable
private fun RefreshBanner(state: RefreshState) {
    when (state) {
        is RefreshState.Running -> Column(Modifier.padding(top = 8.dp)) {
            Text(
                "Mise à jour de la playlist : ${state.step}${if (state.count > 0) " (${state.count})" else ""}",
                style = AppText.Caption,
            )
            ProgressBar(state.fraction, Modifier.width(360.dp).padding(top = 6.dp))
        }
        is RefreshState.Failed -> Text(
            "Mise à jour impossible : ${state.message} (données locales affichées)",
            style = AppText.Caption,
            color = AppColors.Error,
            modifier = Modifier.padding(top = 8.dp),
        )
        else -> Unit
    }
}

private fun firstKey(ui: HomeUi): String? = when {
    ui.favoriteGroups.isNotEmpty() -> "fg-${ui.favoriteGroups.first().id}"
    ui.favoriteChannels.isNotEmpty() -> "fc-${ui.favoriteChannels.first().id}"
    ui.recents.isNotEmpty() -> "rc-${ui.recents.first().id}"
    ui.groupRows.isNotEmpty() -> "g-${ui.groupRows.first().first().id}"
    else -> null
}
