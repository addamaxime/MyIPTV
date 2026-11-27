package com.myiptv.tv.data.repository

import com.myiptv.tv.data.db.AppDatabase
import com.myiptv.tv.data.db.PlaybackPositionEntity
import com.myiptv.tv.data.db.toDomain
import com.myiptv.tv.data.remote.xtream.XtreamApi
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.Credentials
import com.myiptv.tv.domain.model.Episode
import com.myiptv.tv.domain.model.SeriesInfo
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.domain.model.VodInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class ResumePoint(val positionMs: Long, val durationMs: Long) {
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** Entrée de « Continuer à regarder » : un film, ou une série avec l'épisode en cours. */
data class ContinueItem(val item: StreamItem, val episodeId: String?, val point: ResumePoint) {
    val key: String get() = "${item.type.name}:${item.remoteId}"
}

/** Fiches films / séries et reprise de lecture. */
@Singleton
class VodRepository @Inject constructor(
    db: AppDatabase,
    private val api: XtreamApi,
    private val accounts: AccountRepository,
) {
    private val positionDao = db.playbackPositionDao()
    private val streamDao = db.streamDao()

    suspend fun vodInfo(item: StreamItem): VodInfo? {
        val credentials = accounts.credentials(item.accountId) as? Credentials.Xtream ?: return null
        return api.vodInfo(credentials, item.remoteId)
    }

    suspend fun seriesInfo(item: StreamItem): SeriesInfo? {
        val credentials = accounts.credentials(item.accountId) as? Credentials.Xtream ?: return null
        return api.seriesInfo(credentials, item.remoteId)
    }

    /** Enregistre la position ; au-delà de 95 % le contenu est considéré comme vu (position effacée). */
    suspend fun savePosition(
        accountId: Long,
        type: ContentType,
        remoteId: String,
        parentId: String?,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (durationMs > 0 && positionMs > durationMs * 0.95) {
            positionDao.delete(accountId, type, remoteId)
            return
        }
        if (positionMs < MIN_POSITION_MS) return
        positionDao.upsert(PlaybackPositionEntity(accountId, type, remoteId, parentId, positionMs, durationMs))
    }

    suspend fun resumePoint(accountId: Long, type: ContentType, remoteId: String): ResumePoint? =
        positionDao.get(accountId, type, remoteId)?.let { ResumePoint(it.positionMs, it.durationMs) }

    fun observePosition(accountId: Long, type: ContentType, remoteId: String): Flow<PlaybackPositionEntity?> =
        positionDao.observe(accountId, type, remoteId)

    fun observeSeriesPositions(accountId: Long, seriesRemoteId: String): Flow<List<PlaybackPositionEntity>> =
        positionDao.observeByParent(accountId, seriesRemoteId)

    /**
     * Films et épisodes commencés (entre 1 % et 95 %), du plus récent au plus ancien.
     * Une série n'apparaît qu'une fois, avec son dernier épisode regardé.
     */
    fun continueWatching(accountId: Long): Flow<List<ContinueItem>> =
        positionDao.observeRecent(accountId, RECENT_POSITIONS).map { positions ->
            positions.mapNotNull { position ->
                val point = ResumePoint(position.positionMs, position.durationMs)
                if (point.fraction !in 0.01f..0.95f) return@mapNotNull null
                when (position.type) {
                    ContentType.VOD -> streamDao.findActive(accountId, ContentType.VOD, position.remoteId)
                        ?.let { ContinueItem(it.toDomain(), null, point) }
                    ContentType.SERIES -> position.parentId
                        ?.let { streamDao.findActive(accountId, ContentType.SERIES, it) }
                        ?.let { ContinueItem(it.toDomain(), position.remoteId, point) }
                    ContentType.LIVE -> null
                }
            }.distinctBy { it.key }.take(CONTINUE_MAX)
        }

    /** Retire une entrée de « Continuer à regarder » (efface la position enregistrée). */
    suspend fun forget(entry: ContinueItem) = forgetProgress(entry.item)

    /**
     * Efface la progression d'un film, ou de tous les épisodes commencés d'une série
     * (sinon un autre épisode réapparaîtrait aussitôt dans « Continuer à regarder »).
     */
    suspend fun forgetProgress(item: StreamItem) {
        when (item.type) {
            ContentType.SERIES -> positionDao.deleteByParent(item.accountId, item.remoteId)
            ContentType.VOD -> positionDao.delete(item.accountId, ContentType.VOD, item.remoteId)
            ContentType.LIVE -> Unit
        }
    }

    /** Retrouve un épisode dans la fiche de la série (pour le relancer directement). */
    suspend fun findEpisode(series: StreamItem, episodeId: String): Episode? =
        seriesInfo(series)?.episodes?.values?.flatten()?.firstOrNull { it.id == episodeId }

    private companion object {
        const val RECENT_POSITIONS = 60
        const val CONTINUE_MAX = 20
        const val MIN_POSITION_MS = 15_000L
    }
}
