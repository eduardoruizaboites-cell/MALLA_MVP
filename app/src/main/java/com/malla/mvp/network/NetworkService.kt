package com.malla.mvp.network
import com.malla.mvp.data.entity.MeshMessage

import android.util.Log
import com.malla.mvp.App
import com.malla.mvp.core.engine.LogBuffer
import com.malla.mvp.core.engine.DiagnosticsLogger
import com.malla.mvp.crypto.CryptoEngine
import com.malla.mvp.crypto.ChatCryptoManager
import com.malla.mvp.core.crypto.x3dh.PrekeyBundle
import android.util.Base64
import com.malla.mvp.events.MallaEventBus
import com.malla.mvp.identity.IdentityManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.*
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.net.Socket
import java.net.NetworkInterface
import java.security.PublicKey
import javax.crypto.SecretKey

object NetworkService {
    private const val TAG = "NetworkService"
    const val DEFAULT_PORT = 8888

    // Flujos internos (opcional, para compatibilidad)
    private val _messages = MutableSharedFlow<MeshMessage>(replay = 10)
    val messages: SharedFlow<MeshMessage> = _messages.asSharedFlow()

    private val _connectedClientsCount = MutableStateFlow(0)
    val connectedClientsCount: StateFlow<Int> = _connectedClientsCount.asStateFlow()

    private var isServerRunning = false
    private val serverJob = Job()
    private val serverScope = CoroutineScope(Dispatchers.IO + serverJob)

    // Mapa de clientes: contactId -> ClientHandler
    private val clients = mutableMapOf<String, ClientHandler>()
    private val clientsBySocket = mutableMapOf<Socket, ClientHandler>()
    val connectedPeers = ConcurrentHashMap<String, String>()  // contactId -> displayName
    private val pendingMessages = mutableMapOf<String, MutableList<MeshMessage>>()

    // Clave efímera local para ECDH (se regenera en cada arranque)
    private val localKeyPair = CryptoEngine.generateKeyPair()
    private val localPublicKeyBase64 = CryptoEngine.publicKeyToBase64(localKeyPair.public)

    // Datos de identidad local (se obtienen al iniciar)
    private fun getLocalUserId(): String = IdentityManager.getIdentityId()
    private fun getLocalDisplayName(): String = IdentityManager.getUserName(App.context)

    fun startServer() {
        if (isServerRunning) return
        isServerRunning = true
        serverScope.launch {
            try {
                val serverSocket = ServerSocket(DEFAULT_PORT)
                Log.d(TAG, "[NS:TCP] Servidor iniciado en puerto $DEFAULT_PORT")
                while (isActive) {
                    val clientSocket = serverSocket.accept()
                    val handler = ClientHandler(
                        socket = clientSocket,
                        expectedContactId = null,
                        expectedPublicKeyBase64 = null,
                        localUserId = getLocalUserId(),
                        localDisplayName = getLocalDisplayName()
                    )
                    handler.start()
                    Log.d(TAG, "[NS:TCP] Nueva conexión entrante")
                }
            } catch (e: Exception) {
                Log.e(TAG, "[NS:ERR] Error en servidor: ${e.message}", e)
                isServerRunning = false
            }
        }
    }

    fun isContactConnected(contactId: String): Boolean {
        return clients.containsKey(contactId)
    }

    fun stopServer() {
        Log.d(TAG, "[NS:TCP] Deteniendo servidor (${clients.size} clientes)")
        serverJob.cancel()
        clients.values.forEach { it.disconnect() }
        clients.clear()
        clientsBySocket.clear()
        _connectedClientsCount.value = 0
    }

    fun connectToPeer(address: String, expectedContactId: String? = null, expectedPublicKeyBase64: String? = null) {
        Log.d(TAG, "[NS:TCP] Intentando conectar a $address:$DEFAULT_PORT")
        DiagnosticsLogger.log("NS", "Intentando conectar a $address:$DEFAULT_PORT")
        serverScope.launch {
            try {
                val socket = Socket(address, DEFAULT_PORT)
                val handler = ClientHandler(
                    socket = socket,
                    expectedContactId = expectedContactId,
                    expectedPublicKeyBase64 = expectedPublicKeyBase64,
                    localUserId = getLocalUserId(),
                    localDisplayName = getLocalDisplayName()
                )
                handler.start()
                Log.d(TAG, "[NS:TCP] Conectado a $address")
                DiagnosticsLogger.log("NS", "Conectado a $address")
            } catch (e: Exception) {
                Log.e(TAG, "[NS:ERR] Error conectando a $address: ${e.message}", e)
                DiagnosticsLogger.log("NS", "Error conectando a $address: ${e.message}")
            }
        }
    }

