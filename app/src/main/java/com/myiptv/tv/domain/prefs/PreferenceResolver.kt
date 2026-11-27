package com.myiptv.tv.domain.prefs

import com.myiptv.tv.domain.model.ContentType

/** Clé d'une catégorie fraîchement importée. */
data class CategoryKey(
    val id: Long,
    val type: ContentType,
    val remoteId: String,
    val normName: String,
)

/** Préférence utilisateur stockée indépendamment de la playlist. */
data class CategoryPreference(
    val id: Long,
    val type: ContentType,
    val normName: String,
    val remoteId: String?,
    val hidden: Boolean,
    val favorite: Boolean,
    val favOrder: Int,
    val customName: String?,
)

data class ResolvedCategory(
    val categoryId: Long,
    val hidden: Boolean,
    val hiddenByRule: String?,
    val favorite: Boolean,
    val favOrder: Int,
    val customName: String?,
)

data class PreferenceResolution(
    val categories: List<ResolvedCategory>,
    /** Préférences à mettre à jour : id de préférence → nouveau category_id. */
    val remoteIdUpdates: Map<Long, String>,
    /** Préférences retrouvées par category_id (groupe renommé par le fournisseur) : id → nouveau nom normalisé. */
    val normNameUpdates: Map<Long, String>,
)

/**
 * Réapplique les préférences après un rafraîchissement.
 *
 * Clé principale : type + nom normalisé (les `category_id` changent quand le fournisseur régénère
 * sa playlist). Clé secondaire : `category_id`, utilisée **uniquement** pour les préférences dont le
 * nom n'existe plus (groupe renommé), afin qu'un identifiant réattribué à un autre groupe
 * n'hérite pas des préférences d'un groupe différent.
 */
object PreferenceResolver {

    fun resolve(
        categories: List<CategoryKey>,
        preferences: List<CategoryPreference>,
        normalizedRules: List<String>,
    ): PreferenceResolution {
        val byName = HashMap<Pair<ContentType, String>, CategoryPreference>()
        for (p in preferences) byName.putIfAbsent(p.type to p.normName, p)

        val currentNames = HashSet<Pair<ContentType, String>>()
        for (c in categories) currentNames.add(c.type to c.normName)

        val orphanByRemote = HashMap<Pair<ContentType, String>, CategoryPreference>()
        for (p in preferences) {
            val remote = p.remoteId ?: continue
            if ((p.type to p.normName) !in currentNames) orphanByRemote.putIfAbsent(p.type to remote, p)
        }

        val rules = normalizedRules.map { it.trim() }.filter { it.isNotEmpty() }
        val remoteUpdates = HashMap<Long, String>()
        val nameUpdates = HashMap<Long, String>()

        val resolved = categories.map { cat ->
            val prefByName = byName[cat.type to cat.normName]
            val pref = prefByName ?: orphanByRemote[cat.type to cat.remoteId]
            if (pref != null) {
                if (pref.remoteId != cat.remoteId) remoteUpdates[pref.id] = cat.remoteId
                if (prefByName == null && pref.normName != cat.normName) nameUpdates[pref.id] = cat.normName
            }
            val rule = rules.firstOrNull { cat.normName.contains(it) }
            ResolvedCategory(
                categoryId = cat.id,
                hidden = pref?.hidden == true || rule != null,
                hiddenByRule = rule,
                favorite = pref?.favorite == true,
                favOrder = pref?.favOrder ?: 0,
                customName = pref?.customName?.takeIf { it.isNotBlank() },
            )
        }
        return PreferenceResolution(resolved, remoteUpdates, nameUpdates)
    }
}

/** Favori / récent à relier à une chaîne après rafraîchissement. */
data class StreamKey(val id: Long, val type: ContentType, val remoteId: String, val normName: String)

/**
 * Les chaînes favorites sont indexées par `stream_id` ; si l'identifiant a disparu,
 * on retrouve la chaîne par son nom normalisé. Retourne id → nouveau stream_id.
 */
object FavoriteResolver {
    suspend fun resolve(
        keys: List<StreamKey>,
        exists: suspend (ContentType, String) -> Boolean,
        findRemoteIdByName: suspend (ContentType, String) -> String?,
    ): Map<Long, String> {
        val updates = LinkedHashMap<Long, String>()
        for (key in keys) {
            if (exists(key.type, key.remoteId)) continue
            if (key.normName.isEmpty()) continue
            val newRemote = findRemoteIdByName(key.type, key.normName) ?: continue
            if (newRemote != key.remoteId) updates[key.id] = newRemote
        }
        return updates
    }
}
