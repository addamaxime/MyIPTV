package com.myiptv.tv.domain.model

enum class ContentType { LIVE, VOD, SERIES }

enum class AccountType { XTREAM, M3U }

enum class StreamFormat(val extension: String, val label: String) {
    TS("ts", "MPEG-TS (.ts)"),
    HLS("m3u8", "HLS (.m3u8)"),
}

/** Réglages du tampon ExoPlayer (contraintes : playback ≤ min ≤ max, rebuffer ≤ min). */
enum class BufferProfile(
    val label: String,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val playbackMs: Int,
    val rebufferMs: Int,
) {
    LOW("Faible (démarrage le plus rapide)", 4_000, 15_000, 500, 1_500),
    NORMAL("Normal", 10_000, 30_000, 1_000, 2_500),
    HIGH("Élevé (connexion instable)", 20_000, 50_000, 2_500, 5_000),
}

data class Account(
    val id: Long,
    val name: String,
    val type: AccountType,
    val serverUrl: String,
    val isActive: Boolean,
    val status: String?,
    val expDate: Long?,
    val maxConnections: Int?,
    val activeConnections: Int?,
    val lastRefreshAt: Long,
    val createdAt: Long,
)

sealed interface Credentials {
    data class Xtream(val server: String, val username: String, val password: String) : Credentials {
        override fun toString(): String = "Xtream(server=$server, username=***, password=***)"
    }

    data class M3u(val url: String, val username: String?, val password: String?) : Credentials {
        override fun toString(): String = "M3u(url=***)"
    }
}

data class Category(
    val id: Long,
    val accountId: Long,
    val type: ContentType,
    val remoteId: String,
    val originalName: String,
    val normName: String,
    val displayName: String,
    val customName: String?,
    val isHidden: Boolean,
    val isFavorite: Boolean,
    val favOrder: Int,
    val channelCount: Int,
)

/** Chaîne live, film ou série (selon [type]). */
data class StreamItem(
    val id: Long,
    val accountId: Long,
    val type: ContentType,
    val remoteId: String,
    val categoryRemoteId: String,
    val name: String,
    val normName: String,
    val icon: String?,
    val num: Int,
    val epgChannelId: String?,
    val tvArchive: Boolean,
    val containerExt: String?,
    val directUrl: String?,
    val rating: String?,
)

/** Ordre d'affichage des films et des séries d'un groupe ; les titres sans note passent en dernier. */
enum class StreamSort(val label: String) {
    RATING_DESC("Mieux notés"),
    RATING_ASC("Moins bien notés"),
    NAME_ASC("A → Z"),
    NAME_DESC("Z → A"),
}

data class SearchResult(val item: StreamItem, val categoryName: String)

/**
 * Programme passé d'une chaîne avec replay (catch-up).
 * [serverStart] : début à l'heure du serveur, au format `yyyy-MM-dd:HH-mm` attendu par l'URL timeshift.
 */
data class CatchupProgram(
    val title: String,
    val description: String?,
    val startMs: Long,
    val endMs: Long,
    val serverStart: String,
    /** `has_archive` du serveur ; null si le champ est absent. */
    val hasArchive: Boolean?,
) {
    val durationMinutes: Int get() = (((endMs - startMs) / 60_000L).toInt()).coerceAtLeast(1)
}

data class EpgEntry(
    val title: String,
    val description: String?,
    val startMs: Long,
    val endMs: Long,
) {
    fun isOnAir(now: Long): Boolean = now in startMs until endMs

    fun progress(now: Long): Float =
        if (endMs <= startMs) 0f else ((now - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)
}

data class NowNext(val now: EpgEntry?, val next: EpgEntry?)

data class AccountStatusInfo(
    val auth: Boolean,
    val status: String?,
    val expDate: Long?,
    val maxConnections: Int?,
    val activeConnections: Int?,
    val isTrial: Boolean,
    val allowedFormats: List<String>,
)

data class VodInfo(
    val name: String?,
    val plot: String?,
    val cast: String?,
    val director: String?,
    val genre: String?,
    val releaseDate: String?,
    val duration: String?,
    val rating: String?,
    val poster: String?,
    val backdrop: String?,
    val containerExt: String?,
)

data class Season(val number: Int, val name: String)

data class Episode(
    val id: String,
    val season: Int,
    val number: Int,
    val title: String,
    val containerExt: String?,
    val plot: String?,
    val image: String?,
    val durationSecs: Int?,
)

data class SeriesInfo(
    val name: String?,
    val plot: String?,
    val cover: String?,
    val backdrop: String?,
    val genre: String?,
    val cast: String?,
    val rating: String?,
    val releaseDate: String?,
    val seasons: List<Season>,
    val episodes: Map<Int, List<Episode>>,
)

data class HideRule(val id: Long, val keyword: String, val normKeyword: String)
