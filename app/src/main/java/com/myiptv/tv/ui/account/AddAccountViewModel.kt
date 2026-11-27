package com.myiptv.tv.ui.account

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myiptv.tv.core.log.LogSanitizer
import com.myiptv.tv.core.log.SafeLog
import com.myiptv.tv.data.importer.RefreshManager
import com.myiptv.tv.data.importer.RefreshState
import com.myiptv.tv.data.repository.AccountInput
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.server.LocalServerHandler
import com.myiptv.tv.data.server.LocalServerManager
import com.myiptv.tv.data.server.QrCodeGenerator
import com.myiptv.tv.data.server.ServerMode
import com.myiptv.tv.data.server.ServerState
import com.myiptv.tv.data.server.SubmitResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

enum class AccountKind { XTREAM, M3U }

data class AddAccountUi(
    val kind: AccountKind = AccountKind.XTREAM,
    val server: String = "",
    val username: String = "",
    val password: String = "",
    val m3uUrl: String = "",
    val name: String = "",
    val testing: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val done: Boolean = false,
    val fromPhone: Boolean = false,
)

@HiltViewModel
class AddAccountViewModel @Inject constructor(
    private val accounts: AccountRepository,
    private val refreshManager: RefreshManager,
    private val serverManager: LocalServerManager,
) : ViewModel(), LocalServerHandler {

    private val _ui = MutableStateFlow(AddAccountUi())
    val ui: StateFlow<AddAccountUi> = _ui.asStateFlow()

    val serverState: StateFlow<ServerState> = serverManager.state
    val refreshState: StateFlow<RefreshState> = refreshManager.state

    /** QR code régénéré à chaque nouveau jeton. */
    val qrCode: StateFlow<ImageBitmap?> = serverManager.state
        .map { state ->
            if (state is ServerState.Running && state.mode == ServerMode.ACCOUNT) {
                withContext(Dispatchers.Default) { QrCodeGenerator.generate(state.url, 480).asImageBitmap() }
            } else {
                null
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val submitMutex = Mutex()

    fun startServer() {
        viewModelScope.launch(Dispatchers.IO) { serverManager.start(ServerMode.ACCOUNT, this@AddAccountViewModel) }
    }

    fun stopServer() = serverManager.stop()

    fun setKind(kind: AccountKind) = _ui.update { it.copy(kind = kind, message = null) }
    fun setServer(value: String) = _ui.update { it.copy(server = value) }
    fun setUsername(value: String) = _ui.update { it.copy(username = value) }
    fun setPassword(value: String) = _ui.update { it.copy(password = value) }
    fun setM3uUrl(value: String) = _ui.update { it.copy(m3uUrl = value) }
    fun setName(value: String) = _ui.update { it.copy(name = value) }

    fun submitManual() {
        val state = _ui.value
        if (state.testing) return
        val input = when (state.kind) {
            AccountKind.XTREAM -> AccountInput.Xtream(state.server, state.username, state.password)
            AccountKind.M3U -> AccountInput.M3u(state.m3uUrl)
        }
        viewModelScope.launch { process(input, state.name, fromPhone = false) }
    }

    /** Appelé par le mini-serveur (thread NanoHTTPD) : on bloque jusqu'au résultat du test. */
    override fun onAccountSubmitted(form: Map<String, String>): SubmitResult {
        val input = when (form["type"]) {
            "m3u" -> AccountInput.M3u(form["m3u"].orEmpty())
            else -> AccountInput.Xtream(form["server"].orEmpty(), form["username"].orEmpty(), form["password"].orEmpty())
        }
        return runBlocking {
            withTimeoutOrNull(PHONE_TIMEOUT_MS) { process(input, form["name"], fromPhone = true) }
                ?: SubmitResult(false, "Le serveur IPTV met trop de temps à répondre.")
        }
    }

    private suspend fun process(input: AccountInput, name: String?, fromPhone: Boolean): SubmitResult =
        submitMutex.withLock {
            if (_ui.value.done) return@withLock SubmitResult(false, "Un compte vient déjà d'être ajouté.")
            _ui.update {
                it.copy(
                    testing = true,
                    isError = false,
                    fromPhone = fromPhone,
                    message = if (fromPhone) "Données reçues du téléphone — test de la connexion…" else "Test de la connexion…",
                )
            }
            try {
                val test = accounts.testConnection(input)
                val accountId = accounts.save(test, name)
                refreshManager.refresh(accountId)
                _ui.update { it.copy(testing = false, isError = false, done = true, message = "${test.message}. Import des chaînes…") }
                SubmitResult(true, test.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLog.w(TAG, "Test de connexion échoué", e)
                val message = LogSanitizer.sanitize(e.message ?: "Erreur inconnue")
                _ui.update { it.copy(testing = false, isError = true, message = message) }
                SubmitResult(false, message)
            }
        }

    override fun onCleared() {
        serverManager.stop()
        super.onCleared()
    }

    private companion object {
        const val TAG = "AddAccount"
        const val PHONE_TIMEOUT_MS = 45_000L
    }
}
