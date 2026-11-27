package com.myiptv.tv.data.remote.m3u

import com.myiptv.tv.domain.model.ContentType
import java.security.MessageDigest

/**
 * Les URLs d'une playlist M3U contiennent souvent les identifiants en clair (`/user/pass/123`).
 * Avant stockage en base, ils sont remplacés par des jetons `{u}` / `{p}` ; ils sont réinjectés
 * au moment de la lecture à partir des identifiants chiffrés du compte.
 */
object M3uUrls {

    const val USER_TOKEN = "{u}"
    const val PASS_TOKEN = "{p}"

    fun toTemplate(url: String, username: String?, password: String?): String {
        if (username.isNullOrEmpty() && password.isNullOrEmpty()) return url
        val queryStart = url.indexOf('?')
        val path = if (queryStart >= 0) url.substring(0, queryStart) else url
        val query = if (queryStart >= 0) url.substring(queryStart + 1) else null
        val schemeEnd = path.indexOf("://").let { if (it >= 0) it + 3 else 0 }
        val prefix = path.substring(0, schemeEnd)
        val segments = path.substring(schemeEnd).split('/').mapIndexed { index, segment ->
            when {
                index == 0 -> segment // hôte:port
                !username.isNullOrEmpty() && segment == username -> USER_TOKEN
                !password.isNullOrEmpty() && segment == password -> PASS_TOKEN
                else -> segment
            }
        }
        val newQuery = query?.split('&')?.joinToString("&") { param ->
            val key = param.substringBefore('=')
            val value = param.substringAfter('=', "")
            when {
                key.equals("username", true) && value == username -> "$key=$USER_TOKEN"
                key.equals("password", true) && value == password -> "$key=$PASS_TOKEN"
                else -> param
            }
        }
        return prefix + segments.joinToString("/") + (newQuery?.let { "?$it" } ?: "")
    }

    fun fromTemplate(template: String, username: String?, password: String?): String {
        var out = template
        if (username != null) out = out.replace(USER_TOKEN, username)
        if (password != null) out = out.replace(PASS_TOKEN, password)
        return out
    }

    /** Type de contenu deviné à partir du chemin (convention Xtream). */
    fun guessType(url: String): ContentType {
        val lower = url.lowercase()
        return when {
            "/movie/" in lower -> ContentType.VOD
            "/series/" in lower -> ContentType.VOD
            else -> ContentType.LIVE
        }
    }

    /** Identifiant stable d'une entrée : numéro de flux final s'il existe, sinon empreinte de l'URL. */
    fun stableId(url: String): String {
        val last = url.substringBefore('?').substringAfterLast('/')
        val base = last.substringBeforeLast('.')
        if (base.isNotEmpty() && base.all { it.isDigit() }) return base
        val digest = MessageDigest.getInstance("SHA-1").digest(url.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    fun containerExtension(url: String): String? {
        val last = url.substringBefore('?').substringAfterLast('/')
        val ext = last.substringAfterLast('.', "")
        return ext.takeIf { it.isNotEmpty() && it.length <= 5 }?.lowercase()
    }
}
