package com.myiptv.tv.data.remote.xtream

import com.myiptv.tv.domain.model.Credentials
import com.myiptv.tv.domain.model.StreamFormat
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Construction et analyse des URLs Xtream. */
object XtreamUrls {

    /**
     * Normalise l'adresse saisie : ajoute `http://` si besoin, retire le `/` final et
     * les suffixes `player_api.php`, `get.php`… éventuellement collés par l'utilisateur.
     */
    fun normalizeServer(raw: String): String? {
        var value = raw.trim().replace(" ", "")
        if (value.isEmpty()) return null
        if (!value.startsWith("http://", ignoreCase = true) && !value.startsWith("https://", ignoreCase = true)) {
            value = "http://$value"
        }
        val url = value.toHttpUrlOrNull() ?: return null
        val segments = url.pathSegments.filter { it.isNotEmpty() }.toMutableList()
        if (segments.isNotEmpty() && segments.last().endsWith(".php", ignoreCase = true)) segments.removeAt(segments.size - 1)
        val builder = url.newBuilder().query(null).fragment(null).encodedPath("/")
        segments.forEach { builder.addPathSegment(it) }
        return builder.build().toString().trimEnd('/')
    }

    data class ParsedXtream(val server: String, val username: String, val password: String)

    /**
     * Reconnaît une URL de playlist Xtream (`…/get.php?username=…&password=…`) ou d'API
     * (`…/player_api.php?…`) pour proposer automatiquement une connexion Xtream complète.
     */
    fun parseCredentialsUrl(raw: String): ParsedXtream? {
        val url = raw.trim().toHttpUrlOrNull() ?: return null
        val last = url.pathSegments.lastOrNull()?.lowercase() ?: return null
        if (last != "get.php" && last != "player_api.php") return null
        val user = url.queryParameter("username")?.takeIf { it.isNotBlank() } ?: return null
        val pass = url.queryParameter("password")?.takeIf { it.isNotBlank() } ?: return null
        val server = normalizeServer(url.newBuilder().query(null).build().toString()) ?: return null
        return ParsedXtream(server, user, pass)
    }

    fun apiUrl(credentials: Credentials.Xtream, action: String?, extra: Map<String, String> = emptyMap()): HttpUrl {
        val base = "${credentials.server}/player_api.php".toHttpUrlOrNull()
            ?: throw XtreamException(XtreamErrorKind.INVALID_URL, "Adresse du serveur invalide")
        return base.newBuilder().apply {
            addQueryParameter("username", credentials.username)
            addQueryParameter("password", credentials.password)
            if (action != null) addQueryParameter("action", action)
            extra.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
    }

    fun xmltvUrl(credentials: Credentials.Xtream): HttpUrl {
        val base = "${credentials.server}/xmltv.php".toHttpUrlOrNull()
            ?: throw XtreamException(XtreamErrorKind.INVALID_URL, "Adresse du serveur invalide")
        return base.newBuilder()
            .addQueryParameter("username", credentials.username)
            .addQueryParameter("password", credentials.password)
            .build()
    }

    private fun playbackUrl(server: String, kind: String, username: String, password: String, file: String): String {
        val base = server.toHttpUrlOrNull()
            ?: throw XtreamException(XtreamErrorKind.INVALID_URL, "Adresse du serveur invalide")
        return base.newBuilder()
            .addPathSegment(kind)
            .addPathSegment(username)
            .addPathSegment(password)
            .addPathSegment(file)
            .build()
            .toString()
    }

    fun liveUrl(c: Credentials.Xtream, streamId: String, format: StreamFormat): String =
        playbackUrl(c.server, "live", c.username, c.password, "$streamId.${format.extension}")

    /** Replay : `/timeshift/{user}/{pass}/{durée en min}/{yyyy-MM-dd:HH-mm}/{stream_id}.{ts|m3u8}`. */
    fun timeshiftUrl(
        c: Credentials.Xtream,
        streamId: String,
        serverStart: String,
        durationMinutes: Int,
        format: StreamFormat = StreamFormat.TS,
    ): String {
        val base = c.server.toHttpUrlOrNull()
            ?: throw XtreamException(XtreamErrorKind.INVALID_URL, "Adresse du serveur invalide")
        return base.newBuilder()
            .addPathSegment("timeshift")
            .addPathSegment(c.username)
            .addPathSegment(c.password)
            .addPathSegment(durationMinutes.toString())
            .addPathSegment(serverStart)
            .addPathSegment("$streamId.${format.extension}")
            .build()
            .toString()
    }

    fun movieUrl(c: Credentials.Xtream, streamId: String, containerExt: String?): String =
        playbackUrl(c.server, "movie", c.username, c.password, "$streamId.${containerExt ?: "mp4"}")

    fun episodeUrl(c: Credentials.Xtream, episodeId: String, containerExt: String?): String =
        playbackUrl(c.server, "series", c.username, c.password, "$episodeId.${containerExt ?: "mp4"}")
}
