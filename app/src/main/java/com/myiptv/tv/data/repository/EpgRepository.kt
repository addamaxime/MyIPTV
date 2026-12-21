package com.myiptv.tv.data.repository

import com.myiptv.tv.core.log.SafeLog
import com.myiptv.tv.data.db.AppDatabase
import com.myiptv.tv.data.remote.xtream.XtreamApi
import com.myiptv.tv.domain.model.CatchupProgram
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.Credentials
import com.myiptv.tv.domain.model.EpgEntry
import com.myiptv.tv.domain.model.NowNext
import com.myiptv.tv.domain.model.StreamItem
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/** Guide des listes de chaînes. */
interface ChannelGuide {
    /** Réponse déjà en mémoire, sans attendre ; null sinon. */
    fun cachedNowNext(item: StreamItem): NowNext?

    /** Comme [EpgRepository.nowNext], avec un nombre limité de demandes simultanées au serveur. */
    suspend fun listNowNext(item: StreamItem): NowNext?
}

/**
 * Programme en cours / suivant. Source : guide XMLTV importé (si activé), sinon `get_short_epg`
 * mis en cache 10 minutes en mémoire.
 */
@Singleton
class EpgRepository @Inject constructor(
    db: AppDatabase,
    private val api: XtreamApi,
    private val accounts: AccountRepository,
) : ChannelGuide {
    private val programDao = db.epgProgramDao()

    private val cache = ShortEpgCache()

    /** Derniers programmes lus dans le guide XMLTV, pour réafficher une ligne sans attendre la base. */
    private val xmltvCache = ShortEpgCache()

    override fun cachedNowNext(item: StreamItem): NowNext? {
        val key = cacheKey(item)
        return toNowNext(xmltvCache.known(key).ifEmpty { cache.known(key) }, System.currentTimeMillis())
    }

    /** Le guide est facultatif : une erreur (compte supprimé, identifiants illisibles…) ne doit jamais sortir d'ici. */
    override suspend fun listNowNext(item: StreamItem): NowNext? = try {
        nowNext(item, forList = true)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SafeLog.w(TAG, "Guide indisponible", e)
        cachedNowNext(item)
    }

    suspend fun nowNext(item: StreamItem): NowNext? = nowNext(item, forList = false)

    private suspend fun nowNext(item: StreamItem, forList: Boolean): NowNext? {
        if (item.type != ContentType.LIVE) return null
        val now = System.currentTimeMillis()

        item.epgChannelId?.takeIf { it.isNotBlank() }?.let { channelId ->
            val programs = programDao.upcoming(item.accountId, channelId, now, 3)
            if (programs.isNotEmpty()) {
                val entries = programs.map { EpgEntry(it.title, it.description, it.startMs, it.endMs) }
                xmltvCache.put(cacheKey(item), entries)
                return toNowNext(entries, now)
            }
        }

        val credentials = accounts.credentials(item.accountId) as? Credentials.Xtream ?: return null
        val entries = cache.get(cacheKey(item), forList) {
            api.shortEpg(credentials, item.remoteId, 4, callTimeoutMs = if (forList) LIST_TIMEOUT_MS else 0)
        }
        // Heure relue : la réponse a pu attendre son tour.
        return toNowNext(entries, System.currentTimeMillis())
    }

    private fun cacheKey(item: StreamItem) = "${item.accountId}:${item.remoteId}"

    /**
     * Programmes disponibles en replay (déjà diffusés ou en cours, à revoir depuis le début),
     * du plus récent au plus ancien. Si le serveur renseigne `has_archive`, seuls les programmes
     * archivés sont proposés ; sinon tous les programmes passés.
     */
    suspend fun catchup(item: StreamItem): List<CatchupProgram> {
        if (item.type != ContentType.LIVE) return emptyList()
        val credentials = accounts.credentials(item.accountId) as? Credentials.Xtream ?: return emptyList()
        val now = System.currentTimeMillis()
        val all = api.archiveEpg(credentials, item.remoteId)
        val started = all.filter { it.startMs <= now }
        val withFlag = started.any { it.hasArchive != null }
        val available = if (withFlag) started.filter { it.hasArchive == true } else started
        return available.distinctBy { it.startMs }.sortedByDescending { it.startMs }
    }

    private fun toNowNext(entries: List<EpgEntry>, now: Long): NowNext? {
        val upcoming = entries.filter { it.endMs > now }.sortedBy { it.startMs }
        if (upcoming.isEmpty()) return null
        val current = upcoming.firstOrNull { it.isOnAir(now) }
        val next = if (current != null) upcoming.firstOrNull { it.startMs >= current.endMs } else upcoming.first()
        return NowNext(current, next)
    }

    private companion object {
        const val TAG = "Epg"

        /** Durée maximale d'une demande de liste, réponse comprise : un serveur bloqué ne garde pas une place. */
        const val LIST_TIMEOUT_MS = 10_000L
    }
}
