package com.malla.mvp.util

import android.content.Context
import android.util.Log
import com.malla.mvp.data.AppDatabase
import com.malla.mvp.data.entity.MessageEntity
import java.util.UUID
import com.malla.mvp.core.engine.DiagnosticsLogger

object SystemBannerHelper {
    private const val TAG = "SystemBanner"

    const val TEXT_SECURITY =
        "Los mensajes con este contacto estan cifrados de extremo a extremo. Nadie fuera de este chat puede leerlos."
    const val TEXT_SESSION_RESET = "Sesion criptografica reiniciada"

    /** Idempotente via UUID determinista. Si ya existe, insertMessage usa IGNORE. */
    suspend fun insertSecurityBanner(
        context: Context,
        conversationId: String,
        timestamp: Long = System.currentTimeMillis()
    ) {
        try {
            val db = AppDatabase.getInstance(context) ?: return
            val id = UUID.nameUUIDFromBytes("banner_security_$conversationId".toByteArray()).toString()
            val entity = MessageEntity(
                id = id,
                conversationId = conversationId,
                content = TEXT_SECURITY,
                timestamp = timestamp,
                isOwn = false,
                status = MessageEntity.STATUS_DELIVERED,
                type = MessageEntity.TYPE_SYSTEM_SECURITY
            )
            db.messageDao().insertMessage(entity)
            DiagnosticsLogger.log(TAG, "Security banner inserted for $conversationId (ts=$timestamp)")
        } catch (e: Exception) {
            DiagnosticsLogger.log(TAG, "Security banner insert skipped ($conversationId): ${e.message}")
        }
    }

    suspend fun insertSessionResetBanner(context: Context, conversationId: String, timestamp: Long) {
        try {
            val db = AppDatabase.getInstance(context) ?: return
            val id = UUID.nameUUIDFromBytes("banner_reset_${conversationId}_$timestamp".toByteArray()).toString()
            val entity = MessageEntity(
                id = id,
                conversationId = conversationId,
                content = TEXT_SESSION_RESET,
                timestamp = timestamp,
                isOwn = false,
                status = MessageEntity.STATUS_DELIVERED,
                type = MessageEntity.TYPE_SYSTEM_SESSION_RESET
            )
            db.messageDao().insertMessage(entity)
            DiagnosticsLogger.log(TAG, "Session reset banner inserted for $conversationId")
        } catch (e: Exception) {
            DiagnosticsLogger.log(TAG, "Session reset banner insert error: ${e.message}")
        }
    }
}
