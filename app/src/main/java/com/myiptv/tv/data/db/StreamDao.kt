package com.myiptv.tv.data.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.myiptv.tv.domain.model.ContentType
import kotlinx.coroutines.flow.Flow

@Dao
interface StreamDao {

    /** Une liste = une transaction (lots de 500 lignes pendant l'import). */
    @Insert
    suspend fun insertAll(items: List<StreamEntity>)

    @Query(
        "SELECT s.* FROM streams s JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE s.accountId = :accountId AND s.type = :type AND s.categoryRemoteId = :categoryRemoteId " +
            "ORDER BY s.position",
    )
    fun pagingByCategory(accountId: Long, type: ContentType, categoryRemoteId: String): PagingSource<Int, StreamEntity>

    /** [sort] : nom d'un `StreamSort`. La note est un texte (« 7.5 », « 7,5 », vide) : zéro = pas de note, toujours à la fin. */
    @Query(
        "SELECT s.* FROM streams s JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE s.accountId = :accountId AND s.type = :type AND s.categoryRemoteId = :categoryRemoteId " +
            "ORDER BY " +
            "CASE WHEN :sort = 'NAME_ASC' THEN s.normName END ASC, " +
            "CASE WHEN :sort = 'NAME_DESC' THEN s.normName END DESC, " +
            "CASE WHEN :sort LIKE 'RATING%' THEN CAST(REPLACE(COALESCE(s.rating, '0'), ',', '.') AS REAL) <= 0 END ASC, " +
            "CASE WHEN :sort = 'RATING_DESC' THEN CAST(REPLACE(COALESCE(s.rating, '0'), ',', '.') AS REAL) END DESC, " +
            "CASE WHEN :sort = 'RATING_ASC' THEN CAST(REPLACE(COALESCE(s.rating, '0'), ',', '.') AS REAL) END ASC, " +
            "s.position",
    )
    fun pagingByCategorySorted(accountId: Long, type: ContentType, categoryRemoteId: String, sort: String): PagingSource<Int, StreamEntity>

    @Query(
        "SELECT s.* FROM streams s JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE s.accountId = :accountId AND s.type = :type AND s.categoryRemoteId = :categoryRemoteId " +
            "ORDER BY s.position",
    )
    suspend fun listByCategory(accountId: Long, type: ContentType, categoryRemoteId: String): List<StreamEntity>

    @Query("SELECT * FROM streams WHERE id = :id")
    suspend fun get(id: Long): StreamEntity?

    @Query(
        "SELECT s.* FROM streams s JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE s.accountId = :accountId AND s.type = :type AND s.remoteId = :remoteId LIMIT 1",
    )
    suspend fun findActive(accountId: Long, type: ContentType, remoteId: String): StreamEntity?

    @Query(
        "SELECT s.remoteId FROM streams s JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE s.accountId = :accountId AND s.type = :type AND s.normName = :normName LIMIT 1",
    )
    suspend fun findActiveRemoteIdByName(accountId: Long, type: ContentType, normName: String): String?

    @Query(
        "SELECT EXISTS(SELECT 1 FROM streams s JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE s.accountId = :accountId AND s.type = :type AND s.remoteId = :remoteId)",
    )
    suspend fun existsActive(accountId: Long, type: ContentType, remoteId: String): Boolean

    /**
     * Recherche plein texte dans les groupes non masqués. Classement : nom exact, puis préfixe,
     * puis noms les plus courts. [categoryRemoteId] null = tous les groupes.
     */
    @Query(
        "SELECT s.*, COALESCE(c.customName, c.name) AS categoryName FROM streams_fts " +
            "JOIN streams s ON s.id = streams_fts.rowid " +
            "JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "JOIN categories c ON c.accountId = s.accountId AND c.gen = s.gen AND c.type = s.type " +
            "AND c.remoteId = s.categoryRemoteId " +
            "WHERE streams_fts MATCH :match AND s.accountId = :accountId AND s.type IN (:types) AND c.isHidden = 0 " +
            "AND (:categoryRemoteId IS NULL OR s.categoryRemoteId = :categoryRemoteId) " +
            "ORDER BY CASE WHEN s.normName = :exact THEN 0 WHEN s.normName LIKE :prefix THEN 1 ELSE 2 END, " +
            "length(s.normName), s.position LIMIT :limit",
    )
    suspend fun search(
        accountId: Long,
        match: String,
        exact: String,
        prefix: String,
        types: List<String>,
        categoryRemoteId: String?,
        limit: Int,
    ): List<SearchRow>

    @Query(
        "SELECT COUNT(*) FROM streams s JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE s.accountId = :accountId AND s.type = :type",
    )
    fun observeCount(accountId: Long, type: ContentType): Flow<Int>

    @Query(
        "SELECT DISTINCT s.epgChannelId FROM streams s JOIN accounts a ON a.id = s.accountId AND s.gen = a.activeGen " +
            "WHERE s.accountId = :accountId AND s.type = 'LIVE' AND s.epgChannelId IS NOT NULL AND s.epgChannelId != ''",
    )
    suspend fun epgChannelIds(accountId: Long): List<String>

    @Query(
        "INSERT INTO streams (accountId, gen, type, remoteId, categoryRemoteId, name, normName, icon, num, position, " +
            "epgChannelId, tvArchive, containerExt, directUrl, rating, added) " +
            "SELECT accountId, :toGen, type, remoteId, categoryRemoteId, name, normName, icon, num, position, " +
            "epgChannelId, tvArchive, containerExt, directUrl, rating, added " +
            "FROM streams WHERE accountId = :accountId AND gen = :fromGen AND type = :type",
    )
    suspend fun copyType(accountId: Long, type: ContentType, fromGen: Int, toGen: Int)

    @Query("SELECT COUNT(*) FROM streams WHERE accountId = :accountId AND gen = :gen AND type = :type")
    suspend fun countGeneration(accountId: Long, gen: Int, type: ContentType): Int

    @Query("DELETE FROM streams WHERE accountId = :accountId AND gen = :gen")
    suspend fun deleteGeneration(accountId: Long, gen: Int)

    @Query("DELETE FROM streams WHERE accountId = :accountId AND gen = :gen AND type = :type")
    suspend fun deleteGenerationType(accountId: Long, gen: Int, type: ContentType)

    @Query("DELETE FROM streams WHERE accountId = :accountId AND gen != :keepGen")
    suspend fun deleteOtherGenerations(accountId: Long, keepGen: Int)

    @Query("DELETE FROM streams WHERE accountId = :accountId")
    suspend fun deleteAccount(accountId: Long)
}
