package com.malla.mvp.network

import com.malla.mvp.util.ToastHelper
import android.content.Context
import com.malla.mvp.core.engine.DiagnosticsLogger
import android.widget.Toast
import com.malla.mvp.core.model.ContactInvitation
import com.malla.mvp.core.model.NearbyUser
import com.malla.mvp.identity.IdentityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import android.bluetooth.BluetoothAdapter
import java.util.UUID
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

object InvitationManager {
    private var appContext: Context? = null
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _incomingInvitation = kotlinx.coroutines.flow.MutableStateFlow<ContactInvitation?>(null)
    private val _acceptanceReceived = MutableSharedFlow<Pair<String,Int>>(replay = 0)
    val acceptanceReceived = _acceptanceReceived.asSharedFlow()
    val incomingInvitation: kotlinx.coroutines.flow.StateFlow<ContactInvitation?> = _incomingInvitation

    fun clearIncoming() { _incomingInvitation.value = null }
    private val invitationCharUuid = UUID.fromString("0000abcd-0002-1000-8000-00805f9b34fb")
    private const val PREFS_NAME = "invitation_codes"
    private const val EXPIRATION_MS = 24 * 60 * 60 * 1000L

    /**
     * Inicia la escucha de invitaciones BLE entrantes.
     * Debe llamarse al arrancar la app.
     */
    fun start(context: Context) {
        // Iter 47: escuchar aceptaciones entrantes y emitir al bus
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            BleTransport.acceptancePayloads.collect { payload ->
                processIncomingAcceptancePayload(payload)
            }
        }
        appContext = context.applicationContext
        // Recrear el scope si fue cancelado por un stop() previo. Android mata
        // services agresivamente (sobre todo en API 30+); si el scope queda muerto,
        // las invitaciones dejan de llegar hasta reinstalar la app.
        if (!scope.isActive) {
            DiagnosticsLogger.log("InvitationManager", "scope cancelado detectado; recreando")
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        }
        scope.launch {
            BleTransport.invitationPayloads.collect { payload ->
                processIncomingInvitationPayload(payload)
            }
        }
    }

    fun stop() {
        scope.cancel()
    }

    /**
     * Invitación pendiente de mostrar. Si la app se cerró antes de aceptarla,
     * se persiste y se recupera al reabrir.
     */
    fun savePendingInvitation(context: Context, invitation: ContactInvitation) {
        try {
            val json = org.json.JSONObject().apply {
                put("senderUserId", invitation.senderUserId)
                put("senderDisplayName", invitation.senderDisplayName)
                put("senderAvatarSeed", invitation.senderAvatarSeed)
                put("senderPublicKey", invitation.senderPublicKey)
                put("ts", System.currentTimeMillis())
            }
            context.getSharedPreferences("invitation_codes", Context.MODE_PRIVATE)
                .edit().putString("pending_invitation", json.toString()).apply()
        } catch (_: Exception) {}
    }

    fun loadPendingInvitation(context: Context): ContactInvitation? {
        return try {
            val prefs = context.getSharedPreferences("invitation_codes", Context.MODE_PRIVATE)
            val raw = prefs.getString("pending_invitation", null) ?: return null
            val json = org.json.JSONObject(raw)
            // Expira a las 24h
            val ts = json.optLong("ts", 0L)
            if (System.currentTimeMillis() - ts > 24 * 60 * 60 * 1000L) {
                prefs.edit().remove("pending_invitation").apply()
                return null
            }
            ContactInvitation(
                senderUserId = json.optString("senderUserId", ""),
                senderDisplayName = json.optString("senderDisplayName", "Usuario Malla"),
                senderAvatarSeed = json.optInt("senderAvatarSeed", 0),
                senderPublicKey = json.optString("senderPublicKey", ""),
                preferredChannels = listOf("BLE")
            )
        } catch (_: Exception) { null }
    }

    fun clearPendingInvitation(context: Context) {
        try {
            context.getSharedPreferences("invitation_codes", Context.MODE_PRIVATE)
                .edit().remove("pending_invitation").apply()
        } catch (_: Exception) {}
    }

    fun processIncomingInvitationPayload(payload: String) {
        try {
            val json = JSONObject(payload)
            val invitation = ContactInvitation(
                senderUserId = json.optString("senderUserId", ""),
                senderDisplayName = json.optString("senderDisplayName", "Usuario Malla"),
                senderAvatarSeed = json.optInt("senderAvatarSeed", 0),
                senderPublicKey = json.optString("senderPublicKey", ""),
                preferredChannels = listOf("BLE")
            )
            _incomingInvitation.value = invitation
            try {
                appContext?.let { ctx -> savePendingInvitation(ctx, invitation) }
            } catch (_: Exception) {}
            DiagnosticsLogger.log("InvitationManager", "Invitación procesada de ${invitation.senderDisplayName} (persistida)")
        } catch (e: Exception) {
            DiagnosticsLogger.log("InvitationManager", "Error parseando invitación: ${e.message}")
        }
    }

    /**
     * Genera un código de invitación de 12 dígitos con expiración de 24h.
     * Devuelve el código como String.
     */
    fun generateInvitationCode(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val code = java.util.UUID.randomUUID().toString()
            .replace("-", "")
            .take(12)
            .uppercase()
        val userId = IdentityManager.getIdentityId()
        val localIp = DhtService.getLocalAddress() ?: "unknown"
        val timestamp = System.currentTimeMillis()
        prefs.edit()
            .putString("code_$code", userId)
            .putLong("code_time_$code", timestamp)
            .putString("last_user_id", userId)
            .putString("last_local_ip", localIp)
            .apply()
        DiagnosticsLogger.log("InvitationManager", "Código generado: $code para userId=$userId")
        return code
    }

    /**
     * Valida un código de invitación de 12 dígitos.
     * Devuelve el userId asociado si es válido y no ha expirado, o null si es inválido/expirado.
     */
    fun validateInvitationCode(context: Context, code: String): String? {
        val normalized = code.trim().uppercase()
        if (normalized.length != 12) {
            DiagnosticsLogger.log("InvitationManager", "Código inválido: longitud incorrecta")
            return null
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val userId = prefs.getString("code_$normalized", null)
        val timestamp = prefs.getLong("code_time_$normalized", 0L)
        if (userId == null) {
            DiagnosticsLogger.log("InvitationManager", "Código no encontrado: $normalized")
            return null
        }
        val expired = System.currentTimeMillis() - timestamp > EXPIRATION_MS
        if (expired) {
            DiagnosticsLogger.log("InvitationManager", "Código expirado: $normalized")
            return null
        }
        DiagnosticsLogger.log("InvitationManager", "Código válido: $normalized, userId=$userId")
        return userId
    }

    suspend fun sendInvitation(context: Context, user: NearbyUser) {
        DiagnosticsLogger.log("InvitationManager", "[sendInvitation] INICIO user=${user.displayName} userId=${user.userId} device=${user.bluetoothDevice?.address ?: "null"}")
        try {
            val myId = IdentityManager.getIdentityId()
            DiagnosticsLogger.log("InvitationManager", "[sendInvitation] myId=$myId")
            val myName = IdentityManager.getUserName(context)
            val myPubKey = IdentityManager.getPublicKeyBase64() ?: ""
            DiagnosticsLogger.log("InvitationManager", "[sendInvitation] pubKey length=${myPubKey.length}")
            val rawIp = DhtService.getLocalAddress() ?: ""
            val myIp = if (isLocalIp(rawIp)) rawIp else ""
            DiagnosticsLogger.log("InvitationManager", "[sendInvitation] myIp=$myIp (raw=$rawIp)")

            val invitation = ContactInvitation(
                senderUserId = myId,
                senderDisplayName = myName,
                senderAvatarSeed = 0,
                senderPublicKey = myPubKey,
                preferredChannels = listOf("BLE", "mDNS", "DHT")
            )

            val json = JSONObject().apply {
                // Iter 54: type explicito para que el receptor no lo trate como chat.
                put("type", "invitation")
                put("senderUserId", invitation.senderUserId)
                put("senderDisplayName", invitation.senderDisplayName)
                put("senderAvatarSeed", invitation.senderAvatarSeed)
                put("senderPublicKey", invitation.senderPublicKey)
                put("timestamp", invitation.timestamp)
                put("nonce", invitation.nonce)
                put("senderDeviceAddress", BleManager.getAdapter()?.address ?: "")
                put("senderLocalIp", myIp)
            }.toString()
            DiagnosticsLogger.log("InvitationManager", "[sendInvitation] JSON preparado (${json.length} chars)")

            // Iter 52: cascada — TCP primero si el peer está conectado por red.
            // user.userId puede ser null cuando el peer solo se descubrió por mDNS sin BLE.
            val peerUserId = user.userId
            val sentViaTcp = if (!peerUserId.isNullOrBlank()) {
                trySendViaTcp(peerUserId, json, "invitation")
            } else {
                DiagnosticsLogger.log("InvitationManager", "[sendInvitation] userId null — TCP omitido, se intenta BLE")
                false
            }
            if (sentViaTcp) {
                DiagnosticsLogger.log("InvitationManager", "[sendInvitation] Enviado por TCP a ${user.userId}")
                withContext(Dispatchers.Main) {
                    ToastHelper.show(context, "Solicitud enviada a ${user.displayName}", Toast.LENGTH_LONG)
                }
                return
            }

            val targetDevice = user.bluetoothDevice
            if (targetDevice == null) {
                DiagnosticsLogger.log("InvitationManager", "[sendInvitation] SIN device BLE ni TCP para ${user.displayName}")
                withContext(Dispatchers.Main) {
                    ToastHelper.show(context, "Sin canal disponible para ${user.displayName}", Toast.LENGTH_LONG)
                }
                return
            }

            DiagnosticsLogger.log("InvitationManager", "[sendInvitation] Enviando por BLE a ${targetDevice.address}")
            val sent = BleManager.connectAndWriteData(
                targetDevice,
                BleTransport.INVITE_CHAR_UUID,
                json.toByteArray(Charsets.UTF_8)
            )
            DiagnosticsLogger.log("InvitationManager", "[sendInvitation] connectAndWriteData resultado=$sent")
            withContext(Dispatchers.Main) {
                val msg = if (sent) "Solicitud enviada a ${user.displayName}" else "No se pudo enviar a ${user.displayName}"
                ToastHelper.show(context, msg, Toast.LENGTH_LONG)
            }
        } catch (e: Throwable) {
            val stack = e.stackTraceToString().take(600)
            DiagnosticsLogger.log("InvitationManager", "[sendInvitation] EXCEPCIÓN: ${e.javaClass.simpleName}: ${e.message}")
            DiagnosticsLogger.log("InvitationManager", "[sendInvitation] STACK: $stack")
            try {
                withContext(Dispatchers.Main) {
                    ToastHelper.show(context, "Error invitación: ${e.message}", Toast.LENGTH_LONG)
                }
            } catch (_: Exception) {}
        }
    }

    private fun isLocalIp(ip: String): Boolean {
        if (ip.isBlank()) return false
        return ip.startsWith("10.") ||
               ip.startsWith("192.168.") ||
               ip.startsWith("169.254.") ||
               (ip.startsWith("172.") && run {
                   val second = ip.split(".").getOrNull(1)?.toIntOrNull() ?: return@run false
                   second in 16..31
               })
    }

    suspend fun sendAcceptance(context: Context, invitation: ContactInvitation) {
        val myUserId = IdentityManager.getIdentityId()
        val myName = IdentityManager.getUserName(context)
        val myAvatarSeed = 0
        // Iter 54: formato JSON con type explicito para que el receptor no lo
        // trate como chat. Retrocompatibilidad con formato legacy ACCEPT|...
        // se maneja en processIncomingAcceptancePayload.
        val payload = JSONObject().apply {
            put("type", "accept")
            put("targetUserId", invitation.senderUserId)
            put("acceptorUserId", myUserId)
            put("acceptorName", myName)
            put("acceptorAvatarSeed", myAvatarSeed)
            put("timestamp", System.currentTimeMillis())
        }.toString()
        DiagnosticsLogger.log("InvitationManager", "[sendAcceptance] Enviando ACCEPT a ${invitation.senderUserId}")
        // Iter 52: cascada — TCP primero si el peer está conectado por red
        val sentViaTcp = trySendViaTcp(invitation.senderUserId, payload, "accept")
        if (sentViaTcp) {
            DiagnosticsLogger.log("InvitationManager", "[sendAcceptance] Enviado por TCP a ${invitation.senderUserId}")
            return
        }
        // Fase 2d: retry con backoff — ventana 30 intentos x 2s = 60s
        val maxAttempts = 30
        val delayMs = 2000L
        for (attempt in 1..maxAttempts) {
            if (attempt > 1) {
                if (trySendViaTcp(invitation.senderUserId, payload, "accept")) {
                    DiagnosticsLogger.log("InvitationManager", "[sendAcceptance] Enviado por TCP en intento $attempt")
                    return
                }
            }
            val targetDevice = ProximityEngine.nearbyUsers.value
                .firstOrNull { it.userId == invitation.senderUserId }
                ?.bluetoothDevice
            if (targetDevice != null) {
                val ok = BleManager.connectAndWriteData(
                    targetDevice,
                    BleTransport.INVITE_CHAR_UUID,
                    payload.toByteArray(Charsets.UTF_8)
                )
                DiagnosticsLogger.log("InvitationManager", "[sendAcceptance] connectAndWriteData resultado=$ok (intento $attempt)")
                if (ok) return
            } else if (attempt == 1 || attempt % 5 == 0) {
                DiagnosticsLogger.log("InvitationManager", "[sendAcceptance] peer no en nearby (intento $attempt/$maxAttempts) - esperando ${delayMs}ms")
            }
            if (attempt < maxAttempts) delay(delayMs)
        }
        DiagnosticsLogger.log("InvitationManager", "[sendAcceptance] FALLO definitivo tras $maxAttempts intentos para ${invitation.senderUserId}")
    }

    /**
     * Iter 52: procesa un payload de ACCEPT (por BLE o por TCP). Extraído del bloque
     * de BleTransport.acceptancePayloads.collect para reutilizarse desde MessageReceiver.
     */
    fun processIncomingAcceptancePayload(payload: String) {
        try {
            // Iter 54: dual-parse. Formato nuevo = JSON con type=accept.
            // Formato legacy (iter 47-53) = "ACCEPT|target|acceptor|name|seed".
            val trimmed = payload.trimStart()
            var targetUserId: String? = null
            var acceptorUserId: String? = null
            var acceptorName: String? = null
            var acceptorAvatarSeed: Int = 0
            var format = "unknown"

            if (trimmed.startsWith("{")) {
                val json = org.json.JSONObject(trimmed)
                if (json.optString("type") != "accept") {
                    DiagnosticsLogger.log("InvitationManager", "ACCEPT JSON con type inesperado: ${json.optString("type")} — ignorado")
                    return
                }
                targetUserId = json.optString("targetUserId", "").takeIf { it.isNotBlank() }
                acceptorUserId = json.optString("acceptorUserId", "").takeIf { it.isNotBlank() }
                acceptorName = json.optString("acceptorName", "Usuario Malla")
                acceptorAvatarSeed = json.optInt("acceptorAvatarSeed", 0)
                format = "json"
            } else if (payload.startsWith("ACCEPT|")) {
                val parts = payload.split("|")
                if (parts.size >= 5) {
                    targetUserId = parts[1]
                    acceptorUserId = parts[2]
                    acceptorName = parts[3]
                    acceptorAvatarSeed = parts[4].toIntOrNull() ?: 0
                    format = "legacy"
                }
            }

            if (targetUserId == null || acceptorUserId == null || acceptorName == null) {
                DiagnosticsLogger.log("InvitationManager", "ACCEPT con formato no reconocido: ${payload.take(60)}")
                return
            }

            val myUserId = IdentityManager.getIdentityId()
            if (targetUserId == myUserId) {
                DiagnosticsLogger.log("InvitationManager", "ACCEPT($format) para mi de $acceptorName ($acceptorUserId)")
                com.malla.mvp.events.MallaEventBus.acceptanceReceived.tryEmit(
                    Triple(acceptorUserId, acceptorName, acceptorAvatarSeed)
                )
            } else {
                DiagnosticsLogger.log("InvitationManager", "ACCEPT($format) para $targetUserId (ignorado)")
            }
        } catch (e: Exception) {
            DiagnosticsLogger.log("InvitationManager", "Error parseando ACCEPT: ${e.message}")
        }
    }

    /**
     * Iter 52: intenta enviar un payload de control (invitation/accept) por TCP si el peer
     * está conectado por red. Devuelve true si el envío fue exitoso por TCP.
     */
    private suspend fun trySendViaTcp(targetUserId: String, payload: String, type: String): Boolean {
        return try {
            if (!NetworkService.isContactConnected(targetUserId)) {
                DiagnosticsLogger.log("InvitationManager", "[trySendViaTcp] peer $targetUserId NO conectado por TCP")
                return false
            }
            val ok = TransportManager.send(targetUserId, com.malla.mvp.data.entity.MeshMessage(
                content = payload,
                senderId = IdentityManager.getIdentityId(),
                type = type,
                timestamp = System.currentTimeMillis(),
                messageId = java.util.UUID.randomUUID().toString()
            ))
            DiagnosticsLogger.log("InvitationManager", "[trySendViaTcp] type=$type target=$targetUserId resultado=$ok")
            ok
        } catch (e: Exception) {
            DiagnosticsLogger.log("InvitationManager", "[trySendViaTcp] excepción: ${e.message}")
            false
        }
    }

    fun receiveInvitation(invitation: ContactInvitation) {
        _incomingInvitation.value = invitation
    }
}
