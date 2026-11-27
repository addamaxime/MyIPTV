package com.myiptv.tv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {

    @Query("SELECT * FROM accounts ORDER BY createdAt")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE isActive = 1 LIMIT 1")
    fun observeActive(): Flow<AccountEntity?>

    @Query("SELECT * FROM accounts WHERE isActive = 1 LIMIT 1")
    suspend fun getActive(): AccountEntity?

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun get(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts ORDER BY createdAt")
    suspend fun all(): List<AccountEntity>

    @Insert
    suspend fun insert(account: AccountEntity): Long

    @Update
    suspend fun update(account: AccountEntity)

    @Query("UPDATE accounts SET isActive = (id = :id)")
    suspend fun setActive(id: Long)

    @Query("UPDATE accounts SET activeGen = :gen, lastRefreshAt = :refreshedAt WHERE id = :id")
    suspend fun swapGeneration(id: Long, gen: Int, refreshedAt: Long)

    @Query(
        "UPDATE accounts SET status = :status, expDate = :expDate, maxConnections = :maxConnections, " +
            "activeConnections = :activeConnections WHERE id = :id",
    )
    suspend fun updateStatus(id: Long, status: String?, expDate: Long?, maxConnections: Int?, activeConnections: Int?)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun delete(id: Long)
}
