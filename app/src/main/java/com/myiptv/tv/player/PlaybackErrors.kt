package com.myiptv.tv.player

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource

/** Traduit les erreurs ExoPlayer en messages clairs (jamais d'URL ni d'identifiant). */
@OptIn(markerClass = [UnstableApi::class])
object PlaybackErrors {

    fun describe(error: PlaybackException): String {
        val http = findCause<HttpDataSource.InvalidResponseCodeException>(error)
        if (http != null) {
            return when (val code = http.responseCode) {
                401, 403 -> "Accès refusé par le serveur (abonnement expiré ou nombre maximal de connexions atteint ?)."
                404 -> "Cette chaîne n'est plus disponible sur le serveur."
                in 500..599 -> "Le serveur du fournisseur est en erreur (HTTP $code)."
                else -> "Flux indisponible (HTTP $code)."
            }
        }
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                "Connexion au serveur impossible. Vérifiez votre réseau."
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, PlaybackException.ERROR_CODE_TIMEOUT ->
                "Le serveur ne répond pas."
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Flux indisponible."
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            -> "Flux illisible ou corrompu."
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            -> "Format de flux non pris en charge. Essayez le format .m3u8 dans les réglages."
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            -> "Format vidéo non pris en charge par cet appareil."
            else -> "Erreur de lecture (${error.errorCodeName})."
        }
    }

    /** Erreur liée au réseau : une reconnexion automatique a du sens. */
    fun isNetworkError(error: PlaybackException): Boolean = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        -> true
        else -> false
    }

    private inline fun <reified T : Throwable> findCause(error: Throwable): T? {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is T) return current
            current = current.cause
            depth++
        }
        return null
    }
}
