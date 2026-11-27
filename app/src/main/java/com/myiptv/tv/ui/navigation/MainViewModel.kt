package com.myiptv.tv.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.data.importer.RefreshManager
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.data.repository.SettingsRepository
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.ContentType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface StartState {
    data object Loading : StartState
    data class Ready(val hasAccount: Boolean, val startGroup: Category?) : StartState
}

/**
 * Décide de l'écran de départ à partir de la base locale uniquement (jamais du réseau),
 * puis lance un rafraîchissement en arrière-plan si les données ont plus de 12 h.
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    private val accounts: AccountRepository,
    private val catalog: CatalogRepository,
    private val settings: SettingsRepository,
    private val refreshManager: RefreshManager,
) : ViewModel() {

    private val _start = MutableStateFlow<StartState>(StartState.Loading)
    val start: StateFlow<StartState> = _start.asStateFlow()

    init {
        viewModelScope.launch {
            val account = accounts.getActive()
            val startGroup = if (account != null && settings.current().startOnFavorite) {
                catalog.firstFavoriteCategory(account.id, ContentType.LIVE)
            } else {
                null
            }
            _start.value = StartState.Ready(hasAccount = account != null, startGroup = startGroup)
            refreshManager.refreshIfStale()
        }
    }
}