    suspend fun sendMessageToContact(contactId: String?, message: MeshMessage) {
        if (contactId == null) {
            // Broadcast
            clients.values.forEach { it.send(message) }
        } else {
            val handler = clients[contactId]
            if (handler != null) {
                handler.send(message)
            } else {
                // Encolar mensaje pendiente
                val queue = pendingMessages.getOrPut(contactId) { mutableListOf() }
                queue.add(message)
                Log.w(TAG, "[NS:MSG] Contacto $contactId no conectado. Mensaje encolado (${queue.size} pendientes)")
            }
        }
    }

    // Llamar al registrar un nuevo cliente para enviar pendientes
    private fun flushPendingMessages(contactId: String, handler: ClientHandler) {
        val queue = pendingMessages.remove(contactId) ?: return
        for (msg in queue) {
            serverScope.launch { handler.send(msg) }
        }
        Log.d(TAG, "[NS:MSG] Enviados ${queue.size} mensajes pendientes a $contactId")
    }

    // Compatibilidad con llamadas anteriores (se puede eliminar después)
    suspend fun sendMessage(message: MeshMessage) {
        sendMessageToContact(null, message)
    }

    fun getLocalIpAddress(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (!address.isLoopbackAddress && address.hostAddress?.contains(":") == false) {
                        return address.hostAddress ?: "Desconocida"
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "[NS:ERR] Error obteniendo IP", e)
        }
        return "Desconocida"
    }

    class ClientHandler(
        private val socket: Socket,
        private val expectedContactId: String?,
        private val expectedPublicKeyBase64: String?,
        private val localUserId: String,
        private val localDisplayName: String
    ) {
        private var input: DataInputStream? = null
        private var output: DataOutputStream? = null
        private var secretKey: SecretKey? = null
        private var running = false
        var contactId: String? = null
        var displayName: String? = null
        var publicKeyBase64: String? = null
        var peerBundle: PrekeyBundle? = null

        fun start() {
            running = true
            val handler = this  // Capturar instancia para usar dentro de la corrutina
            serverScope.launch {
                try {
                    DiagnosticsLogger.log(TAG, "[HS:1] Iniciando handshake con socket=${socket.remoteSocketAddress}")
                    input = DataInputStream(socket.getInputStream())
                    output = DataOutputStream(socket.getOutputStream())

                    // 1. Enviar nuestra clave pública y datos de identidad
                    val bundleB64 = ChatCryptoManager.getLocalPrekeyBundle(App.context)?.serialize()?.let { Base64.encodeToString(it, Base64.NO_WRAP) } ?: ""
                    val identityPayload = "$localPublicKeyBase64|$localUserId|$localDisplayName|$bundleB64"
                    output?.writeUTF(identityPayload)
                    output?.flush()
                    DiagnosticsLogger.log(TAG, "[HS:2] Enviado identity (${identityPayload.length} chars, userId=$localUserId)")

                    // 2. Recibir datos del peer
                    DiagnosticsLogger.log(TAG, "[HS:3] Esperando readUTF del peer...")
                    val peerPayload = input?.readUTF() ?: throw Exception("No se recibió identidad")
                    DiagnosticsLogger.log(TAG, "[HS:4] Recibido del peer: ${peerPayload.take(80)}...")
                    val parts = peerPayload.split("|")
                    if (parts.size < 3) throw Exception("Payload de identidad incompleto")
                    val peerPubKeyBase64 = parts[0]
                    val peerUserId = parts[1]
                    val peerDisplayName = parts[2]
                    val peerBundleB64 = parts.getOrElse(3) { "" }
                    if (peerBundleB64.isNotBlank()) {
                        try {
                            val bundleBytes = Base64.decode(peerBundleB64, Base64.NO_WRAP)
                            handler.peerBundle = PrekeyBundle.deserialize(bundleBytes)
                        } catch (e: Exception) {
                            DiagnosticsLogger.log(TAG, "[HS:ERR] Error parseando PrekeyBundle del peer: ${e.message}")
                        }
                    }
                    DiagnosticsLogger.log(TAG, "[HS:5] Peer identificado: userId=$peerUserId, displayName=$peerDisplayName")

                    // 3. Verificar clave pública si se esperaba una concreta
                    if (expectedPublicKeyBase64 != null && peerPubKeyBase64 != expectedPublicKeyBase64) {
                        DiagnosticsLogger.log(TAG, "[HS:FAIL] Clave pública no coincide para $peerUserId")
                        socket.close()
                        return@launch
                    }

                    // 4. Verificar contactId esperado (si se especificó)
                    if (expectedContactId != null && peerUserId != expectedContactId) {
                        DiagnosticsLogger.log(TAG, "[HS:FAIL] UserId no coincide: esperado=$expectedContactId, recibido=$peerUserId")
                        socket.close()
                        return@launch
                    }

                    // Iter 52: guard defensivo — no aceptar conexión con uno mismo.
                    // El bug de auto-conexión del hotspot hacía que el device se
                    // conectara a su propia IP y creara un ClientHandler espejo.
                    if (peerUserId == localUserId) {
                        DiagnosticsLogger.log(TAG, "[HS:SELF] Conexión consigo mismo detectada — cerrando")
                        try { socket.close() } catch (_: Exception) {}
                        return@launch
                    }

                    // 5. Derivar secreto compartido
                    DiagnosticsLogger.log(TAG, "[HS:6] Derivando secreto compartido...")
                    val peerPublicKey = CryptoEngine.base64ToPublicKey(peerPubKeyBase64)
                    secretKey = CryptoEngine.deriveSharedSecret(localKeyPair.private, peerPublicKey)
                    DiagnosticsLogger.log(TAG, "[HS:7] Secreto derivado correctamente")

                    // 6. Guardar datos del peer
                    handler.contactId = peerUserId
                    handler.displayName = peerDisplayName
                    handler.publicKeyBase64 = peerPubKeyBase64

                    // 7. Registrar cliente en el mapa global.
                    // Si ya existe un handler para este peer (conexión duplicada),
                    // cerrarlo ordenadamente ANTES de registrar el nuevo. Evita que el
                    // disconnect() del viejo elimine al nuevo del mapa.
                    val previous = clients[peerUserId]
                    if (previous != null && previous !== handler) {
                        // Iter 52b: si ya hay una conexión activa a este peer,
                        // preferir la entrante (server-side) y cerrar la saliente
                        // para evitar doble camino TCP y eco de mensajes.
                        // La entrante es la que el peer abrió hacia nosotros, es más estable.
                        val isIncoming = expectedContactId == null  // server-side = esperado null
                        val prevIsIncoming = previous.contactId != null && expectedContactId == null
                        DiagnosticsLogger.log(TAG, "[HS:DUP] Cerrando handler previo para $peerUserId (isIncoming=$isIncoming)")
                        previous.disconnect()
                    }
                    clients[peerUserId] = handler
                    connectedPeers[peerUserId] = peerDisplayName
                    clientsBySocket[socket] = handler
                    flushPendingMessages(peerUserId, handler)
                    _connectedClientsCount.value = clients.size

                    Log.d(TAG, "[NS:HS] Handshake completado con $peerUserId ($peerDisplayName)")
                    LogBuffer.add("NS", "Handshake ECDH OK: $peerUserId")
                    DiagnosticsLogger.log(TAG, "[HS:OK] Handshake completo. clients.size=${clients.size}, keys=${clients.keys}")

                    // 8. Escuchar mensajes entrantes
                    listenForMessages()
                } catch (e: Exception) {
                    Log.e(TAG, "[NS:ERR] Handshake fallido: ${e.message}", e)
                    DiagnosticsLogger.log(TAG, "[HS:FAIL] Handshake falló: ${e.message} | ${e.javaClass.simpleName}")
                    disconnect()
                }
            }
        }

        private suspend fun listenForMessages() {
            try {
                while (running) {
                    val length = input?.readInt() ?: break
                    val encrypted = ByteArray(length)
                    input?.readFully(encrypted)
                    val decrypted = try {
                        CryptoEngine.decrypt(encrypted, secretKey!!)
                    } catch (e: Exception) {
                        ""
                    }
                    val parts = decrypted.split("|", limit = 6)
                    val type = parts.getOrElse(0) { "chat" }
                    val msgId = parts.getOrElse(1) { "" }.ifBlank { null }
                    val quoteId = parts.getOrElse(2) { "" }.ifBlank { null }
                    val quoteContent = parts.getOrElse(3) { "" }.ifBlank { null }
                    val cryptoType = parts.getOrElse(4) { "chat" }
                    val encryptedContent = parts.getOrElse(5) { "" }
                    val text = if (encryptedContent.isNotEmpty()) {
                        val context = App.context
                        val dec = if (context != null && contactId != null) {
                            ChatCryptoManager.decrypt(context, contactId!!, cryptoType, encryptedContent)
                        } else null
                        dec ?: encryptedContent
                    } else {
                        decrypted
                    }
                    val message = MeshMessage(
                        content = text,
                        senderId = contactId ?: "unknown",
                        type = type,
                        messageId = msgId,
                        quotedMessageId = quoteId,
                        quotedMessageContent = quoteContent
                    )
                    Log.d(TAG, "[NS:MSG] Mensaje recibido de $contactId (tipo=$type, ${encrypted.size} bytes)")
                    LogBuffer.add("NS", "Mensaje recibido: tipo=${type} de $contactId")
                    // Emitir al bus global para que el ViewModel lo procese
                    // También al flujo local para compatibilidad
                    _messages.emit(message)
                }
            } catch (e: java.io.EOFException) {
                DiagnosticsLogger.log(TAG, "[HS:EOF] Peer $contactId cerró la conexión (EOF)")
            } catch (e: Exception) {
                DiagnosticsLogger.log(TAG, "[HS:ERR] Error recibiendo mensaje de $contactId: ${e.message}")
                Log.e(TAG, "[NS:ERR] Error recibiendo mensaje de $contactId: ${e.message}", e)
            } finally {
                disconnect()
            }
        }

        suspend fun send(message: MeshMessage) {
            try {
                val context = App.context
                val cryptoResult = if (context != null && contactId != null) {
                    ChatCryptoManager.encrypt(context, contactId!!, message.content, peerBundle)
                } else null

                val wire: String
                val encrypted: ByteArray
                if (cryptoResult != null) {
                    val (cryptoType, encryptedContent) = cryptoResult
                    wire = "${message.type}|${message.messageId ?: ""}|${message.quotedMessageId ?: ""}|${message.quotedMessageContent ?: ""}|$cryptoType|$encryptedContent"
                    encrypted = CryptoEngine.encrypt(wire, secretKey!!)
                } else {
                    val oldWire = "${message.type}|${message.messageId ?: ""}|${message.quotedMessageId ?: ""}|${message.quotedMessageContent ?: ""}|${message.content}"
                    encrypted = CryptoEngine.encrypt(oldWire, secretKey!!)
                }

                output?.writeInt(encrypted.size)
                output?.write(encrypted)
                output?.flush()
                Log.d(TAG, "[NS:MSG] Mensaje enviado a $contactId (${encrypted.size} bytes)")
            } catch (e: Exception) {
                Log.e(TAG, "[NS:ERR] Error enviando mensaje a $contactId: ${e.message}", e)
            }
        }

        fun disconnect() {
            running = false
            try { socket.close() } catch (_: Exception) {}
            val id = contactId
            if (id != null) {
                // Solo eliminar del mapa si ESTE handler es el actualmente registrado.
                // Evita que un handler previo (reemplazado por una segunda conexión
                // del mismo peer) elimine al handler activo y deje clients vacío.
                if (clients[id] === this) {
                    clients.remove(id)
                    connectedPeers.remove(id)
                }
                clientsBySocket.remove(socket)
            }
            _connectedClientsCount.value = clients.size
            Log.d(TAG, "[NS:TCP] Cliente desconectado: ${id ?: "desconocido"} (total: ${clients.size})")
            DiagnosticsLogger.log(TAG, "[HS:DISCONNECT] Handler cerrado para ${id ?: "desconocido"}")
        }
    }
}


