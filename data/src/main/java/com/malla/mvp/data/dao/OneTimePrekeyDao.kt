package com.malla.mvp.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.malla.mvp.data.entity.OneTimePrekeyEntity

@Dao
interface OneTimePrekeyDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(prekeys: List<OneTimePrekeyEntity>)

    @Query("SELECT * FROM one_time_prekeys WHERE consumed = 0 ORDER BY createdAt ASC LIMIT :limit")
    suspend fun getUnconsumed(limit: Int): List<OneTimePrekeyEntity>

    @Query("UPDATE one_time_prekeys SET consumed = 1 WHERE opkId = :opkId")
    suspend fun markConsumed(opkId: String)

    @Query("DELETE FROM one_time_prekeys WHERE consumed = 1 AND createdAt < :threshold")
    suspend fun deleteOldConsumed(threshold: Long)
}
