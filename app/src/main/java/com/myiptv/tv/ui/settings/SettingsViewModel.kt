package com.myiptv.tv.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.data.importer.RefreshManager
import com.myiptv.tv.data.importer.RefreshState
import com.myiptv.tv.data.fake.DemoXtreamServer
import com.myiptv.tv.data.repository.AccountInput
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.FavoritesRepository
import com.myiptv.tv.data.repository.GroupPrefsRepository
import com.myiptv.tv.data.repository.AppSettings
import com.myiptv.tv.data.repository.SettingsRepository
import com.myiptv.tv.domain.model.Account
import com.myiptv.tv.domain.model.BufferProfile
import com.myiptv.tv.domain.model.StreamFormat
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val refreshManager: RefreshManager,
    private val accountRepository: AccountRepository,
    private val favorites: FavoritesRepository,
    private val groupPrefs: GroupPrefsRepository,
) : ViewModel() {

    val settings: StateFlow<AppSettings> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val account: StateFlow<Account?> =
        accountRepository.activeAccount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val refreshState: StateFlow<RefreshState> = refreshManager.state

    fun toggleStreamFormat() = viewModelScope.launch {
        val next = if (settings.value.streamFormat == StreamFormat.TS) StreamFormat.HLS else StreamFormat.TS
        settingsRepository.setStreamFormat(next)
    }

    fun cycleBuffer() = viewModelScope.launch {
        val values = BufferProfile.values()
        val next = values[(settings.value.bufferProfile.ordinal + 1) % values.size]
        settingsRepository.setBufferProfile(next)
    }

    fun setAudioLanguage(code: String) = viewModelScope.launch { settingsRepository.setAudioLanguage(code) }

    fun setSubtitles(code: String) = viewModelScope.launch { settingsRepository.setSubtitles(code) }

    fun toggleStartOnFavorite() = viewModelScope.launch {
        settingsRepository.setStartOnFavorite(!settings.value.startOnFavorite)
    }

    fun toggleXmltv() = viewModelScope.launch {
        settingsRepository.setXmltvEnabled(!settings.value.xmltvEnabled)
    }

    fun forceRefresh() = refreshManager.refreshActive()

    private val _dataMessage = MutableStateFlow<String?>(null)
    val dataMessage: StateFlow<String?> = _dataMessage.asStateFlow()

    /** Groupes favoris + chaînes, films et séries favoris du compte actif. */
    fun clearAllFavorites() = viewModelScope.launch {
        val accountId = account.value?.id ?: return@launch
        favorites.clearFavorites(accountId)
        groupPrefs.clearFavorites(accountId)
        _dataMessage.value = "Favoris supprimés."
    }

    fun clearRecents() = viewModelScope.launch {
        val accountId = account.value?.id ?: return@launch
        favorites.clearRecents(accountId)
        _dataMessage.value = "Historique des chaînes supprimé."
    }

    private val _demoMessage = MutableStateFlow<String?>(null)
    val demoMessage: StateFlow<String?> = _demoMessage.asStateFlow()

    /** Build debug : ajoute un compte relié au faux serveur Xtream local (données fictives). */
    fun addDemoAccount() {
        viewModelScope.launch {
            _demoMessage.value = "Connexion au faux serveur…"
            _demoMessage.value = try {
                val test = accountRepository.testConnection(
                    AccountInput.Xtream(DemoXtreamServer.SERVER_URL, DemoXtreamServer.USERNAME, DemoXtreamServer.PASSWORD),
                )
                val id = accountRepository.save(test, "Démo (données fictives)")
                refreshManager.refresh(id)
                "Compte de démo ajouté : ${test.message}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Échec : ${e.message}"
            }
        }
    }
}
