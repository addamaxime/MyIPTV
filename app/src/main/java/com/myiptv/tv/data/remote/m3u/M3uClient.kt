package com.myiptv.tv.data.remote.m3u

import com.myiptv.tv.data.remote.CountingSource
import com.myiptv.tv.data.remote.await
import com.myiptv.tv.data.remote.xtream.XtreamErrorKind
import com.myiptv.tv.data.remote.xtream.XtreamException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class M3uClient @Inject constructor(private val client: OkHttpClient) {

    /** Vérifie qu'une URL renvoie bien une playlist M3U (lecture des 16 premiers Ko seulement). */
    suspend fun probe(url: String) {
        download(url) { source, _ ->
            // On ne lit que les 16 premiers Ko, même si la réponse n'a pas de retour à la ligne.
            source.request(PROBE_BYTES)
            val available = minOf(source.buffer.size, PROBE_BYTES).toInt()
            val text = source.buffer.snapshot(available).utf8()
            if (!text.contains("#EXTM3U", ignoreCase = true) && !text.contains("#EXTINF", ignoreCase = true)) {
                throw XtreamException(XtreamErrorKind.PARSE, "Cette adresse ne renvoie pas une playlist M3U.")
            }
        }
    }

    /** Télécharge et parse la playlist en streaming. */
    suspend fun parse(
        url: String,
        onProgress: (Long, Long) -> Unit,
        onEntry: suspend (M3uEntry) -> Unit,
    ): Int = download(url) { source, length ->
        val counting = CountingSource(source) { read -> onProgress(read, length) }.buffer()
        M3uParser.parse(counting, onEntry)
    }

    private suspend fun <T> download(url: String, block: suspend (okio.BufferedSource, Long) -> T): T =
        withContext(Dispatchers.IO) {
            val httpUrl = url.trim().toHttpUrlOrNull()
                ?: throw XtreamException(XtreamErrorKind.INVALID_URL, "Adresse de playlist invalide.")
            val response = try {
                client.newCall(Request.Builder().url(httpUrl).build()).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                throw XtreamException(XtreamErrorKind.NETWORK, "Playlist injoignable : vérifiez l'adresse et la connexion.", e)
            }
            response.use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    throw XtreamException(XtreamErrorKind.AUTH, "Accès à la playlist refusé.")
                }
                if (!resp.isSuccessful) throw XtreamException(XtreamErrorKind.HTTP, "Erreur du serveur (HTTP ${resp.code}).")
                val body = resp.body ?: throw XtreamException(XtreamErrorKind.PARSE, "Playlist vide.")
                try {
                    block(body.source(), body.contentLength())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: XtreamException) {
                    throw e
                } catch (e: IOException) {
                    throw XtreamException(XtreamErrorKind.NETWORK, "Connexion interrompue pendant le téléchargement.", e)
                }
            }
        }

    private companion object {
        const val PROBE_BYTES = 16L * 1024
    }
}
