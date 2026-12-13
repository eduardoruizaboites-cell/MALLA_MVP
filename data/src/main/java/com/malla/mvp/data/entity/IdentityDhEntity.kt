package com.malla.mvp.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * B4: Clave de identidad DH (IK_dh) del dispositivo, parte de la decisión D5 (split identity).
 * Almacena la clave privada cifrada y la firma de la clave pública (ikDhSig).
 */
@Entity(tableName = "identity_dh")
data class IdentityDhEntity(
    @PrimaryKey val alias: String,
    val privKeyWrapped: ByteArray,
    val pubKeyBytes: ByteArray,
    val ikDhSig: ByteArray,
    val createdAt: Long
)
