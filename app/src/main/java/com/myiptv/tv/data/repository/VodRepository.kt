package com.myiptv.tv.data.repository

import com.myiptv.tv.data.db.AppDatabase
import com.myiptv.tv.data.db.PlaybackPositionEntity
import com.myiptv.tv.data.remote.xtream.XtreamApi
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.Credentials
import com.myiptv.tv.domain.model.SeriesInfo
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.domain.model.VodInfo
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

data class ResumePoint(val positionMs: Long, val durationMs: Long) {
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** Fiches films / séries et reprise de lecture. */
@Singleton
class VodRepository @Inject constructor(
    db: AppDatabase,
    private val api: XtreamApi,
    private val accounts: AccountRepository,
) {
    private val positionDao = db.playbackPositionDao()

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

    private companion object {
        const val MIN_POSITION_MS = 15_000L
    }
}
