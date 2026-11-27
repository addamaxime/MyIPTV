package com.myiptv.tv.ui.navigation

import android.net.Uri
import com.myiptv.tv.domain.model.ContentType

/** Routes de navigation (chaînes de caractères, arguments encodés). */
object Routes {
    const val WELCOME = "welcome"
    const val HOME = "home"
    const val ADD_ACCOUNT = "add_account"
    const val ACCOUNTS = "accounts"
    const val ACCOUNT_INFO = "account_info"
    const val SETTINGS = "settings"
    const val HIDDEN_GROUPS = "hidden_groups"
    const val HIDE_RULES = "hide_rules"
    const val FAVORITE_ORDER = "favorite_order"
    const val SEARCH = "search"

    const val GROUP = "group/{type}/{remoteId}"
    fun group(type: ContentType, remoteId: String) = "group/${type.name}/${Uri.encode(remoteId)}"

    const val PLAYER = "player/{streamId}?ctx={ctx}&resume={resume}"
    fun player(streamId: Long, context: String, resume: Boolean = false) =
        "player/$streamId?ctx=${Uri.encode(context)}&resume=$resume"

    const val EPISODE = "episode/{streamId}/{episodeId}?ext={ext}&title={title}&resume={resume}"
    fun episode(seriesStreamId: Long, episodeId: String, ext: String?, title: String, resume: Boolean) =
        "episode/$seriesStreamId/${Uri.encode(episodeId)}?ext=${Uri.encode(ext ?: "")}&title=${Uri.encode(title)}&resume=$resume"

    const val BROWSE = "browse/{type}"
    fun browse(type: ContentType) = "browse/${type.name}"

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
