package com.malla.mvp.network
import com.malla.mvp.data.entity.MeshMessage

import android.content.Context
import android.util.Log
import com.malla.mvp.core.engine.LogBuffer
import com.malla.mvp.core.engine.DiagnosticsLogger
import com.malla.mvp.data.AppDatabase
import com.malla.mvp.data.entity.ConversationEntity
import com.malla.mvp.data.entity.MessageEntity
import com.malla.mvp.data.entity.PollEntity
import com.malla.mvp.data.entity.PollOptionEntity
import com.malla.mvp.di.Injector
import com.malla.mvp.identity.IdentityManager
import com.malla.mvp.crypto.ChatCryptoManager
import com.malla.mvp.core.crypto.x3dh.PrekeyBundle
import android.util.Base64
import com.malla.mvp.events.MallaEventBus
import com.malla.mvp.network.BleTransport
import com.malla.mvp.util.NotificationHelper
import kotlinx.coroutines.*
import java.util.UUID

object MessageReceiver {
    private const val TAG = "MessageReceiver"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bloomFilter = BloomFilter()
    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        bloomFilter.startAutoRotation()
        LogBuffer.add(TAG, "MessageReceiver iniciado")

        // Mensajes de la red mesh (TCP/WebRTC/Internet)
        scope.launch {
            NetworkService.messages.collect { meshMsg ->
                process(context, meshMsg)
            }
        }

        // Mensajes globales WebRTC
        scope.launch {
            WebRtcDataManager.incomingMessages.collect { meshMsg ->
                process(context, meshMsg)
            }
        }

