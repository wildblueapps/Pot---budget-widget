package com.budgetwidget.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE cycleKey = :cycleKey ORDER BY timestampMillis DESC, id DESC")
    fun observeForCycle(cycleKey: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE cycleKey = :cycleKey ORDER BY timestampMillis DESC, id DESC")
    suspend fun getForCycle(cycleKey: String): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE cycleKey = :cycleKey ORDER BY timestampMillis DESC, id DESC LIMIT :limit")
    suspend fun getRecentForCycle(cycleKey: String, limit: Int): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE cycleKey = :cycleKey ORDER BY timestampMillis DESC, id DESC LIMIT 1")
    suspend fun getLatestForCycle(cycleKey: String): TransactionEntity?

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM transactions WHERE cycleKey = :cycleKey")
    suspend fun getNetSumForCycle(cycleKey: String): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TransactionEntity): Long

    @Update
    suspend fun update(entity: TransactionEntity)

    @Delete
    suspend fun delete(entity: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface CycleDao {
    @Query("SELECT * FROM cycles ORDER BY startDateEpochDay DESC")
    fun observeAll(): Flow<List<CycleSummaryEntity>>

    @Query("SELECT * FROM cycles ORDER BY startDateEpochDay DESC")
    suspend fun getAll(): List<CycleSummaryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(summary: CycleSummaryEntity)
}

@Dao
interface ErrorLogDao {
    @Query("SELECT * FROM error_logs ORDER BY timestampMillis DESC, id DESC LIMIT 100")
    fun observeRecent(): Flow<List<ErrorLogEntity>>

    @Query("SELECT * FROM error_logs ORDER BY timestampMillis DESC, id DESC LIMIT 100")
    suspend fun getRecent(): List<ErrorLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: ErrorLogEntity): Long

    @Query(
        """
        DELETE FROM error_logs WHERE id NOT IN (
            SELECT id FROM error_logs ORDER BY timestampMillis DESC, id DESC LIMIT 100
        )
        """
    )
    suspend fun pruneToLatest100()

    @Query("DELETE FROM error_logs")
    suspend fun clearAll()
}
