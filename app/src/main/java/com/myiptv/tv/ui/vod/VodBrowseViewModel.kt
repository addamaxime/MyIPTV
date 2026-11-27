package com.myiptv.tv.ui.vod

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.data.repository.ContinueItem
import com.myiptv.tv.data.repository.GroupPrefsRepository
import com.myiptv.tv.data.repository.VodRepository
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.Episode
import com.myiptv.tv.ui.components.GroupActions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Pastilles de l'onglet « Films & Séries » : tout mélangé, ou un seul des deux. */
enum class BrowseMode(val label: String, val types: List<ContentType>) {
    ALL("Tout", listOf(ContentType.VOD, ContentType.SERIES)),
    MOVIES("Films", listOf(ContentType.VOD)),
    SERIES("Séries", listOf(ContentType.SERIES)),
}

/** Clé unique d'une catégorie de l'onglet (un même identifiant peut exister côté films et côté séries). */
fun Category.browseKey(): String = "${type.name}:$remoteId"

/** Onglet Films & Séries : liste pleine largeur des catégories (Tout / Films / Séries). */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class VodBrowseViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    accounts: AccountRepository,
    catalog: CatalogRepository,
    private val groupPrefs: GroupPrefsRepository,
    private val vod: VodRepository,
) : ViewModel(), GroupActions {

    val mode: StateFlow<BrowseMode> = savedStateHandle.getStateFlow(KEY_MODE, BrowseMode.ALL)

    /** Favoris d'abord (films puis séries), puis les autres groupes visibles. */
    val categories: StateFlow<List<Category>> = combine(accounts.activeAccount, mode) { account, mode -> account to mode }
        .flatMapLatest { (account, mode) ->
            if (account == null) {
                flowOf(emptyList<Category>())
            } else {
                val perType = mode.types.map { type ->
                    combine(
                        catalog.favoriteCategories(account.id, type),
                        catalog.visibleCategories(account.id, type),
                    ) { favorites, all -> favorites to all.filterNot { it.isFavorite } }
                }
                // distinctBy : les deux requêtes se mettent à jour séparément après un changement de favori.
                combine(perType) { parts -> (parts.flatMap { it.first } + parts.flatMap { it.second }).distinctBy { it.browseKey() } }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** « Continuer à regarder », limité aux types de la pastille choisie. */
    val continueWatching: StateFlow<List<ContinueItem>> = combine(accounts.activeAccount, mode) { account, mode -> account to mode }
        .flatMapLatest { (account, mode) ->
            if (account == null) {
                flowOf(emptyList())
            } else {
                vod.continueWatching(account.id).map { list -> list.filter { it.item.type in mode.types } }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun forget(entry: ContinueItem) {
        viewModelScope.launch { vod.forget(entry) }
    }

    /** Relance un épisode en cours ; null si la fiche de la série est inaccessible. */
    fun resolveEpisode(entry: ContinueItem, onResult: (Episode?) -> Unit) {
        val episodeId = entry.episodeId ?: return onResult(null)
        viewModelScope.launch {
            val episode = try {
                vod.findEpisode(entry.item, episodeId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            onResult(episode)
        }
    }

    /** Dernière catégorie focalisée ([browseKey]) : le focus y revient au retour d'une catégorie. */
    var lastFocusedKey: String? = null

    fun setMode(value: BrowseMode) {
        if (value == mode.value) return
        lastFocusedKey = null
        savedStateHandle[KEY_MODE] = value
    }

    override fun toggleFavorite(category: Category) {
        viewModelScope.launch { groupPrefs.setFavorite(category, !category.isFavorite) }
    }

    override fun hide(category: Category) {
        viewModelScope.launch { groupPrefs.setHidden(category, true) }
    }

    override fun rename(category: Category, newName: String?) {
        viewModelScope.launch { groupPrefs.rename(category, newName) }
    }

    override fun moveFavorite(category: Category, up: Boolean) {
        viewModelScope.launch { groupPrefs.moveFavorite(category, up) }
    }

    private companion object {
        const val KEY_MODE = "mode"
    }
}
