package com.myiptv.tv.data.server

import com.myiptv.tv.core.log.SafeLog
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.security.MessageDigest

enum class ServerMode { ACCOUNT, SEARCH }

data class SubmitResult(val ok: Boolean, val message: String)

/** Reçoit les données envoyées depuis le téléphone (appelé sur un thread du serveur). */
interface LocalServerHandler {
    fun onAccountSubmitted(form: Map<String, String>): SubmitResult = SubmitResult(false, "Non disponible")
    fun onSearch(query: String) {}
}

/**
 * Mini-serveur HTTP (NanoHTTPD) qui n'écoute **que** sur l'adresse du réseau local.
 * Toute requête sans jeton valide est refusée (403).
 */
internal class LocalConfigServer(
    host: String,
    port: Int,
    private val mode: ServerMode,
    private val tokenProvider: () -> String,
    private val handler: LocalServerHandler,
    private val onAccountAccepted: () -> Unit,
) : NanoHTTPD(host, port) {

    override fun serve(session: IHTTPSession): Response {
        return try {
            route(session)
        } catch (e: Exception) {
            SafeLog.w(TAG, "Erreur du serveur local", e)
            json(Response.Status.INTERNAL_ERROR, false, "Erreur interne")
        }
    }

    private fun route(session: IHTTPSession): Response {
        if (session.method == Method.POST) {
            try {
                session.parseBody(HashMap())
            } catch (e: Exception) {
                return json(Response.Status.BAD_REQUEST, false, "Requête invalide")
            }
        }
        @Suppress("DEPRECATION")
        val params: Map<String, String> = session.parms ?: emptyMap()

        if (!tokenMatches(params["t"])) {
            return text(Response.Status.FORBIDDEN, "Accès refusé : jeton invalide ou expiré. Rescannez le QR code affiché sur le téléviseur.")
        }

        return when (session.uri) {
            "/", "/index.html" -> html(WebPage.render(mode))
            "/api/account" -> {
                if (session.method != Method.POST || mode != ServerMode.ACCOUNT) return notFound()
                val result = handler.onAccountSubmitted(params.filterKeys { it != "t" })
                if (result.ok) onAccountAccepted()
                json(Response.Status.OK, result.ok, result.message)
            }
            "/api/search" -> {
                if (session.method != Method.POST || mode != ServerMode.SEARCH) return notFound()
                val query = params["q"].orEmpty().take(100)
                handler.onSearch(query)
                json(Response.Status.OK, true, if (query.isBlank()) "" else "Recherche envoyée au téléviseur")
            }
            else -> notFound()
        }
    }

    /** Comparaison en temps constant. */
    private fun tokenMatches(candidate: String?): Boolean {
        val expected = tokenProvider()
        if (candidate.isNullOrEmpty() || expected.isEmpty()) return false
        return MessageDigest.isEqual(candidate.toByteArray(Charsets.UTF_8), expected.toByteArray(Charsets.UTF_8))
    }

    private fun html(body: String): Response =
        noCache(newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", body))

    private fun text(status: Response.Status, body: String): Response =
        noCache(newFixedLengthResponse(status, "text/plain; charset=utf-8", body))

    private fun json(status: Response.Status, ok: Boolean, message: String): Response {
        val body = JSONObject().put("ok", ok).put("message", message).toString()
        return noCache(newFixedLengthResponse(status, "application/json; charset=utf-8", body))
    }

    private fun notFound(): Response = text(Response.Status.NOT_FOUND, "Introuvable")

    private fun noCache(response: Response): Response = response.apply {
        addHeader("Cache-Control", "no-store")
        addHeader("X-Content-Type-Options", "nosniff")
        addHeader("Referrer-Policy", "no-referrer")
    }

    private companion object {
        const val TAG = "LocalServer"
    }
}