        // Mensajes BLE entrantes
        scope.launch {
            BleTransport.messages.collect { bytes ->
                val raw = String(bytes, Charsets.UTF_8)
                DiagnosticsLogger.log(TAG, "BLE recibido: ${raw.take(120)}")
                var meshMsg: MeshMessage? = null
                try {
                    val json = org.json.JSONObject(raw)
                    val extractedContent = json.optString("content", "")
                    val senderNameFromJson = json.optString("senderName", "").takeIf { it.isNotBlank() }
                    val seedFromJson = json.optInt("senderAvatarSeed", 0)
                    var senderId = json.optString("senderId", json.optString("senderld", ""))
                    if (senderId.isBlank() || senderId == "unknown") {
                        senderId = json.optString("from", "")
                    }
                    if (senderId.isBlank()) {
                        DiagnosticsLogger.log(TAG, "[WARN] Mensaje sin senderId válido: ${raw.take(80)}")
                        return@collect
                    }
                    val cryptoType = json.optString("crypto_type", "plain")
                    val rawContent = json.optString("content", "")

                    // Procesar bundle_exchange (mensaje de control especial)
                    if (json.optString("type") == "bundle_exchange") {
                        try {
                            val bundleBytes = Base64.decode(rawContent, Base64.NO_WRAP)
                            val peerBundle = PrekeyBundle.deserialize(bundleBytes)
                            ChatCryptoManager.savePeerBundle(context, senderId, peerBundle)
                            DiagnosticsLogger.log(TAG, "[BUNDLE] Guardado bundle_exchange de $senderId")

                            // FASE 1.3a: auto-handshake warmup
                            if (!ChatCryptoManager.hasActiveRatchet(context, senderId) &&
                                ChatCryptoManager.shouldInitiate(senderId) &&
                                !ChatCryptoManager.hasWarmupSent(senderId)) {
                                DiagnosticsLogger.log(TAG, "[WARMUP] Disparando auto-handshake con $senderId")
                                val fakeWarmup = MeshMessage(
                                    senderId = IdentityManager.getIdentityId(),
                                    content = "__WARMUP__",
                                    type = "chat",
                                    timestamp = System.currentTimeMillis()
                                )
                                try {
                                    val sent = TransportManager.send(senderId, fakeWarmup)
                                    if (sent) {
                                        ChatCryptoManager.markWarmupSent(senderId)
                                        DiagnosticsLogger.log(TAG, "[WARMUP] Enviado a $senderId")
                                    } else {
                                        DiagnosticsLogger.log(TAG, "[WARMUP] Falló envío a $senderId (se reintentará)")
                                    }
                                } catch (e: Exception) {
                                    DiagnosticsLogger.log(TAG, "[WARMUP] Error enviando: ${e.message}")
                                }
                            }

                            // Fase 2e: bundle mutuo — si somos responder sin ratchet y no
                            // hemos enviado nuestro bundle, enviarlo para destrabar el handshake.
                            if (!ChatCryptoManager.hasActiveRatchet(context, senderId) &&
                                !ChatCryptoManager.shouldInitiate(senderId) &&
                                !ChatCryptoManager.hasBundleSent(senderId)) {
                                DiagnosticsLogger.log(TAG, "[BUNDLE-SYNC] Responder sin ratchet - enviando bundle mutuo a $senderId")
                                val trigger = MeshMessage(
                                    senderId = IdentityManager.getIdentityId(),
                                    content = "__BUNDLE_SYNC__",
                                    type = "read_all",
                                    timestamp = System.currentTimeMillis()
                                )
                                try {
                                    val sent = TransportManager.send(senderId, trigger)
                                    DiagnosticsLogger.log(TAG, "[BUNDLE-SYNC] Trigger " + (if (sent) "enviado" else "fallido") + " a $senderId")
                                } catch (e2: Exception) {
                                    DiagnosticsLogger.log(TAG, "[BUNDLE-SYNC] Error: ${e2.message}")
                                }
                            }
                        } catch (e: Exception) {
                            DiagnosticsLogger.log(TAG, "[BUNDLE] Error parseando bundle_exchange de $senderId: ${e.message}")
                        }
                        return@collect  // No procesar como mensaje de chat
                    }

                    // FIX 1.1b + 1.2a: bundle_request → reset flag Y ratchet (peer desincronizado)
                    if (json.optString("type") == "bundle_request") {
                        DiagnosticsLogger.log(TAG, "[BUNDLE] Recibido bundle_request de $senderId. Reseteando flag, ratchet y reenviando.")
                        ChatCryptoManager.resetBundleSent(senderId)
                        ChatCryptoManager.resetRatchet(senderId)
                        val fakeMsg = MeshMessage(content = "", senderId = IdentityManager.getIdentityId(), timestamp = 0L, type = "read_all")
                        TransportManager.send(senderId, fakeMsg)
                        return@collect
                    }

                    // Descifrar si es un mensaje cifrado (suspend)
                    val decryptedContent = if (cryptoType != "plain" && rawContent.isNotBlank()) {
                        val dec = ChatCryptoManager.decrypt(context, senderId, cryptoType, rawContent)
                        if (dec == null) {
                            DiagnosticsLogger.log(TAG, "[DECRYPT:FAIL] Falla al descifrar tipo $cryptoType de $senderId. Solicitando bundle_request y descartando mensaje.")
                            // Disparamos bundle_request de vuelta al emisor
                            val reqPayload = org.json.JSONObject().apply {
                                put("senderId", IdentityManager.getIdentityId())
                                put("type", "bundle_request")
                                put("content", "")
                                put("timestamp", System.currentTimeMillis())
                            }.toString().toByteArray(Charsets.UTF_8)
                            val nearby = ProximityEngine.nearbyUsers.value.firstOrNull { it.userId == senderId }
                            val btDevice = nearby?.bluetoothDevice
                            if (btDevice != null) {
                                BleManager.connectAndWriteData(btDevice, BleManager.MESSAGE_CHAR_UUID, reqPayload)
                            }
                            return@collect // Abortar procesamiento, NO insertar error en DB
                        }
                        if (cryptoType == "x3dh_init") {
                            try {
                                com.malla.mvp.network.PendingRetryHelper.retryPendingForContact(context, senderId)
                            } catch (e: Exception) {
                                DiagnosticsLogger.log(TAG, "[HS-RETRY] err: " + (e.message ?: ""))
                            }
                        }
                        dec
                    } else rawContent

                    meshMsg = MeshMessage(
                        content = if (decryptedContent.isNotBlank()) decryptedContent else raw,
                        senderId = senderId,
                        timestamp = json.optLong("timestamp", System.currentTimeMillis()),
                        type = json.optString("type", "chat"),
                        messageId = json.optString("messageId", null),
                        senderName = senderNameFromJson,
                        senderAvatarSeed = seedFromJson,
                        // Fase 2m(2): leer campos que el sender ya serializa.
                        // Compatibilidad: si el sender es viejo y no manda keys,
                        // optBoolean/optString/has devuelven defaults seguros.
                        viewOnce = json.optBoolean("viewOnce", false),
                        expireAt = if (json.has("expireAt")) json.optLong("expireAt") else null,
                        quotedMessageId = json.optString("quotedMessageId", "").takeIf { it.isNotBlank() },
                        quotedMessageContent = json.optString("quotedMessageContent", "").takeIf { it.isNotBlank() }
                    )
                    DiagnosticsLogger.log(TAG, "BLE JSON recibido: senderId=${meshMsg.senderId}, content=${meshMsg.content.take(30)} (crypto=$cryptoType)")
                } catch (_: Exception) {
                    // Formato antiguo: sender|content
                    val parts = raw.split("|", limit = 2)
                    val sender = parts.getOrElse(0) { "unknown" }
                    val body = parts.getOrElse(1) { raw }
                    meshMsg = MeshMessage(
                        content = body,
                        senderId = sender,
                        timestamp = System.currentTimeMillis(),
                        type = "chat"
                    )
                }
                meshMsg?.let { process(context, it) }
            }
        }

