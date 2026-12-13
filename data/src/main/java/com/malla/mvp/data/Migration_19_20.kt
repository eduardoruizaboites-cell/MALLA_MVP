package com.malla.mvp.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `signed_prekeys` (
                `spkId` TEXT NOT NULL, 
                `privKeyWrapped` BLOB NOT NULL, 
                `pubKeyBytes` BLOB NOT NULL, 
                `signatureBytes` BLOB NOT NULL, 
                `createdAt` INTEGER NOT NULL, 
                PRIMARY KEY(`spkId`)
            )
        """.trimIndent())
    }
}
