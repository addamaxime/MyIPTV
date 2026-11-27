package com.myiptv.tv.ui.search

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.data.repository.SettingsRepository
import com.myiptv.tv.data.server.LocalServerHandler
import com.myiptv.tv.data.server.LocalServerManager
import com.myiptv.tv.data.server.QrCodeGenerator
import com.myiptv.tv.data.server.ServerMode
import com.myiptv.tv.data.server.ServerState
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.SearchResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class SearchFilter(val label: String, val types: Set<ContentType>) {
    ALL("Tout", setOf(ContentType.LIVE, ContentType.VOD, ContentType.SERIES)),
    LIVE("Chaînes", setOf(ContentType.LIVE)),
    VOD("Films", setOf(ContentType.VOD)),
    SERIES("Séries", setOf(ContentType.SERIES)),
}

data class SearchUi(val loading: Boolean = false, val results: List<SearchResult> = emptyList(), val searched: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    accounts: AccountRepository,
    private val catalog: CatalogRepository,
    settings: SettingsRepository,
    private val serverManager: LocalServerManager,
) : ViewModel(), LocalServerHandler {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _filter = MutableStateFlow(SearchFilter.LIVE)
    val filter: StateFlow<SearchFilter> = _filter.asStateFlow()

    /** Films et séries proposés seulement si l'option est activée dans les réglages. */
    val includeVod: StateFlow<Boolean> = settings.settings.map { it.searchIncludeVod }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    @Volatile
    private var lastResults: List<SearchResult> = emptyList()

    val ui: StateFlow<SearchUi> = combine(
        _query.debounce(DEBOUNCE_MS).distinctUntilChanged(),
        _filter,
        includeVod,
        accounts.activeAccount,
    ) { q, f, vod, account -> Request(q, if (vod) f.types else SearchFilter.LIVE.types, account?.id) }
        .distinctUntilChanged()
        .flatMapLatest { request ->
            flow {
                if (request.accountId == null || request.query.isBlank()) {
                    emit(SearchUi())
                    return@flow
                }
                emit(SearchUi(loading = true, results = lastResults, searched = true))
                val results = catalog.search(request.accountId, request.query, request.types)
                lastResults = results
                emit(SearchUi(results = results, searched = true))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUi())

    private data class Request(val query: String, val types: Set<ContentType>, val accountId: Long?)

    // ---- Saisie depuis le téléphone ----

    val serverState: StateFlow<ServerState> = serverManager.state

    val qrCode: StateFlow<ImageBitmap?> = serverManager.state
        .map { state ->
            if (state is ServerState.Running && state.mode == ServerMode.SEARCH) {
                withContext(Dispatchers.Default) { QrCodeGenerator.generate(state.url, 360).asImageBitmap() }
            } else {
                null
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _phonePanel = MutableStateFlow(false)
    val phonePanel: StateFlow<Boolean> = _phonePanel.asStateFlow()

    fun setQuery(value: String) {
        _query.value = value
    }

    fun setFilter(value: SearchFilter) {
        _filter.value = value
    }

    fun togglePhonePanel() {
        val show = !_phonePanel.value
        _phonePanel.value = show
        if (show) {
            viewModelScope.launch(Dispatchers.IO) { serverManager.start(ServerMode.SEARCH, this@SearchViewModel) }
        } else {
            serverManager.stop()
        }
    }

    /** Appelé par le mini-serveur quand on tape sur le téléphone. */
    override fun onSearch(query: String) {
        _query.value = query
    }

    fun onScreenStopped() {
        if (_phonePanel.value) {
            _phonePanel.value = false
            serverManager.stop()
        }
    }

    override fun onCleared() {
        if (_phonePanel.value) serverManager.stop()
        super.onCleared()
    }

    private companion object {
        const val DEBOUNCE_MS = 150L
    }
}
