package com.myiptv.tv.data.server

import com.myiptv.tv.core.log.SafeLog
import com.myiptv.tv.core.net.NetworkUtils
import com.myiptv.tv.di.ApplicationScope
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ServerState {
    data class Running(val url: String, val host: String, val port: Int, val expiresAtMs: Long, val mode: ServerMode) : ServerState
    data class Stopped(val reason: String?) : ServerState
}

/**
 * Cycle de vie du mini-serveur de configuration :
 * - démarré uniquement quand l'écran concerné est ouvert, arrêté à sa fermeture ou après 10 minutes ;
 * - jeton aléatoire de 128 bits, renouvelé à chaque ouverture et après chaque compte accepté (usage unique) ;
 * - écoute uniquement sur l'IP du réseau local.
 */
@Singleton
class LocalServerManager @Inject constructor(
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val random = SecureRandom()
    private var server: LocalConfigServer? = null
    private var timeoutJob: Job? = null

    @Volatile
    private var token: String = ""

    private val _state = MutableStateFlow<ServerState>(ServerState.Stopped(null))
    val state: StateFlow<ServerState> = _state.asStateFlow()

    /** À appeler hors du thread principal (ouverture de socket). */
    @Synchronized
    fun start(mode: ServerMode, handler: LocalServerHandler) {
        stopInternal(null)
        val host = NetworkUtils.localIpv4()
        if (host == null) {
            _state.value = ServerState.Stopped("Aucun réseau local détecté : connectez le téléviseur au Wi-Fi ou en Ethernet.")
            return
        }
        token = newToken()
        var started: LocalConfigServer? = null
        for (port in PORTS) {
            val candidate = LocalConfigServer(
                host = host,
                port = port,
                mode = mode,
                tokenProvider = { token },
                handler = handler,
                onAccountAccepted = { rotateToken() },
            )
            try {
                candidate.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
                started = candidate
                break
            } catch (e: IOException) {
                SafeLog.d(TAG, "Port $port indisponible")
            }
        }
        if (started == null) {
            _state.value = ServerState.Stopped("Impossible d'ouvrir un port local (8080 à 8099 occupés).")
            return
        }
        server = started
        val expiresAt = System.currentTimeMillis() + TIMEOUT_MS
        publish(host, started.listeningPort, expiresAt, mode)
        timeoutJob = scope.launch {
            delay(TIMEOUT_MS)
            stop("Le serveur s'est arrêté après 10 minutes. Rouvrez l'écran pour afficher un nouveau QR code.")
        }
    }

    /** Nouveau jeton : l'ancien QR code devient invalide. */
    @Synchronized
    fun rotateToken() {
        val current = _state.value as? ServerState.Running ?: return
        token = newToken()
        publish(current.host, current.port, current.expiresAtMs, current.mode)
    }

    @Synchronized
    fun stop(reason: String? = null) = stopInternal(reason)

    private fun stopInternal(reason: String?) {
        timeoutJob?.cancel()
        timeoutJob = null
        try {
            server?.stop()
        } catch (_: Exception) {
        }
        server = null
        token = ""
        _state.value = ServerState.Stopped(reason)
    }

    private fun publish(host: String, port: Int, expiresAt: Long, mode: ServerMode) {
        _state.value = ServerState.Running("http://$host:$port/?t=$token", host, port, expiresAt, mode)
    }

    private fun newToken(): String {
        val bytes = ByteArray(16) // 128 bits
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val TAG = "LocalServerManager"
        const val TIMEOUT_MS = 10L * 60 * 1000
        val PORTS = 8080..8099
    }
}
