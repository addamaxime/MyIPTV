package com.myiptv.tv.ui.vod

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.data.db.PlaybackPositionEntity
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.data.repository.FavoritesRepository
import com.myiptv.tv.data.repository.ResumePoint
import com.myiptv.tv.data.repository.VodRepository
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.SeriesInfo
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.domain.model.VodInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MovieDetailUi(
    val item: StreamItem? = null,
    val info: VodInfo? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val isFavorite: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MovieDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val catalog: CatalogRepository,
    private val vod: VodRepository,
    private val favorites: FavoritesRepository,
) : ViewModel() {

    private val streamId: Long = savedStateHandle.get<Long>("streamId") ?: -1L
    private val _ui = MutableStateFlow(MovieDetailUi())
    val ui: StateFlow<MovieDetailUi> = _ui.asStateFlow()

    val resume: StateFlow<ResumePoint?> = _ui
        .map { it.item }
        .filterNotNull()
        .flatMapLatest { item -> vod.observePosition(item.accountId, ContentType.VOD, item.remoteId) }
        .map { entity -> entity?.let { ResumePoint(it.positionMs, it.durationMs) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            val item = catalog.stream(streamId)
            if (item == null) {
                _ui.value = MovieDetailUi(loading = false, error = "Film introuvable.")
                return@launch
            }
            _ui.update { it.copy(item = item, isFavorite = favorites.isFavoriteNow(item)) }
            val info = try {
                vod.vodInfo(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            _ui.update { it.copy(info = info, loading = false) }
        }
    }

    fun toggleFavorite() {
        val item = _ui.value.item ?: return
        viewModelScope.launch {
            val now = favorites.toggle(item)
            _ui.update { it.copy(isFavorite = now) }
        }
    }

    /** « Retirer de l'historique » : efface la progression, le titre sort de « Continuer à regarder ». */
    fun forgetProgress() {
        val item = _ui.value.item ?: return
        viewModelScope.launch { vod.forgetProgress(item) }
    }
}

data class SeriesDetailUi(
    val item: StreamItem? = null,
    val info: SeriesInfo? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val selectedSeason: Int? = null,
    val isFavorite: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SeriesDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val catalog: CatalogRepository,
    private val vod: VodRepository,
    private val favorites: FavoritesRepository,
) : ViewModel() {

    private val streamId: Long = savedStateHandle.get<Long>("streamId") ?: -1L
    private val _ui = MutableStateFlow(SeriesDetailUi())
    val ui: StateFlow<SeriesDetailUi> = _ui.asStateFlow()

    /** Positions de reprise par episode_id. */
    val positions: StateFlow<Map<String, ResumePoint>> = _ui
        .map { it.item }
        .filterNotNull()
        .flatMapLatest { item -> vod.observeSeriesPositions(item.accountId, item.remoteId) }
        .map { list: List<PlaybackPositionEntity> -> list.associate { it.remoteId to ResumePoint(it.positionMs, it.durationMs) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        viewModelScope.launch {
            val item = catalog.stream(streamId)
            if (item == null) {
                _ui.value = SeriesDetailUi(loading = false, error = "Série introuvable.")
                return@launch
            }
            _ui.update { it.copy(item = item, isFavorite = favorites.isFavoriteNow(item)) }
            try {
                val info = vod.seriesInfo(item)
                _ui.update {
                    it.copy(
                        info = info,
                        loading = false,
                        selectedSeason = info?.seasons?.firstOrNull()?.number,
                        error = if (info == null || info.episodes.isEmpty()) "Aucun épisode disponible." else null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, error = e.message ?: "Impossible de charger la série.") }
            }
        }
    }

    fun selectSeason(number: Int) = _ui.update { it.copy(selectedSeason = number) }

    fun toggleFavorite() {
        val item = _ui.value.item ?: return
        viewModelScope.launch {
            val now = favorites.toggle(item)
            _ui.update { it.copy(isFavorite = now) }
        }
    }

    /** « Retirer de l'historique » : efface la progression, le titre sort de « Continuer à regarder ». */
    fun forgetProgress() {
        val item = _ui.value.item ?: return
        viewModelScope.launch { vod.forgetProgress(item) }
    }
}
