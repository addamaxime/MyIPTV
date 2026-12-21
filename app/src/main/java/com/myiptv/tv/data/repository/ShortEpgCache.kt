package com.myiptv.tv.data.repository

import com.myiptv.tv.domain.model.EpgEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Mémoire des guides courts (`get_short_epg`), une entrée par chaîne.
 * Pour les listes, une chaîne sans guide est retenue elle aussi, sinon elle serait redemandée à chaque
 * affichage. Après une erreur, on garde ce qu'on savait encore et on réessaie une minute plus tard.
 */
class ShortEpgCache(private val clock: () -> Long = System::currentTimeMillis) {

    private data class Entry(val expiresAt: Long, val programs: List<EpgEntry>)

    private val entries = object : LinkedHashMap<String, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) = size > MAX_ENTRIES
    }

    /** Les listes de chaînes se partagent ces places, pour ne pas surcharger le serveur. */
    private val listSlots = Semaphore(MAX_PARALLEL)

    private fun entry(key: String): Entry? = synchronized(entries) { entries[key] }

    /** Programmes connus et pas encore terminés, même s'il est temps de les redemander ; vide sinon. */
    fun known(key: String): List<EpgEntry> {
        val now = clock()
        return entry(key)?.programs.orEmpty().filter { it.endMs > now }
    }

    /** Réponse à réutiliser telle quelle (vide : chaîne sans guide), ou null s'il faut la (re)demander. */
    private fun fresh(key: String): List<EpgEntry>? {
        val entry = entry(key)?.takeIf { clock() < it.expiresAt } ?: return null
        return known(key).takeIf { it.isNotEmpty() || entry.programs.isEmpty() }
    }

    /**
     * [forList] : demande d'une liste de chaînes, avec un nombre de places limité. Sinon c'est le lecteur :
     * servi tout de suite, et une réponse vide ou une erreur retenue par une liste ne l'empêche pas de demander.
     */
    suspend fun get(key: String, forList: Boolean, fetch: suspend () -> List<EpgEntry>): List<EpgEntry> {
        if (!forList) return fresh(key)?.takeIf { it.isNotEmpty() } ?: load(key, fetch)
        // Seconde lecture : une autre ligne a pu charger la même chaîne pendant l'attente (favorite et récente).
        return fresh(key) ?: listSlots.withPermit { fresh(key) ?: load(key, fetch) }
    }

    private suspend fun load(key: String, fetch: suspend () -> List<EpgEntry>): List<EpgEntry> {
        try {
            val programs = fetch()
            val now = clock()
            put(key, programs.filter { it.endMs > now })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            put(key, known(key), ERROR_MS)
        }
        return known(key)
    }

    fun put(key: String, programs: List<EpgEntry>, durationMs: Long = CACHE_MS) {
        synchronized(entries) { entries[key] = Entry(clock() + durationMs, programs) }
    }

    companion object {
        const val MAX_PARALLEL = 3
        const val CACHE_MS = 10L * 60 * 1000
        const val ERROR_MS = 60L * 1000
        private const val MAX_ENTRIES = 400
    }
}