        // Mensajes SMS entrantes
        scope.launch {
            Injector.smsTransport.incomingMessages.collect { raw ->
                val parts = raw.split("|", limit = 2)
                val sender = parts.getOrElse(0) { "unknown" }
                val body = parts.getOrElse(1) { raw }
                val meshMsg = MeshMessage(
                    content = body,
                    senderId = sender,
                    timestamp = System.currentTimeMillis(),
                    type = "sms"
                )
                process(context, meshMsg)
            }
        }

        // Cuando el usuario abre una conversación, avisar al peer con read_all (ACK=2)
        scope.launch {
            MallaEventBus.conversationOpened.collect { peerId ->
                if (peerId.isBlank() || peerId == "self_chat") return@collect
                try {
                    val delivered = TransportManager.send(peerId, MeshMessage(
                        content = "read_all",
                        senderId = IdentityManager.getIdentityId(),
                        type = "read_all",
                        timestamp = System.currentTimeMillis()
                    ))
                    if (delivered) {
                        DiagnosticsLogger.log(TAG, "read_all enviado a $peerId")
                    } else {
                        DiagnosticsLogger.log(TAG, "read_all en cola pendiente a $peerId (no entregado)")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error enviando read_all: ${e.message}")
                }
            }
        }
    }

    // Método público para que MessageBridge delegue
    fun process(context: Context, meshMsg: MeshMessage) {
        scope.launch {
            processInternal(context, meshMsg)
        }
    }

