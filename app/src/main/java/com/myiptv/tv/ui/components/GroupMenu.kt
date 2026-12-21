package com.myiptv.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.myiptv.tv.domain.model.Category

/** Actions possibles sur un groupe (bouton « ⋮ », appui long ou touche Menu). */
interface GroupActions {
    fun toggleFavorite(category: Category)
    fun hide(category: Category)
    fun rename(category: Category, newName: String?)
    fun moveFavorite(category: Category, up: Boolean)
}

@Composable
fun GroupActionsDialog(
    category: Category,
    actions: GroupActions,
    onDismiss: () -> Unit,
) {
    var renaming by remember { mutableStateOf(false) }
    if (renaming) {
        TextInputDialog(
            title = "Renommer « ${category.originalName} »",
            initialValue = category.displayName,
            confirmLabel = "Renommer",
            placeholder = category.originalName,
            onConfirm = { actions.rename(category, it) },
            onDismiss = onDismiss,
        )
        return
    }
    val options = buildList {
        add(
            DialogOption(if (category.isFavorite) "Retirer des favoris" else "Ajouter aux favoris") {
                actions.toggleFavorite(category)
            },
        )
        if (category.isFavorite) {
            add(DialogOption("Monter dans les favoris") { actions.moveFavorite(category, up = true) })
            add(DialogOption("Descendre dans les favoris") { actions.moveFavorite(category, up = false) })
        }
        add(DialogOption("Renommer") { renaming = true })
        if (category.customName != null) {
            add(DialogOption("Rétablir le nom d'origine") { actions.rename(category, null) })
        }
        add(DialogOption("Masquer ce groupe") { actions.hide(category) })
    }
    OptionsDialog(
        title = category.displayName,
        subtitle = "${category.channelCount} éléments",
        options = options,
        // « Renommer » ouvre un second dialogue : on ne ferme pas dans ce cas.
        onDismiss = { if (!renaming) onDismiss() },
    )
}
