package com.malla.mvp.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.malla.mvp.data.entity.PeerBundleEntity

@Dao
interface PeerBundleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(bundle: PeerBundleEntity)

    @Query("SELECT * FROM peer_bundles WHERE contactId = :contactId LIMIT 1")
    suspend fun getByContactId(contactId: String): PeerBundleEntity?

    @Query("DELETE FROM peer_bundles WHERE contactId = :contactId")
    suspend fun deleteByContactId(contactId: String)
}