    private suspend fun processInternal(context: Context, meshMsg: MeshMessage) {
        try {
            // Iter 52b: guard contra self-echo. Si el senderId es nuestro propio userId,
            // este mensaje es un rebote de la red (conexión dual TCP) y NO debe
            // procesarse: ni insertarse en DB, ni emitirse a la UI, ni dispararse ACK.
            val myId = IdentityManager.getIdentityId()
            if (meshMsg.senderId == myId) {
                LogBuffer.add(TAG, "Self-echo descartado: type=${meshMsg.type}")
                return
            }
            // FASE 1.3a: warmup x3dh_init no es un mensaje real — descartar antes de DB
            if (meshMsg.content == "__WARMUP__") {
                DiagnosticsLogger.log(TAG, "[WARMUP] Ignorado (no INSERT en DB): ${meshMsg.senderId}")
                return
            }
            // Iter 70e-fix2 (CORREGIDO): señales WebRTC no son chat. Return antes de DB/notify.
            if (meshMsg.content.startsWith("sdp:") ||
                meshMsg.content.startsWith("ice:") ||
                meshMsg.content.startsWith("call_")) {
                LogBuffer.add(TAG, "Señal WebRTC ignorada por MessageReceiver: ${meshMsg.content.take(20)}")
                return
            }

            val db = AppDatabase.getInstance(context) ?: return
            // Iter 55: bucket temporal de 1s para la clave de dedupe. Cuando el
            // payload no es JSON (ACCEPT legacy pre-54, fallbacks), el timestamp
            // viene de System.currentTimeMillis() en el catch y difiere entre
            // copias, impidiendo que ReplayProtection los detecte como duplicados.
            // El timestamp ORIGINAL se sigue usando para la ventana temporal.
            val tsBucket = meshMsg.timestamp / 1000L
            val deterministicId = meshMsg.messageId?.takeIf { it.isNotBlank() } ?: java.util.UUID.nameUUIDFromBytes("${meshMsg.senderId}_${meshMsg.timestamp}_${meshMsg.content}".toByteArray()).toString()
            val messageId = deterministicId // Fix iter 57: usar ID determinístico

            if (!ReplayProtection.validate(messageId, meshMsg.timestamp)) {
                Log.w(TAG, "Duplicado: $messageId")
                return
            }
            if (bloomFilter.mightContain(messageId)) {
                Log.w(TAG, "Bloom: posible duplicado $messageId")
                return
            }
            bloomFilter.add(messageId)

            // Iter 52: invitaciones y aceptaciones recibidas por TCP (cascada)
            if (meshMsg.type == "invitation") {
                DiagnosticsLogger.log(TAG, "Invitación recibida por red de ${meshMsg.senderId}")
                InvitationManager.processIncomingInvitationPayload(meshMsg.content)
                return
            }

            if (meshMsg.type == "accept") {
                DiagnosticsLogger.log(TAG, "Aceptación recibida por red de ${meshMsg.senderId}")
                InvitationManager.processIncomingAcceptancePayload(meshMsg.content)
                return
            }

            if (meshMsg.type == "typing") {
                val isTyping = meshMsg.content == "1"
                MallaEventBus.typingReceived.emit(meshMsg.senderId to isTyping)
                DiagnosticsLogger.log(TAG, "Typing de ${meshMsg.senderId}: $isTyping")
                return
            }

            if (meshMsg.type == "zumbido") {
                // Iter 52: zumbido es señal de control. NO se inserta en DB ni se emite
                // como mensaje de chat. Solo se emite al bus específico.
                DiagnosticsLogger.log(TAG, "Zumbido recibido de ${meshMsg.senderId}")
                MallaEventBus.zumbidoReceived.emit(meshMsg)
                return
            }

            if (meshMsg.type == "read_all") {
                val peerId = meshMsg.senderId
                try {
                    db.messageDao().updateStatusForConversationAndOwn(peerId, isOwn = true, newStatus = 2)
                    // Iter 52: no emitir a la UI — read_all es señal de control, no mensaje
                    DiagnosticsLogger.log(TAG, "read_all procesado de $peerId")
                } catch (e: Exception) {
                    Log.e(TAG, "Error procesando read_all: ${e.message}")
                }
                return
            }

            if (meshMsg.type == "poll_create") {
                try {
                    val json = org.json.JSONObject(meshMsg.content)
                    val pollId = json.getString("pollId")
                    val question = json.getString("question")
                    val optionsArray = json.getJSONArray("options")
                    db.pollDao().insertPoll(PollEntity(id = pollId, groupId = meshMsg.senderId, question = question, creatorId = meshMsg.senderId))
                    for (i in 0 until optionsArray.length()) {
                        val text = optionsArray.getString(i)
                        if (text.isNotBlank()) {
                            db.pollDao().insertOption(PollOptionEntity(id = java.util.UUID.randomUUID().toString(), pollId = pollId, text = text))
                        }
                    }
                    val localMsg = MessageEntity(
                        id = java.util.UUID.randomUUID().toString(),
                        conversationId = meshMsg.senderId,
                        content = "📊 $question",
                        timestamp = meshMsg.timestamp,
                        isOwn = false,
                        status = 1,
                        pollId = pollId
                    )
                    db.messageDao().insertMessage(localMsg)
                    MallaEventBus.messageReceived.emit(meshMsg)
                } catch (e: Exception) {
                    Log.e(TAG, "Error procesando poll_create: ${e.message}", e)
                }
                return
            }

            if (meshMsg.type == "reaction" && meshMsg.quotedMessageId != null) {
                db.messageDao().updateReaction(meshMsg.quotedMessageId!!, meshMsg.content.ifBlank { null })
                MallaEventBus.messageReceived.emit(meshMsg)
                return
            }

            if (meshMsg.type == "poll_vote") {
                try {
                    val json = org.json.JSONObject(meshMsg.content)
                    val pollId = json.getString("pollId")
                    val optionId = json.getString("optionId")
                    db.pollDao().incrementVoteCount(optionId, 1)
                    MallaEventBus.messageReceived.emit(meshMsg)
                } catch (e: Exception) {
                    Log.e(TAG, "Error procesando poll_vote: ${e.message}", e)
                }
                return
            }

            if (meshMsg.type == "ack" && meshMsg.messageId != null) {
                val newStatus = when (meshMsg.content) {
                    "1" -> 1
                    "2" -> 2
                    else -> 1
                }
                db.messageDao().updateStatus(meshMsg.messageId!!, newStatus)
                DiagnosticsLogger.log(TAG, "[ACK] Mensaje ${meshMsg.messageId} actualizado a status=$newStatus (1c)")
                // Fix 1c: emitir a la UI para que refresque el checkmark al instante
                MallaEventBus.messageReceived.emit(meshMsg)
                return
            }


            if (meshMsg.type == "session_reset") {
                val senderId = meshMsg.senderId
                DiagnosticsLogger.log(TAG, "[SESSION_RESET] Recibido de $senderId")
                ChatCryptoManager.resetRatchet(senderId)
                ChatCryptoManager.resetBundleSent(senderId)
                com.malla.mvp.util.SystemBannerHelper.insertSessionResetBanner(context, senderId, meshMsg.timestamp)
                MallaEventBus.messageReceived.emit(meshMsg)
                try {
                    TransportManager.send(senderId, MeshMessage(
                        senderId = IdentityManager.getIdentityId(),
                        content = "",
                        type = "session_reset_ack",
                        timestamp = System.currentTimeMillis()
                    ))
                } catch (e: Exception) {
                    DiagnosticsLogger.log(TAG, "[SESSION_RESET] Error ack: ${e.message}")
                }
                return
            }

            if (meshMsg.type == "session_reset_ack") {
                DiagnosticsLogger.log(TAG, "[SESSION_RESET_ACK] Recibido de ${meshMsg.senderId}")
                return
            }

            if (meshMsg.type == "edit" && meshMsg.quotedMessageId != null) {
                val originalId = meshMsg.quotedMessageId!!
                db?.messageDao()?.updateContent(originalId, meshMsg.content)
                MallaEventBus.messageReceived.emit(meshMsg)
                return
            }

            if (meshMsg.type == "delete_for_all" && meshMsg.quotedMessageId != null) {
                val originalId = meshMsg.quotedMessageId!!
                db?.messageDao()?.markAsDeleted(originalId)
                MallaEventBus.messageReceived.emit(meshMsg)
                return
            }

            // Iter 52: filtro final. Cualquier tipo que no sea un mensaje real de usuario
            // no debe llegar a la DB ni a la UI. Atrapa tipos desconocidos, edit/reaction
            // sin quotedMessageId, tipos nuevos no manejados, etc.
            if (meshMsg.type !in setOf("chat", "sms", "zumbido")) {
                DiagnosticsLogger.log(TAG, "Tipo de control sin branch explícito: '${meshMsg.type}' de ${meshMsg.senderId} — ignorado (no se inserta)")
                return
            }

            val conversationId = meshMsg.senderId

            val conversationDao = db.conversationDao()
            val messageDao = db.messageDao()

            var conv = conversationDao.getConversationById(conversationId)
            if (conv == null) {
                val peerName = meshMsg.senderName
                    ?: NetworkService.connectedPeers[conversationId]
                    ?: ProximityEngine.nearbyUsers.value.firstOrNull { it.userId == conversationId }?.displayName
                    ?: "Peer ${conversationId.take(8)}"
                conv = ConversationEntity(
                    id = conversationId,
                    title = peerName,
                    lastMessage = meshMsg.content.take(30),
                    timestamp = meshMsg.timestamp,
                    unreadCount = 1
                )
                conversationDao.insertConversation(conv)
                try {
                    com.malla.mvp.util.SystemBannerHelper.insertSecurityBanner(
                        context,
                        conversationId,
                        meshMsg.timestamp - 1L
                    )
                    DiagnosticsLogger.log(TAG, "[BANNER] Security banner re-inserted on conversation re-creation for $conversationId (ts=" + (meshMsg.timestamp - 1L) + ")")
                } catch (e: Exception) {
                    DiagnosticsLogger.log(TAG, "[BANNER] Error re-inserting banner: " + (e.message ?: ""))
                }
            } else {
                conversationDao.updateLastMessage(
                    conversationId,
                    meshMsg.content.take(30),
                    meshMsg.timestamp
                )
            }

            val msgEntity = MessageEntity(
                // Iter 52c: ID determinístico. Si el mensaje llega por TCP + BLE + rebote,
                // los 3 usan el MISMO ID y Room deduplica automáticamente (PK).
                // Solo cae a UUID random si el emisor no puso messageId.
                id = deterministicId, // Fix iter 57: evitar duplicados
                conversationId = conversationId,
                content = meshMsg.content,
                timestamp = meshMsg.timestamp,
                isOwn = false,
                status = 1,
                quotedMessageId = meshMsg.quotedMessageId,
                quotedMessageContent = meshMsg.quotedMessageContent,
                expireAt = meshMsg.expireAt,
                viewOnce = meshMsg.viewOnce,
                // Iter 53: persistir el type para que la UI pueda filtrar sin heurísticas
                type = meshMsg.type
            )
            // Fix iter 57: no insertar control messages en Room
            if (msgEntity.type == "chat" || msgEntity.type == "sms") {
                DiagnosticsLogger.log(TAG, "INSERT en DB: id=${msgEntity.id}, type=${msgEntity.type}, content=${msgEntity.content.take(40)}")
                if (msgEntity.encrypted) {
                    LogBuffer.add(TAG, "[SEC] Mensaje guardado cifrado en DB. Ciphertext len=${msgEntity.content.length}")
                } else {
                    LogBuffer.add(TAG, "[SEC] WARN: Mensaje guardado SIN cifrar en DB (encrypted=false)")
                }
                messageDao.insertMessage(msgEntity)
            } else {
                DiagnosticsLogger.log(TAG, "Control message ignorado en Room: type=${msgEntity.type}")
            }

            // Notificar mensaje si la app no está en primer plano
            if (!com.malla.mvp.MainActivity.appForeground) {
                val senderName = NetworkService.connectedPeers[conversationId] ?: conv?.title ?: "Nuevo mensaje"
                NotificationHelper.showMessageNotification(context, conversationId, senderName, meshMsg.content)
                DiagnosticsLogger.log(TAG, "Notificación de mensaje mostrada para $conversationId")
            }

            // Enviar ACK=1 (delivered) al emisor si el mensaje trae messageId.
            // ACK=2 (read) se envía cuando el receptor abre la conversación (type="read_all").
            if (meshMsg.type == "chat" && meshMsg.messageId != null && meshMsg.senderId != "self") {
                // Por TCP
                try {
                    NetworkService.sendMessageToContact(
                        meshMsg.senderId,
                        MeshMessage(
                            content = "1",
                            senderId = IdentityManager.getIdentityId(),
                            type = "ack",
                            messageId = meshMsg.messageId
                        )
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Error enviando ack TCP: ${e.message}")
                }
                // Por BLE (broadcast a todos los conectados)
                try {
                    val ackJson = org.json.JSONObject().apply {
                        put("senderId", IdentityManager.getIdentityId())
                        put("content", "1")
                        put("messageId", meshMsg.messageId)
                        put("type", "ack")
                        put("timestamp", System.currentTimeMillis())
                    }.toString()
                    BleTransport.broadcast(ackJson.toByteArray(Charsets.UTF_8))
                } catch (e: Exception) {
                    Log.e(TAG, "Error enviando ack BLE: ${e.message}")
                }
            }

            // NOTA: la marca de "leído" (status=2) para mensajes propios NO ocurre aquí.
            // Se hace vía type="read_all" cuando el peer abre la conversación.

            MallaEventBus.messageReceived.emit(meshMsg)
            if (meshMsg.type == "zumbido") {
                MallaEventBus.zumbidoReceived.emit(meshMsg)
            }
            LogBuffer.add(TAG, "Mensaje guardado de ${meshMsg.senderId}")
        } catch (e: Exception) {
            Log.e(TAG, "Error: ${e.message}", e)
        }
    }

    fun stop() {
        bloomFilter.stopAutoRotation()
        started = false
    }
}
