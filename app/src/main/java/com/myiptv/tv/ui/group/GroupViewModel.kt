package com.myiptv.tv.ui.group

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.data.repository.EpgRepository
import com.myiptv.tv.data.repository.FavoritesRepository
import com.myiptv.tv.data.repository.GroupPrefsRepository
import com.myiptv.tv.data.repository.SettingsRepository
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.domain.model.StreamSort
import com.myiptv.tv.ui.navigation.PlayContext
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class GroupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    accounts: AccountRepository,
    catalog: CatalogRepository,
    private val favorites: FavoritesRepository,
    private val groupPrefs: GroupPrefsRepository,
    private val epg: EpgRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    val type: ContentType = savedStateHandle.get<String>("type")
        ?.let { name -> ContentType.values().firstOrNull { it.name == name } } ?: ContentType.LIVE
    private val remoteId: String = savedStateHandle.get<String>("remoteId").orEmpty()

    val playContext: String = PlayContext.category(remoteId)

    /** Index de la dernière ligne focalisée (restauration du focus au retour du lecteur). */
    var lastFocusedIndex: Int = 0

    val category: StateFlow<Category?> = accounts.activeAccount
        .flatMapLatest { account -> if (account == null) flowOf<Category?>(null) else catalog.category(account.id, type, remoteId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Tri des films et séries, mémorisé dans les réglages (les chaînes gardent l'ordre du fournisseur). */
    private val sortSetting: Flow<StreamSort> = settings.settings.map { it.vodSort }.distinctUntilChanged()
    val sort: StateFlow<StreamSort> = sortSetting.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StreamSort.RATING_DESC)

    val streams: Flow<PagingData<StreamItem>> = combine(
        accounts.activeAccount,
        if (type == ContentType.LIVE) flowOf(null) else sortSetting,
    ) { account, sort -> account?.id to sort }
        .distinctUntilChanged()
        .flatMapLatest { (accountId, sort) ->
            if (accountId == null) emptyFlow<PagingData<StreamItem>>() else catalog.streamsPaged(accountId, type, remoteId, sort)
        }
        .cachedIn(viewModelScope)

    val favoriteIds: StateFlow<Set<String>> = accounts.activeAccount
        .flatMapLatest { account -> if (account == null) flowOf(emptyList<StreamItem>()) else favorites.favorites(account.id, type) }
        .map { list -> list.map { it.remoteId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** Programme en cours des chaînes déjà consultées (chargé pour la ligne focalisée). */
    private val _nowTitles = MutableStateFlow<Map<Long, String>>(emptyMap())
    val nowTitles: StateFlow<Map<Long, String>> = _nowTitles.asStateFlow()

    private val focused = MutableStateFlow<StreamItem?>(null)

    init {
        viewModelScope.launch {
            focused.filterNotNull().debounce(350).collect { item ->
                if (_nowTitles.value.containsKey(item.id)) return@collect
                val nowNext = epg.nowNext(item)
                val title = nowNext?.now?.title ?: nowNext?.next?.let { "Ensuite : ${it.title}" } ?: ""
                _nowTitles.update { it + (item.id to title) }
            }
        }
    }

    fun setSort(sort: StreamSort) {
        lastFocusedIndex = 0
        viewModelScope.launch { settings.setVodSort(sort) }
    }

    fun onFocused(item: StreamItem, index: Int) {
        lastFocusedIndex = index
        if (type == ContentType.LIVE) focused.value = item
    }

    /** Ajoute ou retire le groupe ouvert des groupes favoris. */
    fun toggleGroupFavorite() {
        val current = category.value ?: return
        viewModelScope.launch { groupPrefs.setFavorite(current, !current.isFavorite) }
    }

    fun toggleFavorite(item: StreamItem) {
        viewModelScope.launch { favorites.toggle(item) }
    }
}
