package com.myiptv.tv.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.data.importer.RefreshManager
import com.myiptv.tv.data.importer.RefreshState
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.data.repository.ChannelGuide
import com.myiptv.tv.data.repository.EpgRepository
import com.myiptv.tv.data.repository.FavoritesRepository
import com.myiptv.tv.data.repository.GroupPrefsRepository
import com.myiptv.tv.domain.model.Account
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.components.GroupActions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUi(
    val loaded: Boolean = false,
    val account: Account? = null,
    val favoriteGroups: List<Category> = emptyList(),
    val favoriteChannels: List<StreamItem> = emptyList(),
    val recents: List<StreamItem> = emptyList(),
    /** Tous les groupes visibles, affichés en liste. */
    val groups: List<Category> = emptyList(),
    val groupCount: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    accounts: AccountRepository,
    catalog: CatalogRepository,
    private val groupPrefs: GroupPrefsRepository,
    private val favorites: FavoritesRepository,
    refreshManager: RefreshManager,
    epg: EpgRepository,
) : ViewModel(), GroupActions {

    /** Programme en cours des chaînes affichées. */
    val guide: ChannelGuide = epg

    /** Clé de la dernière carte focalisée, pour restaurer le focus au retour. */
    var lastFocusedKey: String? = null

    val refreshState: StateFlow<RefreshState> = refreshManager.state

    val ui: StateFlow<HomeUi> = accounts.activeAccount
        .flatMapLatest { account ->
            if (account == null) {
                flowOf(HomeUi(loaded = true))
            } else {
                combine(
                    catalog.favoriteCategories(account.id, ContentType.LIVE),
                    favorites.favorites(account.id, ContentType.LIVE),
                    favorites.recents(account.id, ContentType.LIVE),
                    catalog.visibleCategories(account.id, ContentType.LIVE),
                ) { favoriteGroups, favoriteChannels, recents, groups ->
                    HomeUi(
                        loaded = true,
                        account = account,
                        favoriteGroups = favoriteGroups,
                        favoriteChannels = favoriteChannels,
                        recents = recents,
                        groups = groups,
                        groupCount = groups.size,
                    )
                }
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUi())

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

    fun toggleChannelFavorite(item: StreamItem) {
        viewModelScope.launch { favorites.toggle(item) }
    }

    fun removeRecent(item: StreamItem) {
        viewModelScope.launch { favorites.removeRecent(item) }
    }
}
