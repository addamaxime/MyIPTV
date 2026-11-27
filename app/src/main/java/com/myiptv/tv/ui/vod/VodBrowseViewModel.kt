package com.myiptv.tv.ui.vod

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.data.repository.GroupPrefsRepository
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.components.GroupActions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Navigation Films ou Séries : catégories à gauche, grille d'affiches paginée à droite. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class VodBrowseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    accounts: AccountRepository,
    catalog: CatalogRepository,
    private val groupPrefs: GroupPrefsRepository,
) : ViewModel(), GroupActions {

    val type: ContentType = savedStateHandle.get<String>("type")
        ?.let { name -> ContentType.values().firstOrNull { it.name == name } } ?: ContentType.VOD

    /** Favoris d'abord, puis les autres groupes visibles. */
    val categories: StateFlow<List<Category>> = accounts.activeAccount
        .flatMapLatest { account ->
            if (account == null) {
                flowOf(emptyList<Category>())
            } else {
                combine(
                    catalog.favoriteCategories(account.id, type),
                    catalog.visibleCategories(account.id, type),
                ) { favorites, all -> favorites + all.filterNot { it.isFavorite } }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selected = MutableStateFlow<String?>(null)
    val selected: StateFlow<String?> = _selected.asStateFlow()

    private data class Selection(val accountId: Long, val categoryRemoteId: String)

    val items: Flow<PagingData<StreamItem>> = combine(
        accounts.activeAccount,
        _selected.debounce(250),
        categories,
    ) { account, selected, categories ->
        val remoteId = selected ?: categories.firstOrNull()?.remoteId
        if (account == null || remoteId == null) null else Selection(account.id, remoteId)
    }
        .distinctUntilChanged()
        .flatMapLatest { selection ->
            if (selection == null) emptyFlow<PagingData<StreamItem>>() else catalog.streamsPaged(selection.accountId, type, selection.categoryRemoteId)
        }
        .cachedIn(viewModelScope)

    fun select(category: Category) {
        _selected.value = category.remoteId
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
}
