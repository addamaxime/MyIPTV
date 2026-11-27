package com.myiptv.tv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.myiptv.tv.domain.model.ContentType
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryPrefDao {

    @Query("SELECT * FROM category_prefs WHERE accountId = :accountId")
    suspend fun all(accountId: Long): List<CategoryPrefEntity>

    @Query("SELECT * FROM category_prefs WHERE accountId = :accountId AND type = :type AND normName = :normName LIMIT 1")
    suspend fun find(accountId: Long, type: ContentType, normName: String): CategoryPrefEntity?

    @Query("SELECT * FROM category_prefs WHERE accountId = :accountId AND type = :type AND favorite = 1 ORDER BY favOrder")
    suspend fun favorites(accountId: Long, type: ContentType): List<CategoryPrefEntity>

    @Query("SELECT COALESCE(MAX(favOrder), 0) FROM category_prefs WHERE accountId = :accountId AND type = :type AND favorite = 1")
    suspend fun maxFavOrder(accountId: Long, type: ContentType): Int

    @Insert
    suspend fun insert(pref: CategoryPrefEntity): Long

    @Update
    suspend fun update(pref: CategoryPrefEntity)

    @Query("UPDATE category_prefs SET remoteId = :remoteId WHERE id = :id")
    suspend fun updateRemoteId(id: Long, remoteId: String)

    @Query("UPDATE category_prefs SET normName = :normName WHERE id = :id")
    suspend fun updateNormName(id: Long, normName: String)

    @Query("UPDATE category_prefs SET favOrder = :favOrder WHERE id = :id")
    suspend fun updateFavOrder(id: Long, favOrder: Int)

    @Query("UPDATE category_prefs SET favorite = 0, favOrder = 0 WHERE accountId = :accountId")
    suspend fun clearFavorites(accountId: Long)

    @Query("DELETE FROM category_prefs WHERE accountId = :accountId")
    suspend fun deleteAccount(accountId: Long)
}

@Dao
interface HideRuleDao {

    @Query("SELECT * FROM hide_rules ORDER BY createdAt")
    fun observeAll(): Flow<List<HideRuleEntity>>

    @Query("SELECT * FROM hide_rules")
    suspend fun all(): List<HideRuleEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(rule: HideRuleEntity): Long

    @Query("DELETE FROM hide_rules WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface FavoriteDao {

    @Query(
        "SELECT s.* FROM favorite_channels f " +
            "JOIN streams s ON s.accountId = f.accountId AND s.type = f.type AND s.remoteId = f.remoteId " +
            "JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE f.accountId = :accountId AND f.type = :type GROUP BY f.id ORDER BY f.sortOrder, f.addedAt",
    )
    fun observeStreams(accountId: Long, type: ContentType): Flow<List<StreamEntity>>

    @Query(
        "SELECT s.* FROM favorite_channels f " +
            "JOIN streams s ON s.accountId = f.accountId AND s.type = f.type AND s.remoteId = f.remoteId " +
            "JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE f.accountId = :accountId AND f.type = :type GROUP BY f.id ORDER BY f.sortOrder, f.addedAt",
    )
    suspend fun listStreams(accountId: Long, type: ContentType): List<StreamEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_channels WHERE accountId = :accountId AND type = :type AND remoteId = :remoteId)")
    fun observeIsFavorite(accountId: Long, type: ContentType, remoteId: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_channels WHERE accountId = :accountId AND type = :type AND remoteId = :remoteId)")
    suspend fun isFavorite(accountId: Long, type: ContentType, remoteId: String): Boolean

    @Query("SELECT COALESCE(MAX(sortOrder), 0) FROM favorite_channels WHERE accountId = :accountId AND type = :type")
    suspend fun maxSortOrder(accountId: Long, type: ContentType): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(favorite: FavoriteChannelEntity): Long

    @Query("DELETE FROM favorite_channels WHERE accountId = :accountId AND type = :type AND remoteId = :remoteId")
    suspend fun delete(accountId: Long, type: ContentType, remoteId: String)

    @Query("SELECT * FROM favorite_channels WHERE accountId = :accountId")
    suspend fun all(accountId: Long): List<FavoriteChannelEntity>

    @Query("UPDATE favorite_channels SET remoteId = :remoteId WHERE id = :id")
    suspend fun updateRemoteId(id: Long, remoteId: String)

