package com.myiptv.tv.data.remote.xtream

import com.myiptv.tv.core.log.SafeLog
import com.myiptv.tv.data.remote.CountingSource
import com.myiptv.tv.data.remote.await
import com.myiptv.tv.domain.model.AccountStatusInfo
import com.myiptv.tv.domain.model.CatchupProgram
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.Credentials
import com.myiptv.tv.domain.model.EpgEntry
import com.myiptv.tv.domain.model.SeriesInfo
import com.myiptv.tv.domain.model.VodInfo
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import com.squareup.moshi.JsonReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.BufferedSource
import okio.buffer
import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Client de l'API Xtream Codes (`player_api.php`). */
@Singleton
class XtreamApi @Inject constructor(private val client: OkHttpClient) {

    suspend fun accountInfo(credentials: Credentials.Xtream): AccountStatusInfo =
        get(XtreamUrls.apiUrl(credentials, action = null)) { source, _ ->
            XtreamParser.parseAccountInfo(reader(source))
        }

    suspend fun categories(credentials: Credentials.Xtream, type: ContentType): List<RemoteCategory> {
        val action = when (type) {
            ContentType.LIVE -> "get_live_categories"
            ContentType.VOD -> "get_vod_categories"
            ContentType.SERIES -> "get_series_categories"
        }
        return get(XtreamUrls.apiUrl(credentials, action)) { source, _ -> XtreamParser.parseCategories(reader(source)) }
    }

    /**
     * Lit la liste complète en streaming. [onProgress] reçoit (octets lus, taille totale ou -1).
     * Retourne le nombre d'éléments lus.
     */
    suspend fun streams(
        credentials: Credentials.Xtream,
        type: ContentType,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
        onItem: suspend (RemoteStream) -> Unit,
    ): Int {
        val action = when (type) {
            ContentType.LIVE -> "get_live_streams"
            ContentType.VOD -> "get_vod_streams"
            ContentType.SERIES -> "get_series"
        }
        return get(XtreamUrls.apiUrl(credentials, action)) { source, length ->
            val counting = CountingSource(source) { read -> onProgress(read, length) }.buffer()
            XtreamParser.parseStreams(reader(counting), type, onItem)
        }
    }

    /** [callTimeoutMs] : durée maximale une fois la requête partie, lecture de la réponse comprise (0 : sans limite). */
    suspend fun shortEpg(credentials: Credentials.Xtream, streamId: String, limit: Int = 4, callTimeoutMs: Long = 0): List<EpgEntry> =
        get(
            XtreamUrls.apiUrl(
                credentials,
                "get_short_epg",
                mapOf("stream_id" to streamId, "limit" to limit.toString()),
            ),
            callTimeoutMs,
        ) { source, _ -> XtreamParser.parseShortEpg(reader(source)) }

    /** Guide complet de la chaîne, programmes passés compris (catch-up). */
    suspend fun archiveEpg(credentials: Credentials.Xtream, streamId: String): List<CatchupProgram> =
        get(XtreamUrls.apiUrl(credentials, "get_simple_data_table", mapOf("stream_id" to streamId))) { source, _ ->
            XtreamParser.parseArchiveEpg(reader(source))
        }

    suspend fun vodInfo(credentials: Credentials.Xtream, vodId: String): VodInfo =
        get(XtreamUrls.apiUrl(credentials, "get_vod_info", mapOf("vod_id" to vodId))) { source, _ ->
            XtreamParser.parseVodInfo(reader(source))
        }

    suspend fun seriesInfo(credentials: Credentials.Xtream, seriesId: String): SeriesInfo =
        get(XtreamUrls.apiUrl(credentials, "get_series_info", mapOf("series_id" to seriesId))) { source, _ ->
            XtreamParser.parseSeriesInfo(reader(source))
        }

    private fun reader(source: BufferedSource): JsonReader = JsonReader.of(source).apply { isLenient = true }

    /** Exécute un GET et passe le corps (jamais chargé en entier) au [block]. */
    private suspend fun <T> get(url: HttpUrl, callTimeoutMs: Long = 0, block: suspend (BufferedSource, Long) -> T): T =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).header("Accept", "application/json, */*").build()
            val response = try {
                client.newCall(request).apply { timeout().timeout(callTimeoutMs, TimeUnit.MILLISECONDS) }.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnknownHostException) {
                throw XtreamException(XtreamErrorKind.NETWORK, "Serveur introuvable : vérifiez l'adresse.", e)
            } catch (e: SocketTimeoutException) {
                throw XtreamException(XtreamErrorKind.NETWORK, "Le serveur ne répond pas (délai dépassé).", e)
            } catch (e: IOException) {
                throw XtreamException(XtreamErrorKind.NETWORK, "Serveur injoignable : vérifiez l'adresse et la connexion.", e)
            }
            response.use { resp ->
                when (resp.code) {
                    in 200..299 -> Unit
                    401, 403 -> throw XtreamException(XtreamErrorKind.AUTH, "Identifiants refusés par le serveur.")
                    404 -> throw XtreamException(XtreamErrorKind.NOT_XTREAM, "Ce serveur ne semble pas compatible Xtream Codes.")
                    else -> throw XtreamException(XtreamErrorKind.HTTP, "Erreur du serveur (HTTP ${resp.code}).")
                }
                val body = resp.body ?: throw XtreamException(XtreamErrorKind.PARSE, "Réponse vide du serveur.")
                try {
                    block(body.source(), body.contentLength())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: XtreamException) {
                    throw e
                } catch (e: JsonDataException) {
                    SafeLog.w(TAG, "JSON inattendu", e)
                    throw XtreamException(XtreamErrorKind.PARSE, "Réponse du serveur invalide.", e)
                } catch (e: JsonEncodingException) {
                    SafeLog.w(TAG, "JSON mal formé", e)
                    throw XtreamException(XtreamErrorKind.PARSE, "Réponse du serveur invalide (pas du JSON).", e)
                } catch (e: EOFException) {
                    throw XtreamException(XtreamErrorKind.PARSE, "Réponse du serveur tronquée.", e)
                } catch (e: IOException) {
                    throw XtreamException(XtreamErrorKind.NETWORK, "Connexion interrompue pendant le téléchargement.", e)
                }
            }
        }

    private companion object {
        const val TAG = "XtreamApi"
    }
}
