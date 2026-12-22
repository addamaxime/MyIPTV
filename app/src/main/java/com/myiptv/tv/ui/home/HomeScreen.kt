@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.data.importer.RefreshState
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.BackButton
import com.myiptv.tv.ui.components.ChannelCard
import com.myiptv.tv.ui.components.DialogOption
import com.myiptv.tv.ui.components.EmptyState
import com.myiptv.tv.ui.components.GroupActionsDialog
import com.myiptv.tv.ui.components.GroupRow
import com.myiptv.tv.ui.components.LoadingIndicator
import com.myiptv.tv.ui.components.OptionsDialog
import com.myiptv.tv.ui.components.ProgressBar
import com.myiptv.tv.ui.components.SectionTitle
import com.myiptv.tv.ui.components.StatusChip
import com.myiptv.tv.ui.components.favoriteKey
import com.myiptv.tv.ui.components.rememberFavoriteFocus
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.components.restoreFocusIn
import com.myiptv.tv.ui.navigation.PlayContext
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppDimens
import com.myiptv.tv.ui.theme.AppText

/** Écran « Chaînes » (TV en direct), en plein écran : Retour ramène à l'accueil à deux blocs. */
@Composable
fun HomeScreen(
    onBack: () -> Unit,
    onOpenGroup: (Category) -> Unit,
    onPlay: (StreamItem, String) -> Unit,
    onAddAccount: () -> Unit,
    onSearch: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val refresh by viewModel.refreshState.collectAsStateWithLifecycle()
    var groupMenu by remember { mutableStateOf<Category?>(null) }
    var channelMenu by remember { mutableStateOf<StreamItem?>(null) }
    // Menu ouvert depuis la ligne « Récents » : propose aussi de retirer la chaîne de l'historique.
    var channelMenuFromRecents by remember { mutableStateOf(false) }

    // Repli du focus quand aucune carte n'est disponible : le bouton du haut de l'écran.
    val topRequester = remember { FocusRequester() }
    val restoreRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val favoriteFocus = rememberFavoriteFocus(ui.favoriteGroups, ui.groups.firstOrNull()?.let { "g-${it.id}" }) { viewModel.lastFocusedKey }

    // Carte à refocaliser : la dernière utilisée, sinon la première de l'écran.
    val targetKey = remember(ui.loaded) {
        val keys = focusKeys(ui)
        val last = viewModel.lastFocusedKey
        when {
            last in keys -> last
            // Favori retiré entre-temps : on reste en haut de la liste des groupes.
            last?.startsWith("fg-") == true -> ui.favoriteGroups.firstOrNull()?.favoriteKey() ?: ui.groups.firstOrNull()?.let { "g-${it.id}" }
            else -> keys.firstOrNull()
        }
    }
    fun Modifier.trackFocus(key: String): Modifier = this
        .then(if (key == targetKey) Modifier.focusRequester(restoreRequester) else Modifier)
        .onFocusChanged { if (it.isFocused || it.hasFocus) viewModel.lastFocusedKey = key }

    val groupRow: @Composable (Category, String) -> Unit = { category, key ->
        GroupRow(
            category = category,
            onClick = { onOpenGroup(category) },
            onMenu = { groupMenu = category },
            modifier = Modifier.padding(vertical = 4.dp, horizontal = 4.dp).then(favoriteFocus.modifier(key)).trackFocus(key),
        )
    }

    LaunchedEffect(ui.loaded) {
        if (!ui.loaded) return@LaunchedEffect
        // Position du titre « Tous les groupes » : après l'en-tête et les rangées présentes (titre + cartes).
        val groupsIndex = 1 + 2 * listOf(ui.favoriteChannels, ui.recents).count { it.isNotEmpty() }
        if (!restoreRequester.restoreFocusIn(listState, groupsIndex)) topRequester.requestFocusWithRetry()
    }

    val favoriteIds = remember(ui.favoriteChannels) { ui.favoriteChannels.mapTo(HashSet()) { it.remoteId } }

    Box(Modifier.fillMaxSize().background(AppColors.Background)) {
        if (ui.loaded && ui.account == null) {
            Column(Modifier.fillMaxSize().padding(48.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                BackButton("Accueil", onClick = onBack)
                Text("Aucun compte configuré", style = AppText.Title)
                ActionButton("Ajouter un compte", onClick = onAddAccount, icon = Icons.Filled.Add, primary = true, modifier = Modifier.focusRequester(topRequester))
            }
            return@Box
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = AppDimens.ScreenHorizontal, end = AppDimens.ScreenHorizontal, top = AppDimens.ScreenVertical, bottom = 48.dp),
        ) {
            item(key = "header") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    BackButton("Accueil", onClick = onBack)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Chaînes", style = AppText.Display, maxLines = 1)
                        ui.account?.let { StatusChip(it.name) }
                    }
                    ActionButton("Rechercher une chaîne", onClick = onSearch, icon = Icons.Filled.Search, modifier = Modifier.focusRequester(topRequester))
                }
                RefreshBanner(refresh)
            }

            if (ui.favoriteChannels.isNotEmpty()) {
                item(key = "fav-channels-title") { SectionTitle("Chaînes favorites") }
                item(key = "fav-channels") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 16.dp)) {
                        items(ui.favoriteChannels, key = { "fc-${it.id}" }) { item ->
                            ChannelCard(
                                item = item,
                                guide = viewModel.guide,
                                onClick = { onPlay(item, PlayContext.FAVORITES) },
                                onMenu = {
                                    channelMenuFromRecents = false
                                    channelMenu = item
                                },
                                modifier = Modifier.trackFocus("fc-${item.id}"),
                            )
                        }
                    }
                }
            }

            if (ui.recents.isNotEmpty()) {
                item(key = "recents-title") { SectionTitle("Récents") }
                item(key = "recents") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 16.dp)) {
                        items(ui.recents, key = { "rc-${it.id}" }) { item ->
                            ChannelCard(
                                item = item,
                                guide = viewModel.guide,
                                onClick = { onPlay(item, PlayContext.RECENTS) },
                                onMenu = {
                                    channelMenuFromRecents = true
                                    channelMenu = item
                                },
                                modifier = Modifier.trackFocus("rc-${item.id}"),
                            )
                        }
                    }
                }
            }

            item(key = "groups-title") { SectionTitle("Tous les groupes (${ui.groupCount})") }
            if (ui.groups.isEmpty()) {
                item(key = "groups-empty") {
                    if (!ui.loaded || refresh is RefreshState.Running) {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    } else {
                        EmptyState("Aucun groupe. Forcez un rafraîchissement depuis les réglages.")
                    }
                }
            }
            // Les favoris d'abord, puis tous les groupes à leur position normale (favoris compris).
            items(ui.favoriteGroups, key = { it.favoriteKey() }) { category -> groupRow(category, category.favoriteKey()) }
            items(ui.groups, key = { "g-${it.id}" }) { category -> groupRow(category, "g-${category.id}") }
        }
    }

    groupMenu?.let { category ->
        GroupActionsDialog(category = category, actions = viewModel, onDismiss = { groupMenu = null })
    }
    channelMenu?.let { item ->
        val isFavorite = item.remoteId in favoriteIds
        OptionsDialog(
            title = item.name,
            options = listOfNotNull(
                DialogOption("Regarder") { onPlay(item, PlayContext.category(item.categoryRemoteId)) },
                DialogOption(if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris") {
                    viewModel.toggleChannelFavorite(item)
                },
                if (channelMenuFromRecents) DialogOption("Retirer des récents") { viewModel.removeRecent(item) } else null,
            ),
            onDismiss = { channelMenu = null },
        )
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

/** Clés des éléments sélectionnables, dans l'ordre de l'écran. */
private fun focusKeys(ui: HomeUi): List<String> =
    ui.favoriteChannels.map { "fc-${it.id}" } + ui.recents.map { "rc-${it.id}" } +
        ui.favoriteGroups.map { it.favoriteKey() } + ui.groups.map { "g-${it.id}" }
