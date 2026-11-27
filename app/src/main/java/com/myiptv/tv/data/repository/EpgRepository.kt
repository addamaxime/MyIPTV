package com.myiptv.tv.data.repository

import android.util.LruCache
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

/**
 * Programme en cours / suivant. Source : guide XMLTV importé (si activé), sinon `get_short_epg`
 * mis en cache 10 minutes en mémoire.
 */
@Singleton
class EpgRepository @Inject constructor(
    db: AppDatabase,
    private val api: XtreamApi,
    private val accounts: AccountRepository,
) {
    private val programDao = db.epgProgramDao()

    private data class CacheEntry(val fetchedAt: Long, val entries: List<EpgEntry>)

    private val cache = LruCache<String, CacheEntry>(400)

    suspend fun nowNext(item: StreamItem): NowNext? {
        if (item.type != ContentType.LIVE) return null
        val now = System.currentTimeMillis()

        item.epgChannelId?.takeIf { it.isNotBlank() }?.let { channelId ->
            val programs = programDao.upcoming(item.accountId, channelId, now, 3)
            if (programs.isNotEmpty()) {
                return toNowNext(programs.map { EpgEntry(it.title, it.description, it.startMs, it.endMs) }, now)
            }
        }

        val credentials = accounts.credentials(item.accountId) as? Credentials.Xtream ?: return null
        val key = "${item.accountId}:${item.remoteId}"
        val cached = cache.get(key)
        val entries = if (cached != null && now - cached.fetchedAt < CACHE_MS &&
            cached.entries.any { it.endMs > now }
        ) {
            cached.entries
        } else {
            try {
                api.shortEpg(credentials, item.remoteId, 4).also { cache.put(key, CacheEntry(now, it)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                cache.put(key, CacheEntry(now, emptyList()))
                emptyList()
            }
        }
        return toNowNext(entries, now)
    }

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
        const val CACHE_MS = 10L * 60 * 1000
    }
}
