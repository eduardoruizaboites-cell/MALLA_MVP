package com.malla.mvp.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "signed_prekeys")
data class SignedPrekeyEntity(
    @PrimaryKey val spkId: String,
    val privKeyWrapped: ByteArray,
    val pubKeyBytes: ByteArray,
    val signatureBytes: ByteArray,
    val createdAt: Long
)
