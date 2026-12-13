package com.malla.mvp.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "peer_bundles")
data class PeerBundleEntity(
    @PrimaryKey val contactId: String,
    val bundleBytes: ByteArray,
    val receivedAt: Long
)
