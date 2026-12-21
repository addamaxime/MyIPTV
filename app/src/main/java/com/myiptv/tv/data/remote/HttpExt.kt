package com.myiptv.tv.data.remote

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import okio.Buffer
import okio.ForwardingSource
import okio.Source
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Exécute un appel OkHttp de façon annulable (l'annulation de la coroutine annule la requête). */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            // Annulé entre-temps : la réponse est refermée, sinon sa connexion resterait ouverte.
            cont.resume(response) { _, unused, _ -> unused.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
    cont.invokeOnCancellation {
        try {
            cancel()
        } catch (_: Throwable) {
        }
    }
}

/** Compte les octets lus (pour la barre de progression de l'import). */
class CountingSource(delegate: Source, private val onBytes: (Long) -> Unit) : ForwardingSource(delegate) {
    private var total = 0L

    override fun read(sink: Buffer, byteCount: Long): Long {
        val read = super.read(sink, byteCount)
        if (read > 0) {
            total += read
            onBytes(total)
        }
        return read
    }
}
