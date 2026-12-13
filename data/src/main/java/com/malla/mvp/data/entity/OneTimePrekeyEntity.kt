package com.malla.mvp.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * B4: Pool de OneTimePrekeys de X3DH.
 * privKeyWrapped contiene la clave privada cifrada (por Keystore en API 31+ o AES-wrap en API <31).
 */
@Entity(tableName = "one_time_prekeys")
data class OneTimePrekeyEntity(
    @PrimaryKey val opkId: String,
    val spkId: String,
    val privKeyWrapped: ByteArray,
    val pubKeyBytes: ByteArray,
    val signatureBytes: ByteArray,
    val consumed: Boolean,
    val createdAt: Long
)
