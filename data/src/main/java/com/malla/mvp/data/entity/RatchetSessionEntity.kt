package com.malla.mvp.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * B4: Estado persistido de una sesión Double Ratchet por contacto.
 * exportedState es el blob generado por DoubleRatchet.exportState() (versión 2).
 */
@Entity(tableName = "ratchet_sessions")
data class RatchetSessionEntity(
    @PrimaryKey val contactId: String,
    val exportedState: ByteArray,
    val createdAt: Long,
    val lastUsedAt: Long
)
