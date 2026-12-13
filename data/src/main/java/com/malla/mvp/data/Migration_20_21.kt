package com.malla.mvp.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `peer_bundles` (
                `contactId` TEXT NOT NULL,
                `bundleBytes` BLOB NOT NULL,
                `receivedAt` INTEGER NOT NULL,
                PRIMARY KEY(`contactId`)
            )
        """.trimIndent())
    }
}
