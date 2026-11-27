package com.myiptv.tv.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import com.myiptv.tv.data.db.AppDatabase
import com.myiptv.tv.data.db.FavoriteChannelEntity
import com.myiptv.tv.data.db.RecentEntity
import com.myiptv.tv.data.db.toDomain
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.domain.prefs.FavoriteResolver
import com.myiptv.tv.domain.prefs.StreamKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Chaînes favorites et récemment regardées. */
@Singleton
class FavoritesRepository @Inject constructor(private val db: AppDatabase) {

    private val favoriteDao = db.favoriteDao()
    private val recentDao = db.recentDao()
    private val streamDao = db.streamDao()

    fun favorites(accountId: Long, type: ContentType): Flow<List<StreamItem>> =
        favoriteDao.observeStreams(accountId, type).map { list -> list.map { it.toDomain() } }

    suspend fun favoritesList(accountId: Long, type: ContentType): List<StreamItem> =
        favoriteDao.listStreams(accountId, type).map { it.toDomain() }

    fun recents(accountId: Long, type: ContentType = ContentType.LIVE): Flow<List<StreamItem>> =
        recentDao.observeStreams(accountId, type, RECENTS_LIMIT).map { list -> list.map { it.toDomain() } }

    suspend fun recentsList(accountId: Long, type: ContentType = ContentType.LIVE): List<StreamItem> =
        recentDao.listStreams(accountId, type, RECENTS_LIMIT).map { it.toDomain() }

    fun isFavorite(item: StreamItem): Flow<Boolean> =
        favoriteDao.observeIsFavorite(item.accountId, item.type, item.remoteId)

    suspend fun isFavoriteNow(item: StreamItem): Boolean =
        favoriteDao.isFavorite(item.accountId, item.type, item.remoteId)

    /** Ajoute ou retire des favoris ; retourne le nouvel état. */
    suspend fun toggle(item: StreamItem): Boolean = db.withTransaction {
        if (favoriteDao.isFavorite(item.accountId, item.type, item.remoteId)) {
            favoriteDao.delete(item.accountId, item.type, item.remoteId)
            false
        } else {
            favoriteDao.insert(
                FavoriteChannelEntity(
                    accountId = item.accountId,
                    type = item.type,
                    remoteId = item.remoteId,
                    normName = item.normName,
                    sortOrder = favoriteDao.maxSortOrder(item.accountId, item.type) + 1,
                ),
            )
            true
        }
    }

    /** Supprime toutes les chaînes, films et séries favoris du compte. */
    suspend fun clearFavorites(accountId: Long) = favoriteDao.deleteAccount(accountId)

    /** Vide l'historique des chaînes regardées (ligne « Récents »). */
    suspend fun clearRecents(accountId: Long) = recentDao.deleteAccount(accountId)

    suspend fun removeRecent(item: StreamItem) = recentDao.delete(item.accountId, item.type, item.remoteId)

    suspend fun addRecent(item: StreamItem) {
        db.withTransaction {
            recentDao.upsert(RecentEntity(accountId = item.accountId, type = item.type, remoteId = item.remoteId, normName = item.normName))
            recentDao.trim(item.accountId, RECENTS_KEEP)
        }
    }

    /** Après un rafraîchissement : relie les favoris/récents dont le stream_id a changé (par nom normalisé). */
    suspend fun resolveAfterRefresh(accountId: Long) {
        val exists: suspend (ContentType, String) -> Boolean = { type, remoteId -> streamDao.existsActive(accountId, type, remoteId) }
        val byName: suspend (ContentType, String) -> String? = { type, name -> streamDao.findActiveRemoteIdByName(accountId, type, name) }

        val favorites = favoriteDao.all(accountId).map { StreamKey(it.id, it.type, it.remoteId, it.normName) }
        FavoriteResolver.resolve(favorites, exists, byName).forEach { (id, remoteId) ->
            try {
                favoriteDao.updateRemoteId(id, remoteId)
            } catch (_: SQLiteConstraintException) {
                // La nouvelle chaîne est déjà en favori.
            }
        }
        val recents = recentDao.all(accountId).map { StreamKey(it.id, it.type, it.remoteId, it.normName) }
        FavoriteResolver.resolve(recents, exists, byName).forEach { (id, remoteId) ->
            try {
                recentDao.updateRemoteId(id, remoteId)
            } catch (_: SQLiteConstraintException) {
            }
        }
    }

    companion object {
        const val RECENTS_LIMIT = 20
        private const val RECENTS_KEEP = 40
    }
}
