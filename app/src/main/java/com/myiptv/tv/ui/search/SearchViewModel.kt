package com.myiptv.tv.ui.search

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.data.repository.ChannelGuide
import com.myiptv.tv.data.repository.EpgRepository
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Filtres de la recherche « Films & Séries ». */
enum class SearchFilter(val label: String, val types: Set<ContentType>) {
    ALL("Tout", setOf(ContentType.VOD, ContentType.SERIES)),
    VOD("Films", setOf(ContentType.VOD)),
    SERIES("Séries", setOf(ContentType.SERIES)),
}

/** [query] : texte auquel correspondent [results] (celui d'avant pendant un chargement). */
data class SearchUi(val query: String = "", val loading: Boolean = false, val results: List<SearchResult> = emptyList(), val searched: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    accounts: AccountRepository,
    private val catalog: CatalogRepository,
    private val serverManager: LocalServerManager,
    epg: EpgRepository,
) : ViewModel(), LocalServerHandler {

    /** Programme en cours des chaînes trouvées. */
    val guide: ChannelGuide = epg

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** Onglet d'origine : chaînes en direct, ou films et séries. */
    private val scope: ContentType = savedStateHandle.get<String>("scope")
        ?.let { name -> ContentType.values().firstOrNull { it.name == name } } ?: ContentType.LIVE
    val isVod: Boolean = scope != ContentType.LIVE

    /** Groupe auquel la recherche est limitée (son type est alors [scope]), ou null pour tout l'onglet. */
    private val groupId: String? = savedStateHandle.get<String>("group")
    val inGroup: Boolean = groupId != null

    val groupName: StateFlow<String> = accounts.activeAccount
        .flatMapLatest { account -> if (account == null || groupId == null) flowOf(null) else catalog.category(account.id, scope, groupId) }
        .map { it?.displayName.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    private val _filter = MutableStateFlow(SearchFilter.ALL)
    val filter: StateFlow<SearchFilter> = _filter.asStateFlow()

    @Volatile
    private var last = SearchUi()

    val ui: StateFlow<SearchUi> = combine(
        _query.debounce(DEBOUNCE_MS).distinctUntilChanged(),
        _filter,
        accounts.activeAccount,
    ) { q, f, account -> Request(q, if (isVod && !inGroup) f.types else setOf(scope), account?.id) }
        .distinctUntilChanged()
        .flatMapLatest { request ->
            flow {
                if (request.accountId == null || request.query.isBlank()) {
                    emit(SearchUi(query = request.query))
                    return@flow
                }
                emit(last.copy(loading = true, searched = true))
                val results = catalog.search(request.accountId, request.query, request.types, groupId)
                last = SearchUi(query = request.query, results = results, searched = true)
                emit(last)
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

    /** Attend la fin de la recherche du texte actuel ; vrai s'il y a des résultats. */
    suspend fun awaitResults(): Boolean {
        val submitted = _query.value
        return withTimeoutOrNull(RESULTS_TIMEOUT_MS) { ui.first { !it.loading && it.query == submitted } }?.results.orEmpty().isNotEmpty()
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
        const val RESULTS_TIMEOUT_MS = 10_000L
    }
}
