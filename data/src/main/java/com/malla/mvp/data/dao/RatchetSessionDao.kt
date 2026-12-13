package com.malla.mvp.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.malla.mvp.data.entity.RatchetSessionEntity

@Dao
interface RatchetSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(session: RatchetSessionEntity)

    @Query("SELECT * FROM ratchet_sessions WHERE contactId = :contactId")
    suspend fun getByContactId(contactId: String): RatchetSessionEntity?

    @Query("DELETE FROM ratchet_sessions WHERE contactId = :contactId")
    suspend fun deleteByContactId(contactId: String)
}
