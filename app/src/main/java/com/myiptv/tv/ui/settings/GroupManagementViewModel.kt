package com.myiptv.tv.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.data.repository.GroupPrefsRepository
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.HideRule
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HiddenGroupUi(val category: Category, val rule: String?)

data class FavoriteSection(val type: ContentType, val groups: List<Category>)

/** Groupes masqués, règles de masquage par mot-clé et ordre des favoris. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupManagementViewModel @Inject constructor(
    accounts: AccountRepository,
    catalog: CatalogRepository,
    private val groupPrefs: GroupPrefsRepository,
) : ViewModel() {

    val rules: StateFlow<List<HideRule>> =
        groupPrefs.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val hiddenGroups: StateFlow<List<HiddenGroupUi>> = accounts.activeAccount
        .flatMapLatest { account ->
            if (account == null) flowOf(emptyList<Category>()) else catalog.hiddenCategories(account.id)
        }
        .let { hidden ->
            combine(hidden, groupPrefs.rules) { categories, rules ->
                categories.map { c -> HiddenGroupUi(c, rules.firstOrNull { c.normName.contains(it.normKeyword) }?.keyword) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteSections: StateFlow<List<FavoriteSection>> = accounts.activeAccount
        .flatMapLatest { account ->
            if (account == null) {
                flowOf(emptyList<FavoriteSection>())
            } else {
                combine(
                    catalog.favoriteCategories(account.id, ContentType.LIVE),
                    catalog.favoriteCategories(account.id, ContentType.VOD),
                    catalog.favoriteCategories(account.id, ContentType.SERIES),
                ) { live, vod, series ->
                    listOf(
                        FavoriteSection(ContentType.LIVE, live),
                        FavoriteSection(ContentType.VOD, vod),
                        FavoriteSection(ContentType.SERIES, series),
                    ).filter { it.groups.isNotEmpty() }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun unhide(category: Category) {
        viewModelScope.launch { groupPrefs.setHidden(category, false) }
    }

    fun addRule(keyword: String) {
        viewModelScope.launch { groupPrefs.addRule(keyword) }
    }

    fun deleteRule(rule: HideRule) {
        viewModelScope.launch { groupPrefs.deleteRule(rule.id) }
    }

    fun move(category: Category, up: Boolean) {
        viewModelScope.launch { groupPrefs.moveFavorite(category, up) }
    }

    fun removeFavorite(category: Category) {
        viewModelScope.launch { groupPrefs.setFavorite(category, false) }
    }
}
