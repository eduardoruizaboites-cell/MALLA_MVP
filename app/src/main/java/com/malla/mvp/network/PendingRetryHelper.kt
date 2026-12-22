package com.malla.mvp.network

import android.content.Context
import com.malla.mvp.core.engine.DiagnosticsLogger
import com.malla.mvp.data.AppDatabase
import com.malla.mvp.data.entity.MessageEntity
import com.malla.mvp.data.entity.MeshMessage
import com.malla.mvp.identity.IdentityManager

/**
 * Fase 2c: retry inmediato de mensajes PENDING tras completarse un handshake X3DH.
 *
 * Motivo: en MIUI el MessageRetryWorker periodico no corre (bateria optimizada).
 * Los mensajes que quedan FALLBACK_QUEUED antes de que se establezca el ratchet
 * nunca se reintentan. Esta clase cierra ese hueco: al completarse el handshake
 * se recorre la cola PENDING del contacto y se intenta enviar una vez.
 *
 * Idempotente: exito -> status=SENT. Fallo -> queda para el worker (o proximo handshake).
 * No incrementa retryCount (eso es tarea del MessageRetryWorker).
 */
object PendingRetryHelper {
    private const val TAG = "PendingRetry"
    private const val MAX_RETRIES = 8

    suspend fun retryPendingForContact(context: Context, contactId: String) {
        try {
            val db = AppDatabase.getInstance(context) ?: return
            val pendings = db.messageDao().getPendingMessagesForRetryInConversation(contactId, MAX_RETRIES)
            if (pendings.isEmpty()) return
            DiagnosticsLogger.log(TAG, "[HS-RETRY] Handshake OK, reintentando " + pendings.size + " PENDING para " + contactId)
            for (msg in pendings) {
                try {
                    val meshMsg = MeshMessage(
                        content = msg.content,
                        senderId = IdentityManager.getIdentityId(),
                        timestamp = msg.timestamp,
                        type = msg.type,
                        messageId = msg.id,
                        quotedMessageId = msg.quotedMessageId,
                        quotedMessageContent = msg.quotedMessageContent,
                        expireAt = msg.expireAt,
                        viewOnce = msg.viewOnce
                    )
                    val ok = TransportManager.send(contactId, meshMsg)
                    if (ok) {
                        db.messageDao().updateStatus(msg.id, MessageEntity.STATUS_SENT)
                        DiagnosticsLogger.log(TAG, "[HS-RETRY] " + msg.id.take(8) + " enviado OK")
                    } else {
                        DiagnosticsLogger.log(TAG, "[HS-RETRY] " + msg.id.take(8) + " fallo, queda para worker")
                    }
                } catch (e: Exception) {
                    DiagnosticsLogger.log(TAG, "[HS-RETRY] " + msg.id.take(8) + " err: " + (e.message ?: ""))
                }
            }
        } catch (e: Exception) {
            DiagnosticsLogger.log(TAG, "[HS-RETRY] loop err: " + (e.message ?: ""))
        }
    }
}
