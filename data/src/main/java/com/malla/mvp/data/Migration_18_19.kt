package com.malla.mvp.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * B4: Creación de las 3 tablas para persistencia criptográfica (ratchet_sessions,
 * one_time_prekeys, identity_dh).
 */
val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 1. Tabla de sesiones Double Ratchet
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `ratchet_sessions` (
                `contactId` TEXT NOT NULL, 
                `exportedState` BLOB NOT NULL, 
                `createdAt` INTEGER NOT NULL, 
                `lastUsedAt` INTEGER NOT NULL, 
                PRIMARY KEY(`contactId`)
            )
        """.trimIndent())

        // 2. Tabla de OneTimePrekeys
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `one_time_prekeys` (
                `opkId` TEXT NOT NULL, 
                `spkId` TEXT NOT NULL, 
                `privKeyWrapped` BLOB NOT NULL, 
                `pubKeyBytes` BLOB NOT NULL, 
                `signatureBytes` BLOB NOT NULL, 
                `consumed` INTEGER NOT NULL, 
                `createdAt` INTEGER NOT NULL, 
                PRIMARY KEY(`opkId`)
            )
        """.trimIndent())

        // 3. Tabla de Identity DH
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `identity_dh` (
                `alias` TEXT NOT NULL, 
                `privKeyWrapped` BLOB NOT NULL, 
                `pubKeyBytes` BLOB NOT NULL, 
                `ikDhSig` BLOB NOT NULL, 
                `createdAt` INTEGER NOT NULL, 
                PRIMARY KEY(`alias`)
            )
        """.trimIndent())
    }
}
