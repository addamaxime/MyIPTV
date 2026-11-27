package com.myiptv.tv.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.data.importer.RefreshManager
import com.myiptv.tv.data.importer.RefreshState
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.AppSettings
import com.myiptv.tv.data.repository.SettingsRepository
import com.myiptv.tv.domain.model.Account
import com.myiptv.tv.domain.model.BufferProfile
import com.myiptv.tv.domain.model.StreamFormat
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val refreshManager: RefreshManager,
    accounts: AccountRepository,
) : ViewModel() {

    val settings: StateFlow<AppSettings> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val account: StateFlow<Account?> =
        accounts.activeAccount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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

    fun toggleStartOnFavorite() = viewModelScope.launch {
        settingsRepository.setStartOnFavorite(!settings.value.startOnFavorite)
    }

    fun toggleSearchVod() = viewModelScope.launch {
        settingsRepository.setSearchIncludeVod(!settings.value.searchIncludeVod)
    }

    fun toggleXmltv() = viewModelScope.launch {
        settingsRepository.setXmltvEnabled(!settings.value.xmltvEnabled)
    }

    fun forceRefresh() = refreshManager.refreshActive()
}
