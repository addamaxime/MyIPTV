package com.myiptv.tv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.myiptv.tv.domain.model.ContentType
import kotlinx.coroutines.flow.Flow

/**
 * Toutes les lectures passent par la génération active du compte :
 * `JOIN accounts a ON a.id = c.accountId AND c.gen = a.activeGen`.
 */
@Dao
interface CategoryDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<CategoryEntity>)

    @Query(
        "SELECT c.* FROM categories c JOIN accounts a ON a.id = c.accountId AND c.gen = a.activeGen " +
            "WHERE c.accountId = :accountId AND c.type = :type AND c.isHidden = 0 AND c.channelCount > 0 " +
            "ORDER BY c.providerOrder",
    )
    fun observeVisible(accountId: Long, type: ContentType): Flow<List<CategoryEntity>>

    @Query(
        "SELECT c.* FROM categories c JOIN accounts a ON a.id = c.accountId AND c.gen = a.activeGen " +
            "WHERE c.accountId = :accountId AND c.type = :type AND c.isFavorite = 1 AND c.isHidden = 0 " +
            "ORDER BY c.favOrder, c.providerOrder",
    )
    fun observeFavorites(accountId: Long, type: ContentType): Flow<List<CategoryEntity>>

    @Query(
        "SELECT c.* FROM categories c JOIN accounts a ON a.id = c.accountId AND c.gen = a.activeGen " +
            "WHERE c.accountId = :accountId AND c.isHidden = 1 ORDER BY c.type, c.normName",
    )
    fun observeHidden(accountId: Long): Flow<List<CategoryEntity>>

    @Query(
        "SELECT c.* FROM categories c JOIN accounts a ON a.id = c.accountId AND c.gen = a.activeGen " +
            "WHERE c.accountId = :accountId AND c.type = :type AND c.remoteId = :remoteId LIMIT 1",
    )
    fun observeByRemote(accountId: Long, type: ContentType, remoteId: String): Flow<CategoryEntity?>

    @Query(
        "SELECT c.* FROM categories c JOIN accounts a ON a.id = c.accountId AND c.gen = a.activeGen " +
            "WHERE c.accountId = :accountId AND c.type = :type AND c.isFavorite = 1 AND c.isHidden = 0 " +
            "AND c.channelCount > 0 ORDER BY c.favOrder, c.providerOrder LIMIT 1",
    )
    suspend fun firstFavorite(accountId: Long, type: ContentType): CategoryEntity?

    @Query("SELECT * FROM categories WHERE accountId = :accountId AND gen = :gen")
    suspend fun listGeneration(accountId: Long, gen: Int): List<CategoryEntity>

    @Query("SELECT remoteId FROM categories WHERE accountId = :accountId AND gen = :gen AND type = :type")
    suspend fun remoteIds(accountId: Long, gen: Int, type: ContentType): List<String>

    @Query(
        "UPDATE categories SET isHidden = 0, isFavorite = 0, favOrder = 0, customName = NULL " +
            "WHERE accountId = :accountId AND gen = :gen",
    )
    suspend fun resetState(accountId: Long, gen: Int)

    @Query(
        "UPDATE categories SET isHidden = :hidden, isFavorite = :favorite, favOrder = :favOrder, " +
            "customName = :customName WHERE id = :id",
    )
    suspend fun applyState(id: Long, hidden: Boolean, favorite: Boolean, favOrder: Int, customName: String?)

    @Query(
        "UPDATE categories SET channelCount = (SELECT COUNT(*) FROM streams s WHERE s.accountId = categories.accountId " +
            "AND s.gen = categories.gen AND s.type = categories.type AND s.categoryRemoteId = categories.remoteId) " +
            "WHERE accountId = :accountId AND gen = :gen",
    )
    suspend fun updateCounts(accountId: Long, gen: Int)

    @Query(
        "INSERT INTO categories (accountId, gen, type, remoteId, name, normName, providerOrder, isHidden, " +
            "isFavorite, favOrder, customName, channelCount) " +
            "SELECT accountId, :toGen, type, remoteId, name, normName, providerOrder, 0, 0, 0, NULL, 0 " +
            "FROM categories WHERE accountId = :accountId AND gen = :fromGen AND type = :type",
    )
    suspend fun copyType(accountId: Long, type: ContentType, fromGen: Int, toGen: Int)

    @Query("DELETE FROM categories WHERE accountId = :accountId AND gen = :gen")
    suspend fun deleteGeneration(accountId: Long, gen: Int)

    @Query("DELETE FROM categories WHERE accountId = :accountId AND gen = :gen AND type = :type")
    suspend fun deleteGenerationType(accountId: Long, gen: Int, type: ContentType)

    @Query("DELETE FROM categories WHERE accountId = :accountId AND gen != :keepGen")
    suspend fun deleteOtherGenerations(accountId: Long, keepGen: Int)

    @Query("DELETE FROM categories WHERE accountId = :accountId")
    suspend fun deleteAccount(accountId: Long)
}
