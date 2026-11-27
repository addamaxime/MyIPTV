package com.myiptv.tv.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.core.log.LogSanitizer
import com.myiptv.tv.data.importer.RefreshManager
import com.myiptv.tv.data.importer.RefreshState
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.domain.model.Account
import com.myiptv.tv.domain.model.ContentType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ContentCounts(val live: Int = 0, val vod: Int = 0, val series: Int = 0)

/** Écrans « Compte » (infos d'abonnement) et « Comptes » (liste, activation, suppression). */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val accounts: AccountRepository,
    catalog: CatalogRepository,
    private val refreshManager: RefreshManager,
) : ViewModel() {

    val allAccounts: StateFlow<List<Account>> =
        accounts.accounts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val active: StateFlow<Account?> =
        accounts.activeAccount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val counts: StateFlow<ContentCounts> = accounts.activeAccount
        .flatMapLatest { account ->
            if (account == null) {
                flowOf(ContentCounts())
            } else {
                combine(
                    catalog.count(account.id, ContentType.LIVE),
                    catalog.count(account.id, ContentType.VOD),
                    catalog.count(account.id, ContentType.SERIES),
                ) { live, vod, series -> ContentCounts(live, vod, series) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContentCounts())

    val refreshState: StateFlow<RefreshState> = refreshManager.state

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Interroge le serveur pour mettre à jour statut, expiration et connexions. */
    fun refreshStatus() {
        val account = active.value ?: return
        viewModelScope.launch {
            _message.value = "Interrogation du serveur…"
            _message.value = try {
                if (accounts.refreshStatus(account.id) == null) "Informations non disponibles pour une playlist M3U." else "Informations mises à jour."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogSanitizer.sanitize(e.message ?: "Erreur")
            }
        }
    }

    fun refreshPlaylist() {
        active.value?.let { refreshManager.refresh(it.id) }
    }

    fun activate(account: Account) {
        viewModelScope.launch {
            accounts.setActive(account.id)
            if (account.lastRefreshAt == 0L) refreshManager.refresh(account.id) else refreshManager.refreshIfStale()
        }
    }

    fun delete(account: Account) {
        viewModelScope.launch { accounts.delete(account.id) }
    }
}
