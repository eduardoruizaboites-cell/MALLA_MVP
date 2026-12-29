package com.malla.mvp.network
import com.malla.mvp.data.entity.MeshMessage

import com.malla.mvp.core.engine.DiagnosticsLogger
import com.malla.mvp.identity.IdentityManager
import com.malla.mvp.crypto.ChatCryptoManager
import com.malla.mvp.core.crypto.x3dh.PrekeyBundle
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import com.malla.mvp.network.BleManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Orquestador de transporte de mensajería.
 * Decide el mejor canal disponible (TCP/IP, BLE, Wi-Fi Direct) y expone estado.
 */
object TransportManager {
    private const val TAG = "TransportManager"

    enum class TransportStatus {
        IDLE,
        TCP_CONNECTED,
        BLE_CONNECTED,
        WIFI_DIRECT_CONNECTED,
        ERROR
    }

    private val _status = MutableStateFlow(TransportStatus.IDLE)
    val status: StateFlow<TransportStatus> = _status

    private val _activeTransport = MutableStateFlow("TCP")
    val activeTransport: StateFlow<String> = _activeTransport

    fun start(context: android.content.Context) {
        DiagnosticsLogger.log(TAG, "TransportManager iniciado")
        // Se llama desde MeshChatService o MainActivity
    }

    fun updateStatus(newStatus: TransportStatus, transportName: String) {
        _status.value = newStatus
        _activeTransport.value = transportName
        DiagnosticsLogger.log(TAG, "Transporte activo: $transportName (${newStatus.name})")
    }

