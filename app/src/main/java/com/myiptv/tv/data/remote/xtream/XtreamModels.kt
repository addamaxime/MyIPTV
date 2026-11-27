package com.myiptv.tv.data.remote.xtream

/** Catégorie telle que renvoyée par `get_*_categories`. */
data class RemoteCategory(val id: String, val name: String)

/** Élément d'une liste (`get_live_streams`, `get_vod_streams`, `get_series`) ou d'une playlist M3U. */
data class RemoteStream(
    val remoteId: String,
    val name: String,
    val icon: String?,
    val categoryId: String?,
    val epgChannelId: String?,
    val tvArchive: Boolean,
    val num: Int?,
    val containerExt: String?,
    val rating: String?,
    val added: Long?,
    val directUrl: String? = null,
)

enum class XtreamErrorKind { INVALID_URL, NETWORK, AUTH, ACCOUNT, NOT_XTREAM, HTTP, PARSE }

/** Erreur réseau ou serveur, avec un message utilisateur en français (jamais d'identifiants). */
class XtreamException(val kind: XtreamErrorKind, message: String, cause: Throwable? = null) :
    Exception(message, cause)
