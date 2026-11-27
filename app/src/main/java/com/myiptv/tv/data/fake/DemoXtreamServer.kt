package com.myiptv.tv.data.fake

import com.myiptv.tv.core.log.SafeLog
import fi.iki.elonen.NanoHTTPD
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Faux serveur Xtream local (127.0.0.1 uniquement), **build debug seulement**, pour tester
 * l'application sans abonnement : ~5 000 chaînes, films et séries fictifs.
 * Les flux vidéo n'existent pas (erreur 404 volontaire : permet de tester la gestion d'erreurs).
 */
@Singleton
class DemoXtreamServer @Inject constructor() {

    private var server: Server? = null

    @Synchronized
    fun start() {
        if (server != null) return
        val s = Server()
        try {
            s.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
            server = s
        } catch (e: IOException) {
            SafeLog.w(TAG, "Faux serveur indisponible", e)
        }
    }

    private class Server : NanoHTTPD(HOST, PORT) {
        private val data = FakeXtreamData()
        private val expDate = System.currentTimeMillis() / 1000 + 365L * 24 * 3600
        @Volatile private var liveCache: ByteArray? = null

        override fun serve(session: IHTTPSession): Response {
            @Suppress("DEPRECATION")
            val params: Map<String, String> = session.parms ?: emptyMap()
            if (session.uri != "/player_api.php") {
                return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Flux de démonstration inexistant")
            }
            if (params["username"] != USERNAME || params["password"] != PASSWORD) {
                return json("""{"user_info":{"auth":0}}""")
            }
            val body = when (params["action"]) {
                null -> data.accountInfoJson(USERNAME, expDate)
                "get_live_categories" -> data.liveCategoriesJson()
                "get_live_streams" -> return bytes(liveCache ?: data.liveStreamsJson().toByteArray().also { liveCache = it })
                "get_vod_categories" -> data.vodCategoriesJson()
                "get_vod_streams" -> data.vodStreamsJson()
                "get_series_categories" -> data.seriesCategoriesJson()
                "get_series" -> data.seriesJson()
                "get_vod_info" -> data.vodInfoJson(params["vod_id"] ?: "0")
                "get_series_info" -> data.seriesInfoJson(params["series_id"] ?: "0")
                "get_short_epg" -> data.shortEpgJson(params["stream_id"] ?: "0", System.currentTimeMillis() / 1000)
                else -> "[]"
            }
            return json(body)
        }

        private fun json(body: String): Response = newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", body)

        private fun bytes(body: ByteArray): Response =
            newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", body.inputStream(), body.size.toLong())
    }

    companion object {
        const val HOST = "127.0.0.1"
        const val PORT = 18080
        const val SERVER_URL = "http://$HOST:$PORT"
        const val USERNAME = "demo"
        const val PASSWORD = "demo"
        private const val TAG = "DemoServer"
    }
}