    suspend fun send(contactId: String, message: MeshMessage): Boolean = withContext(Dispatchers.IO) {
        val context = com.malla.mvp.App.context

        // Enviar bundle_exchange SOLO UNA VEZ por contacto
        // FIX Bug 2: markBundleSent solo si el envío BLE retorna true.
        // Si falla (Bug E GATT congestion), resetBundleSent → próximo send reintenta.
        if (context != null && ChatCryptoManager.markBundleSent(contactId)) {
            var bundleSendOk = false
            try {
                val ctx = com.malla.mvp.App.context
                if (ctx != null) {
                    val bundle = ChatCryptoManager.getLocalPrekeyBundle(ctx)
                    if (bundle != null) {
                        val bundlePayload = org.json.JSONObject().apply {
                            put("senderId", IdentityManager.getIdentityId())
                            put("type", "bundle_exchange")
                            put("content", Base64.encodeToString(bundle.serialize(), Base64.NO_WRAP))
                            put("timestamp", System.currentTimeMillis())
                        }.toString().toByteArray(Charsets.UTF_8)
                        val nearby = ProximityEngine.nearbyUsers.value.firstOrNull { it.userId == contactId }
                        val device = nearby?.bluetoothDevice ?: BleManager.foundBluetoothDevices.value.firstOrNull()
                        if (device != null) {
                            kotlinx.coroutines.delay(200)
                            bundleSendOk = BleManager.connectAndWriteData(device, BleManager.MESSAGE_CHAR_UUID, bundlePayload)
                            if (bundleSendOk) {
                                DiagnosticsLogger.log(TAG, "[BUNDLE] Enviado bundle_exchange a $contactId (única vez)")
                            } else {
                                DiagnosticsLogger.log(TAG, "[BUNDLE] Falló envío a $contactId — se reintentará en próximo send")
                                ChatCryptoManager.resetBundleSent(contactId)
                            }
                        } else {
                            DiagnosticsLogger.log(TAG, "[BUNDLE] Sin device para $contactId — flag reseteado")
                            ChatCryptoManager.resetBundleSent(contactId)
                        }
                    }
                }
            } catch (e: Exception) {
                DiagnosticsLogger.log(TAG, "[BUNDLE] Error enviando bundle_exchange: ${e.message}")
                ChatCryptoManager.resetBundleSent(contactId)
            }
        }

        val tcpConnected = NetworkService.isContactConnected(contactId)
        DiagnosticsLogger.log(TAG, "Enviando mensaje a $contactId; TCP conectado=$tcpConnected")

        // 1. TCP primero si el peer está conectado por red (más rápido, sin límite de MTU)
        if (tcpConnected) {
            try {
                DiagnosticsLogger.log(TAG, "Usando TCP (peer conectado por red)")
                NetworkService.sendMessageToContact(contactId, message)
                updateStatus(TransportStatus.TCP_CONNECTED, "TCP")
                return@withContext true
            } catch (e: Exception) {
                DiagnosticsLogger.log(TAG, "TCP falló, cayendo a BLE: ${e.message}")
            }
        }

        // 1.5 WebRTC (internet global, requiere servidor de señalización)
        if (com.malla.mvp.core.config.MeshFlags.enableWebRtcTransport) {
            try {
                DiagnosticsLogger.log(TAG, "Intentando WebRTC para $contactId")
                val result = GlobalTransport.sendToContact(contactId, message)
                if (result.isSuccess) {
                    updateStatus(TransportStatus.TCP_CONNECTED, "WebRTC")
                    DiagnosticsLogger.log(TAG, "WebRTC enviado a $contactId")
                    return@withContext true
                } else {
                    DiagnosticsLogger.log(TAG, "WebRTC falló: ${result.exceptionOrNull()?.message}")
                }
            } catch (e: Exception) {
                DiagnosticsLogger.log(TAG, "WebRTC excepción: ${e.message}")
            }
        }

        // 2. BLE broadcast como fallback (mesh sin infraestructura)
        try {
            val context = com.malla.mvp.App.context
            val peerBundle = if (context != null) ChatCryptoManager.getPeerBundle(context, contactId) else null
            
            // Solo cifrar mensajes de tipo "chat"
            val cryptoResult = if (context != null && peerBundle != null && message.type == "chat") {
                kotlinx.coroutines.runBlocking {
                    ChatCryptoManager.encrypt(context, contactId, message.content, peerBundle)
                }
            } else null

            // FIX 1.1b: NUNCA enviar plaintext. Si falla el cifrado o falta el bundle,
            // abortar el envío. El mensaje se queda en la cola persistente (MessageRetryWorker).
            if (message.type == "chat" && cryptoResult == null) {
                DiagnosticsLogger.log(TAG, "[SEND] crypto=FALLBACK_QUEUED — Mensaje a $contactId no enviado por BLE (falta bundle o ratchet). Queda en cola.")
                return@withContext false
            }

            val payload = org.json.JSONObject().apply {
                put("senderId", message.senderId)
                if (cryptoResult != null) {
                    put("content", cryptoResult.second)
                    put("crypto_type", cryptoResult.first)
                } else {
                    // Solo mensajes de control (typing, read_all, etc) llegan aquí
                    put("content", message.content)
                    put("crypto_type", "plain")
                }
                put("messageId", message.messageId ?: "")
                put("type", message.type ?: "chat")
                put("timestamp", message.timestamp)
                // Fase 2m(2): view-once + expire + quote ahora viajan por el wire BLE.
                // Bug previo: el receptor leia default (false/null) porque estos campos
                // no se serializaban en el JSON — view-once nunca funcionaba en receptor.
                put("viewOnce", message.viewOnce)
                message.expireAt?.let { put("expireAt", it) }
                message.quotedMessageId?.let { put("quotedMessageId", it) }
                message.quotedMessageContent?.let { put("quotedMessageContent", it) }
                // El bundle ya NO se adjunta aquí. Se envía en un mensaje bundle_exchange separado.
            }.toString().toByteArray(Charsets.UTF_8)
            DiagnosticsLogger.log(TAG, "Intentando enviar por BLE: ${message.content.take(30)}")
            var sentBle = false
            val nearby = ProximityEngine.nearbyUsers.value.firstOrNull { it.userId == contactId }
            val allNearby = ProximityEngine.nearbyUsers.value
            DiagnosticsLogger.log(
                TAG,
                "Contacto=$contactId | nearbyUsers=${allNearby.map { "${it.userId}:${it.displayName}:${it.bluetoothDevice?.address}" }}"
            )
            if (nearby == null) {
                DiagnosticsLogger.log(
                    TAG,
                    "AVISO: contacto $contactId NO está en nearbyUsers. Fallback a firstOrNull (posible envío a device incorrecto)."
                )
            }
            val device = nearby?.bluetoothDevice ?: BleManager.foundBluetoothDevices.value.firstOrNull()
            DiagnosticsLogger.log(TAG, "Dispositivo BLE seleccionado: ${device?.address ?: "null"} para contacto $contactId")
            if (device != null) {
                // Método directo más confiable: conectar y escribir característica
                DiagnosticsLogger.log(TAG, "Intentando connectAndWriteData a ${device.address}")
                sentBle = withContext(NonCancellable) {
                    BleManager.connectAndWriteData(device, BleManager.MESSAGE_CHAR_UUID, payload)
                }
                DiagnosticsLogger.log(TAG, "BLE connectAndWriteData resultado=$sentBle")
            }
            if (!sentBle) {
                DiagnosticsLogger.log(TAG, "Fallback a broadcast/sendWithRetry")
                sentBle = BleTransport.broadcast(payload)
                DiagnosticsLogger.log(TAG, "BLE broadcast resultado=$sentBle")
                if (!sentBle && device != null) {
                    DiagnosticsLogger.log(TAG, "Reintentando sendWithRetry a ${device.address}")
                    sentBle = withContext(NonCancellable) {
                        BleTransport.sendWithRetry(device, payload)
                    }
                    DiagnosticsLogger.log(TAG, "BLE sendWithRetry resultado=$sentBle")
                }
            }
            if (sentBle) {
                updateStatus(TransportStatus.BLE_CONNECTED, "BLE")
                if (cryptoResult != null && cryptoResult.first == "x3dh_init") {
                    try {
                        val ctxForRetry = com.malla.mvp.App.context
                        if (ctxForRetry != null) {
                            com.malla.mvp.network.PendingRetryHelper.retryPendingForContact(ctxForRetry, contactId)
                        }
                    } catch (e: Exception) {
                        DiagnosticsLogger.log(TAG, "[HS-RETRY] err: " + (e.message ?: ""))
                    }
                }
                return@withContext true
            }
            if (cryptoResult?.first == "x3dh_init") {
                DiagnosticsLogger.log(TAG, "[RATCHET] Envío x3dh_init falló. Reset para $contactId.")
                ChatCryptoManager.resetRatchet(contactId)
            }
        } catch (e: Exception) {
            DiagnosticsLogger.log(TAG, "Error BLE: ${e.message}")
        }

        // 3. Wi-Fi Direct SOLO para mensajes de control (chat NO: WiFi Direct envía plaintext)
        if (message.type != "chat") {
            try {
                val wfdPayload = org.json.JSONObject().apply {
                    put("senderId", message.senderId)
                    put("content", message.content)
                    put("messageId", message.messageId ?: "")
                    put("type", message.type ?: "chat")
                    put("timestamp", message.timestamp)
                }.toString()
                val sentWfd = WifiDirectManager.broadcast(wfdPayload)
                if (sentWfd) {
                    updateStatus(TransportStatus.WIFI_DIRECT_CONNECTED, "Wi-Fi Direct")
                    return@withContext true
                }
            } catch (e: Exception) {
                DiagnosticsLogger.log(TAG, "Error Wi-Fi Direct: ${e.message}")
            }
        } else {
            DiagnosticsLogger.log(TAG, "Wi-Fi Direct omitido para chat (envía plaintext)")
        }

        // 4. Sin canal activo en el momento: NetworkService lo deja en su cola
        // pendingMessages (memoria) y lo reenviará cuando el peer abra TCP.
        // Devolvemos false para que el caller NO marque el mensaje como entregado:
        // queda en status=0 (SENT) hasta que el ACK del receptor llegue.
        try {
            NetworkService.sendMessageToContact(contactId, message)
            updateStatus(TransportStatus.ERROR, "NONE")
            DiagnosticsLogger.log(TAG, "Sin canal activo: mensaje en cola pendiente (no entregado)")
        } catch (e: Exception) {
            DiagnosticsLogger.log(TAG, "Error encolando mensaje: ${e.message}")
            updateStatus(TransportStatus.ERROR, "NONE")
        }
        return@withContext false
    }
    suspend fun sendTyping(contactId: String, isTyping: Boolean) = withContext(Dispatchers.IO) {
        try {
            // Fix iter 61: intentar TCP primero (latencia ~50ms vs BLE 2-15s).
            // Sin esto el typing llega DESPUÉS que los mensajes al receptor.
            if (NetworkService.isContactConnected(contactId)) {
                try {
                    val typingMsg = MeshMessage(
                        senderId = IdentityManager.getIdentityId(),
                        content = if (isTyping) "1" else "0",
                        timestamp = System.currentTimeMillis(),
                        type = "typing"
                    )
                    NetworkService.sendMessageToContact(contactId, typingMsg)
                    DiagnosticsLogger.log(TAG, "Typing enviado por TCP a $contactId (isTyping=$isTyping)")
                    return@withContext
                } catch (e: Exception) {
                    DiagnosticsLogger.log(TAG, "Typing TCP falló, cayendo a BLE: ${e.message}")
                }
            }
            val payload = org.json.JSONObject().apply {
                put("senderId", IdentityManager.getIdentityId())
                put("type", "typing")
                put("content", if (isTyping) "1" else "0")
                put("timestamp", System.currentTimeMillis())
            }.toString().toByteArray(Charsets.UTF_8)
            val nearby = ProximityEngine.nearbyUsers.value.firstOrNull { it.userId == contactId }
            val device = nearby?.bluetoothDevice ?: BleManager.foundBluetoothDevices.value.firstOrNull()
            DiagnosticsLogger.log(TAG, "Dispositivo BLE seleccionado: ${device?.address ?: "null"} para contacto $contactId")
            if (device != null) {
                withContext(NonCancellable) {
                    BleManager.connectAndWriteData(device, BleManager.MESSAGE_CHAR_UUID, payload)
                }
            } else {
                BleTransport.broadcast(payload)
            }
        } catch (e: Exception) {
            DiagnosticsLogger.log(TAG, "Error enviando typing: ${e.message}")
        }
    }

}