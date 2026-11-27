package com.myiptv.tv.data.importer

import com.myiptv.tv.core.log.LogSanitizer
import com.myiptv.tv.core.log.SafeLog
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

sealed interface RefreshState {
    data object Idle : RefreshState
    data class Running(val accountName: String, val step: String, val count: Int, val fraction: Float?) : RefreshState
    data class Done(val at: Long, val count: Int) : RefreshState
    data class Failed(val message: String) : RefreshState
}

/** Point d'entrée unique des rafraîchissements (lancement, réglages, WorkManager). */
@Singleton
class RefreshManager @Inject constructor(
    private val importer: PlaylistImporter,
    private val accounts: AccountRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<RefreshState>(RefreshState.Idle)
    val state: StateFlow<RefreshState> = _state.asStateFlow()

    /** Lance un rafraîchissement en arrière-plan (ignoré si un autre est en cours). */
    fun refresh(accountId: Long) {
        scope.launch { run(accountId) }
    }

    fun refreshActive() {
        scope.launch { accounts.getActive()?.let { run(it.id) } }
    }

    /** Au démarrage : rafraîchit seulement si les données ont plus de [maxAgeMs]. Ne bloque jamais l'interface. */
    fun refreshIfStale(maxAgeMs: Long = STALE_AFTER_MS) {
        scope.launch {
            val account = accounts.getActive() ?: return@launch
            if (System.currentTimeMillis() - account.lastRefreshAt > maxAgeMs) run(account.id)
        }
    }

    /** Exécution synchrone (utilisée par le Worker). Retourne true si l'import a réussi. */
    suspend fun run(accountId: Long): Boolean {
        if (mutex.isLocked) return true
        return mutex.withLock {
            val name = accounts.get(accountId)?.name ?: ""
            _state.value = RefreshState.Running(name, "Préparation…", 0, null)
            try {
                val count = importer.import(accountId) { p ->
                    _state.value = RefreshState.Running(name, p.step, p.count, p.fraction)
                }
                _state.value = RefreshState.Done(System.currentTimeMillis(), count)
                true
            } catch (e: CancellationException) {
                _state.value = RefreshState.Idle
                throw e
            } catch (e: Exception) {
                SafeLog.w(TAG, "Rafraîchissement échoué", e)
                _state.value = RefreshState.Failed(LogSanitizer.sanitize(e.message ?: "Erreur inconnue"))
                false
            }
        }
    }

    companion object {
        const val STALE_AFTER_MS = 12L * 60 * 60 * 1000
        private const val TAG = "Refresh"
    }
}
