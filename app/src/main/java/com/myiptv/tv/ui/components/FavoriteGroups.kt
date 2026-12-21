package com.myiptv.tv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.myiptv.tv.domain.model.Category

/** Clé d'un groupe dans la rangée des favoris (il figure aussi dans la liste complète). */
fun Category.favoriteKey(): String = "fg-${type.name}:$remoteId"

/** Rangée « Groupes favoris » : garde la carte sélectionnée visible quand son menu déplace ou retire le groupe. */
@Stable
class FavoriteGroupsState {
    internal val listState = LazyListState()
    internal val cardRequester = FocusRequester()

    /** Carte dont le menu a été ouvert en dernier. */
    internal var menuKey by mutableStateOf<String?>(null)
    internal var menuIndex = 0

    /** À placer sur la première ligne de la liste complète : le focus y va quand il n'y a plus de favori. */
    val fallbackRequester = FocusRequester()

    /** À appeler quand un menu est ouvert ailleurs que dans la rangée. */
    fun onOtherMenu() {
        menuKey = null
    }
}

/** À appeler à la racine de l'écran : reste actif même quand la rangée disparaît. */
@Composable
fun rememberFavoriteGroupsState(groups: List<Category>): FavoriteGroupsState {
    val state = remember { FavoriteGroupsState() }
    val keys = groups.map { it.favoriteKey() }
    LaunchedEffect(keys) {
        val index = keys.indexOf(state.menuKey ?: return@LaunchedEffect)
        when {
            index == state.menuIndex -> Unit
            index >= 0 -> {
                state.menuIndex = index
                state.listState.scrollToItem(index)
            }
            keys.isEmpty() -> {
                state.menuKey = null
                state.fallbackRequester.requestFocusWithRetry()
            }
            else -> {
                state.menuIndex = state.menuIndex.coerceAtMost(keys.lastIndex)
                state.menuKey = keys[state.menuIndex]
                state.listState.scrollToItem(state.menuIndex)
                state.cardRequester.requestFocusWithRetry()
            }
        }
    }
    return state
}

/** [cardModifier] : suivi du focus propre à l'écran, d'après la clé de la carte ([favoriteKey]). */
@Composable
fun FavoriteGroupsRow(
    groups: List<Category>,
    state: FavoriteGroupsState,
    onOpen: (Category) -> Unit,
    onMenu: (Category) -> Unit,
    cardModifier: (String) -> Modifier,
) {
    LazyRow(
        state = state.listState,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(vertical = 8.dp, horizontal = 16.dp),
    ) {
        items(groups, key = { it.favoriteKey() }) { category ->
            val key = category.favoriteKey()
            GroupCard(
                category = category,
                onClick = { onOpen(category) },
                onMenu = {
                    state.menuKey = key
                    state.menuIndex = groups.indexOf(category)
                    onMenu(category)
                },
                modifier = Modifier
                    .width(280.dp)
                    .then(if (key == state.menuKey) Modifier.focusRequester(state.cardRequester) else Modifier)
                    .then(cardModifier(key)),
            )
        }
    }
}
