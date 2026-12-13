package com.malla.mvp.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.malla.mvp.data.entity.SignedPrekeyEntity

@Dao
interface SignedPrekeyDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(spk: SignedPrekeyEntity)

    @Query("SELECT * FROM signed_prekeys ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatest(): SignedPrekeyEntity?

    @Query("SELECT * FROM signed_prekeys WHERE spkId = :spkId LIMIT 1")
    suspend fun getById(spkId: String): SignedPrekeyEntity?

    @Query("DELETE FROM signed_prekeys WHERE createdAt < :threshold")
    suspend fun deleteOld(threshold: Long)
}
