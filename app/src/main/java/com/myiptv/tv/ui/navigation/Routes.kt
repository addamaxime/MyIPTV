package com.myiptv.tv.ui.navigation

import android.net.Uri
import com.myiptv.tv.domain.model.ContentType

/** Routes de navigation (chaînes de caractères, arguments encodés). */
object Routes {
    const val WELCOME = "welcome"
    /** Accueil : les deux blocs « Chaînes » et « Films & Séries ». */
    const val START = "start"
    /** Écran « Chaînes » (TV en direct). */
    const val HOME = "home"
    const val ADD_ACCOUNT = "add_account"
    const val ACCOUNTS = "accounts"
    const val ACCOUNT_INFO = "account_info"
    const val SETTINGS = "settings"
    const val HIDDEN_GROUPS = "hidden_groups"
    const val HIDE_RULES = "hide_rules"
    const val FAVORITE_ORDER = "favorite_order"
    /** Recherche propre à un onglet : [ContentType.LIVE] (chaînes) ou [ContentType.VOD] (films et séries). */
    const val SEARCH = "search/{scope}?group={group}"
    fun search(scope: ContentType) = "search/${scope.name}"

    /** Recherche limitée à un groupe de films ou de séries. */
    fun searchInGroup(type: ContentType, remoteId: String) = "search/${type.name}?group=${Uri.encode(remoteId)}"

    const val GROUP = "group/{type}/{remoteId}"
    fun group(type: ContentType, remoteId: String) = "group/${type.name}/${Uri.encode(remoteId)}"

    /** Lecteur. Replay : cs = début (heure serveur, yyyy-MM-dd:HH-mm), cd = durée (min), ct = titre. */
    const val PLAYER = "player/{streamId}?ctx={ctx}&resume={resume}&cs={cs}&cd={cd}&ct={ct}"
    fun player(streamId: Long, context: String, resume: Boolean = false) =
        "player/$streamId?ctx=${Uri.encode(context)}&resume=$resume"

    fun catchupPlayer(streamId: Long, serverStart: String, durationMinutes: Int, title: String) =
        "player/$streamId?ctx=${PlayContext.SINGLE}&cs=${Uri.encode(serverStart)}&cd=$durationMinutes&ct=${Uri.encode(title)}"

    const val CATCHUP = "catchup/{streamId}"
    fun catchup(streamId: Long) = "catchup/$streamId"

    const val EPISODE = "episode/{streamId}/{episodeId}?ext={ext}&title={title}&resume={resume}"
    fun episode(seriesStreamId: Long, episodeId: String, ext: String?, title: String, resume: Boolean) =
        "episode/$seriesStreamId/${Uri.encode(episodeId)}?ext=${Uri.encode(ext ?: "")}&title=${Uri.encode(title)}&resume=$resume"

    /** Écran « Films & Séries » (le choix Tout / Films / Séries se fait dans l'écran). */
    const val BROWSE = "browse"

    const val MOVIE = "movie/{streamId}"
    fun movie(streamId: Long) = "movie/$streamId"

    const val SERIES = "series/{streamId}"
    fun series(streamId: Long) = "series/$streamId"
}

/** Contextes de zapping transmis au lecteur. */
object PlayContext {
    const val FAVORITES = "fav"
    const val RECENTS = "recent"
    const val SINGLE = "single"
    fun category(remoteId: String) = "cat:$remoteId"
}