    @Query("DELETE FROM favorite_channels WHERE accountId = :accountId")
    suspend fun deleteAccount(accountId: Long)
}

@Dao
interface RecentDao {

    @Query(
        "SELECT s.* FROM recents r " +
            "JOIN streams s ON s.accountId = r.accountId AND s.type = r.type AND s.remoteId = r.remoteId " +
            "JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE r.accountId = :accountId AND r.type = :type GROUP BY r.id ORDER BY r.watchedAt DESC LIMIT :limit",
    )
    fun observeStreams(accountId: Long, type: ContentType, limit: Int): Flow<List<StreamEntity>>

    @Query(
        "SELECT s.* FROM recents r " +
            "JOIN streams s ON s.accountId = r.accountId AND s.type = r.type AND s.remoteId = r.remoteId " +
            "JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE r.accountId = :accountId AND r.type = :type GROUP BY r.id ORDER BY r.watchedAt DESC LIMIT :limit",
    )
    suspend fun listStreams(accountId: Long, type: ContentType, limit: Int): List<StreamEntity>

    /** REPLACE : la ligne existante (même chaîne) est remplacée avec la nouvelle date. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(recent: RecentEntity)

    @Query(
        "DELETE FROM recents WHERE accountId = :accountId AND id NOT IN " +
            "(SELECT id FROM recents WHERE accountId = :accountId ORDER BY watchedAt DESC LIMIT :keep)",
    )
    suspend fun trim(accountId: Long, keep: Int)

    @Query("DELETE FROM recents WHERE accountId = :accountId AND type = :type AND remoteId = :remoteId")
    suspend fun delete(accountId: Long, type: ContentType, remoteId: String)

    @Query("SELECT * FROM recents WHERE accountId = :accountId")
    suspend fun all(accountId: Long): List<RecentEntity>

    @Query("UPDATE recents SET remoteId = :remoteId WHERE id = :id")
    suspend fun updateRemoteId(id: Long, remoteId: String)

    @Query("DELETE FROM recents WHERE accountId = :accountId")
    suspend fun deleteAccount(accountId: Long)
}

@Dao
interface PlaybackPositionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(position: PlaybackPositionEntity)

    @Query("SELECT * FROM playback_positions WHERE accountId = :accountId AND type = :type AND remoteId = :remoteId")
    suspend fun get(accountId: Long, type: ContentType, remoteId: String): PlaybackPositionEntity?

    @Query("SELECT * FROM playback_positions WHERE accountId = :accountId AND type = :type AND remoteId = :remoteId")
    fun observe(accountId: Long, type: ContentType, remoteId: String): Flow<PlaybackPositionEntity?>

    @Query("SELECT * FROM playback_positions WHERE accountId = :accountId ORDER BY updatedAt DESC LIMIT :limit")
    fun observeRecent(accountId: Long, limit: Int): Flow<List<PlaybackPositionEntity>>

    @Query("SELECT * FROM playback_positions WHERE accountId = :accountId AND parentId = :parentId")
    fun observeByParent(accountId: Long, parentId: String): Flow<List<PlaybackPositionEntity>>

    @Query("DELETE FROM playback_positions WHERE accountId = :accountId AND type = :type AND remoteId = :remoteId")
    suspend fun delete(accountId: Long, type: ContentType, remoteId: String)

    @Query("DELETE FROM playback_positions WHERE accountId = :accountId AND parentId = :parentId")
    suspend fun deleteByParent(accountId: Long, parentId: String)

    @Query("DELETE FROM playback_positions WHERE accountId = :accountId")
    suspend fun deleteAccount(accountId: Long)
}

@Dao
interface EpgProgramDao {

    @Insert
    suspend fun insertAll(items: List<EpgProgramEntity>)

    @Query(
        "SELECT * FROM epg_programs WHERE accountId = :accountId AND channelId = :channelId AND endMs > :now " +
            "ORDER BY startMs LIMIT :limit",
    )
    suspend fun upcoming(accountId: Long, channelId: String, now: Long, limit: Int): List<EpgProgramEntity>

    @Query("DELETE FROM epg_programs WHERE accountId = :accountId")
    suspend fun deleteAccount(accountId: Long)
}
