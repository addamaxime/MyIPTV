@file:OptIn(ExperimentalFoundationApi::class)

package com.myiptv.tv.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import com.myiptv.tv.domain.model.Category

/** Clé d'un groupe favori en tête de liste : le même groupe figure aussi à sa position normale. */
fun Category.favoriteKey(): String = "fg-${type.name}:$remoteId"

/** Garde la ligne sélectionnée visible et focalisée quand les favoris changent au-dessus ou autour d'elle. */
@Stable
class FavoriteFocus {
    /** Nouveaux objets à chaque demande : ils ne visent rien tant que la bonne ligne n'est pas recomposée. */
    internal class Request(val key: String) {
        val focus = FocusRequester()
        val bringIntoView = BringIntoViewRequester()
    }

    internal var request by mutableStateOf<Request?>(null)
    internal var keys: List<String>? = null

    /** À poser sur chaque ligne de groupe, favorite ou non. */
    fun modifier(key: String): Modifier {
        val current = request?.takeIf { it.key == key } ?: return Modifier
        return Modifier.bringIntoViewRequester(current.bringIntoView).focusRequester(current.focus)
    }
}

/** [lastFocusedKey] : dernière ligne sélectionnée ; [firstGroupKey] : repli quand il n'y a plus de favori. */
@Composable
fun rememberFavoriteFocus(favorites: List<Category>, firstGroupKey: String?, lastFocusedKey: () -> String?): FavoriteFocus {
    val state = remember { FavoriteFocus() }
    val keys = favorites.map { it.favoriteKey() }
    LaunchedEffect(keys) {
        val previous = state.keys
        state.keys = keys
        if (previous == null) return@LaunchedEffect
        val last = lastFocusedKey()
        val before = previous.indexOf(last)
        val after = keys.indexOf(last)
        val target = when {
            // Autre ligne : toujours là, mais un favori ajouté plus haut a pu la pousser hors de l'écran.
            after >= 0 || before < 0 -> last
            keys.isNotEmpty() -> keys[before.coerceAtMost(keys.lastIndex)]
            else -> firstGroupKey
        } ?: return@LaunchedEffect
        val request = FavoriteFocus.Request(target)
        state.request = request
        if (request.focus.requestFocusWithRetry()) request.bringIntoView.bringIntoView()
    }
    return state
}

/**
 * Focus au retour sur l'écran. La ligne visée peut ne pas être composée à la position restaurée (favori
 * retiré depuis le groupe) : on remonte alors à la liste des groupes ([groupsIndex]), puis en haut.
 */
suspend fun FocusRequester.restoreFocusIn(listState: LazyListState, groupsIndex: Int): Boolean {
    if (requestFocusWithRetry()) return true
    for (index in listOf(groupsIndex, 0)) {
        listState.scrollToItem(index)
        if (requestFocusWithRetry()) return true
    }
    return false
}
