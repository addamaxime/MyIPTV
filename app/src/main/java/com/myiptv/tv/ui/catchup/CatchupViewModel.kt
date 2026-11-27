package com.myiptv.tv.ui.catchup

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.core.log.SafeLog
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.data.repository.EpgRepository
import com.myiptv.tv.domain.model.CatchupProgram
import com.myiptv.tv.domain.model.StreamItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CatchupUi(
    val channel: StreamItem? = null,
    val loading: Boolean = true,
    val programs: List<CatchupProgram> = emptyList(),
    val error: String? = null,
)

/** Replay d'une chaîne : liste des programmes déjà diffusés. */
@HiltViewModel
class CatchupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val catalog: CatalogRepository,
    private val epg: EpgRepository,
) : ViewModel() {

    private val streamId: Long = savedStateHandle.get<Long>("streamId") ?: -1L

    private val _ui = MutableStateFlow(CatchupUi())
    val ui: StateFlow<CatchupUi> = _ui.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true, error = null)
            val channel = catalog.stream(streamId)
            if (channel == null) {
                _ui.value = CatchupUi(loading = false, error = "Chaîne introuvable.")
                return@launch
            }
            _ui.value = _ui.value.copy(channel = channel)
            val programs = try {
                epg.catchup(channel)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLog.w(TAG, "Guide du replay indisponible", e)
                _ui.value = _ui.value.copy(loading = false, error = e.message ?: "Guide du replay indisponible.")
                return@launch
            }
            _ui.value = _ui.value.copy(loading = false, programs = programs)
        }
    }

    private companion object {
        const val TAG = "Catchup"
    }
}
