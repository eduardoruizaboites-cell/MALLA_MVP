package com.malla.mvp.data

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.malla.mvp.data.dao.*
import com.malla.mvp.data.entity.*

@Database(
    entities = [
        ConversationEntity::class, MessageEntity::class, StoryEntity::class,
        PollEntity::class, PollOptionEntity::class, UserIdentityEntity::class,
        ContactEntity::class, PollVoteEntity::class,
        RatchetSessionEntity::class, OneTimePrekeyEntity::class, IdentityDhEntity::class,
        SignedPrekeyEntity::class,
        PeerBundleEntity::class
    ],
    version = 21,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun storyDao(): StoryDao
    abstract fun pollDao(): PollDao
    abstract fun identityDao(): IdentityDao
    abstract fun contactDao(): ContactDao
    abstract fun ratchetSessionDao(): RatchetSessionDao
    abstract fun oneTimePrekeyDao(): OneTimePrekeyDao
    abstract fun identityDhDao(): IdentityDhDao
    abstract fun signedPrekeyDao(): SignedPrekeyDao
    abstract fun peerBundleDao(): PeerBundleDao

    companion object {
        private const val SELF_CHAT_SQL_COLUMNS =
            "(id, title, lastMessage, timestamp, unreadCount, lastMessageStatus, isHidden, isGroup, chatBackgroundColor)"

        private fun selfChatValues(): String {
            val now = System.currentTimeMillis()
            return "('self_chat', 'Yo (Mensajes guardados)', 'Toca para guardar notas, imágenes...', $now, 0, 0, 0, 0, NULL)"
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN isEdited INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN pollId TEXT")
            }
        }
        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN type TEXT NOT NULL DEFAULT 'chat'")
                db.execSQL("ALTER TABLE contacts ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE contacts ADD COLUMN isMuted INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN retryCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN lastRetryAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN errorMessage TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_messages_conversationId_status ON messages(conversationId, status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_messages_status ON messages(status)")
            }
        }

        val CALLBACK = object : RoomDatabase.Callback() {
            override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                super.onCreate(db)
                try {
                    db.execSQL("INSERT INTO conversations $SELF_CHAT_SQL_COLUMNS VALUES ${selfChatValues()}")
                } catch (e: Exception) {
                    Log.e("AppDatabase", "Error insertando self_chat en onCreate", e)
                }
            }
            override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                super.onOpen(db)
                try {
                    db.execSQL("INSERT OR IGNORE INTO conversations $SELF_CHAT_SQL_COLUMNS VALUES ${selfChatValues()}")
                } catch (e: Exception) {
                    Log.e("AppDatabase", "Error insertando self_chat en onOpen", e)
                }
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase? {
            return try {
                INSTANCE ?: synchronized(this) {
                    INSTANCE ?: try {
                        Room.databaseBuilder(
                            context.applicationContext,
                            AppDatabase::class.java,
                            "malla_database"
                        )
                            .addMigrations(
                                MIGRATION_1_2, MIGRATION_13_14, MIGRATION_14_15,
                                MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18,
                                MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21
                            )
                            .addCallback(CALLBACK)
                            .build()
                            .also { INSTANCE = it }
                    } catch (e: Exception) {
                        Log.e("AppDatabase", "Error al crear BD. NO se borra el archivo (D9).", e)
                        null
                    }
                }
            } catch (e: Exception) {
                Log.e("AppDatabase", "No se pudo crear la base de datos después de reintentar", e)
                null
            }
        }
    }
}
