package com.malla.mvp.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.malla.mvp.data.entity.IdentityDhEntity

@Dao
interface IdentityDhDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(identity: IdentityDhEntity)

    @Query("SELECT * FROM identity_dh WHERE alias = :alias LIMIT 1")
    suspend fun getByAlias(alias: String): IdentityDhEntity?
}
