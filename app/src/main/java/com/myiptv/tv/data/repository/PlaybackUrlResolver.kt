package com.myiptv.tv.data.repository

import com.myiptv.tv.data.remote.m3u.M3uUrls
import com.myiptv.tv.data.remote.xtream.XtreamUrls
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.Credentials
import com.myiptv.tv.domain.model.StreamItem
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Construit les URLs de lecture au dernier moment, à partir des identifiants déchiffrés.
 * Ces URLs ne doivent jamais être journalisées autrement que via SafeLog.
 */
@Singleton
class PlaybackUrlResolver @Inject constructor(
    private val accounts: AccountRepository,
    private val settings: SettingsRepository,
) {
    suspend fun urlFor(item: StreamItem): String =
        when (val credentials = accounts.credentials(item.accountId)) {
            is Credentials.Xtream -> when (item.type) {
                ContentType.LIVE -> XtreamUrls.liveUrl(credentials, item.remoteId, settings.current().streamFormat)
                ContentType.VOD -> XtreamUrls.movieUrl(credentials, item.remoteId, item.containerExt)
                ContentType.SERIES -> throw IllegalArgumentException("Une série se lit épisode par épisode")
            }
            is Credentials.M3u -> {
                val template = item.directUrl ?: throw IllegalStateException("Adresse du flux manquante")
                M3uUrls.fromTemplate(template, credentials.username, credentials.password)
            }
        }

    suspend fun catchupUrl(item: StreamItem, serverStart: String, durationMinutes: Int): String {
        val credentials = accounts.credentials(item.accountId) as? Credentials.Xtream
            ?: throw IllegalStateException("Le replay nécessite un compte Xtream")
        // Même format que le direct : en HLS, le replay est en général découpé et donc navigable.
        return XtreamUrls.timeshiftUrl(credentials, item.remoteId, serverStart, durationMinutes, settings.current().streamFormat)
    }

    suspend fun episodeUrl(accountId: Long, episodeId: String, containerExt: String?): String {
        val credentials = accounts.credentials(accountId) as? Credentials.Xtream
            ?: throw IllegalStateException("Les séries nécessitent un compte Xtream")
        return XtreamUrls.episodeUrl(credentials, episodeId, containerExt)
    }
}
