package com.malla.mvp.viewmodel

import android.app.Application
import java.io.ByteArrayOutputStream
import android.net.Uri
import android.util.Base64
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.malla.mvp.App
import com.malla.mvp.data.AppDatabase
import com.malla.mvp.data.entity.MessageEntity
import com.malla.mvp.service.MessageRetryScheduler
import com.malla.mvp.data.entity.ConversationEntity
import com.malla.mvp.identity.IdentityManager
import com.malla.mvp.crypto.CryptoEngine
import com.malla.mvp.crypto.SessionCipher
import com.malla.mvp.core.data.MessageMapper
import com.malla.mvp.core.data.MessageData
import com.malla.mvp.events.MallaEventBus
import com.malla.mvp.data.entity.PollEntity
import com.malla.mvp.data.entity.PollOptionEntity
import com.malla.mvp.data.entity.MeshMessage
import com.malla.mvp.network.NetworkService
import com.malla.mvp.network.TransportManager
import com.malla.mvp.network.BleTransport
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID
import javax.crypto.SecretKey

class MeshChatViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)

    private val _conversationId = MutableStateFlow<String?>(null)
    val conversationId: StateFlow<String?> = _conversationId.asStateFlow()

    private val _messages = MutableStateFlow<List<MessageData>>(emptyList())
    val messages: StateFlow<List<MessageData>> = _messages.asStateFlow()

    private var messageJob: Job? = null
    private var lastMessageTimestamp = 0L
    private var sessionKey: SecretKey? = null
    private var encryptionEnabled = false

    private val _polls = MutableStateFlow<List<PollEntity>>(emptyList())
    val polls: StateFlow<List<PollEntity>> = _polls.asStateFlow()

    private val _optionsMap = MutableStateFlow<Map<String, List<PollOptionEntity>>>(emptyMap())
    val optionsMap: StateFlow<Map<String, List<PollOptionEntity>>> = _optionsMap.asStateFlow()

    private val _pinnedMessage = MutableStateFlow<MessageData?>(null)
    val pinnedMessage: StateFlow<MessageData?> = _pinnedMessage.asStateFlow()

    private val _remoteTyping = MutableStateFlow(false)
    val remoteTyping: StateFlow<Boolean> = _remoteTyping.asStateFlow()

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    init {
        // Iter 73 (1b): asegurar que el worker periódico de retry está registrado.
        MessageRetryScheduler.ensurePeriodicScheduled(application.applicationContext)

        // Observar mensajes entrantes del bus global
        viewModelScope.launch {
            MallaEventBus.messageReceived.collect { msg ->
                // Iter 52b: filtro correcto por userId propio (el filtro anterior
                // comparaba contra "self" literal, nunca matcheaba, y dejaba pasar
                // los propios mensajes rebotados como eco TCP).
                val myId = IdentityManager.getIdentityId()
                if (msg.senderId != "self" && msg.senderId != myId) {
                    handleIncomingMessage(msg)
                }
            }
        }
        // Observar estado de escribiendo remoto
        // Fix iter 61: auto-expiry a 5s si no llega el typing=0 (por pérdida de paquete,
        // desconexión, o demora del BLE). Sin esto el bubble queda pegado varios segundos.
        viewModelScope.launch {
            MallaEventBus.typingReceived.collect { (sender, isTyping) ->
                if (sender != "self" && sender == _conversationId.value) {
                    remoteTypingExpiryJob?.cancel()
                    _remoteTyping.value = isTyping
                    if (isTyping) {
                        remoteTypingExpiryJob = viewModelScope.launch {
                            kotlinx.coroutines.delay(5_000L)
                            _remoteTyping.value = false
                        }
                    }
                }
            }
        }
    }

    fun loadConversation(convId: String) {
        val isSameConv = _conversationId.value == convId
        _conversationId.value = convId
        if (!isSameConv) {
            _messages.value = emptyList()
            loadPolls(convId)
            initEncryption(convId)
            // Notificar al peer que abrimos la conversación → enviará ACK=2 (read)
            MallaEventBus.conversationOpened.tryEmit(convId)
        }
        refreshMessages(convId)  // SIEMPRE, incluso isSameConv
    }

    private fun initEncryption(convId: String) {
        viewModelScope.launch {
            if (encryptionEnabled || convId == "self_chat") return@launch
            try {
                val database = db ?: return@launch
                val contactDao = database.contactDao()
                val contact = contactDao.getById(convId)
                if (contact != null) {
                    val remotePubKey = CryptoEngine.base64ToPublicKey(contact.publicKey)
                    val localPrivKey = IdentityManager.getPrivateKey()
                    sessionKey = SessionCipher.deriveSessionKey(localPrivKey, remotePubKey)
                    encryptionEnabled = true
                }
            } catch (e: Exception) {
                // No se pudo obtener clave pública
            }
        }
    }

    private fun refreshMessages(convId: String) {
        viewModelScope.launch {
            messageJob?.cancelAndJoin()
            messageJob = launch {
                try {
                    val database = db ?: return@launch
                    database.messageDao().deleteExpiredMessages(convId, System.currentTimeMillis())
                    val msgs = database.messageDao().getMessagesForConversationOnce(convId)
                    // Iter 53: filtro REAL por type (no heurística). Solo chat/sms son
                    // mensajes de usuario. El resto (ack, read_all, typing, invitation,
                    // accept, zumbido, poll_*, reaction, edit, delete_for_all) se excluye.
                    val filtered = msgs.filter { m ->
                        m.conversationId == convId &&
                            (m.type == "chat" || m.type == "sms" ||
                             m.type == "system_security" || m.type == "system_session_reset") &&
                            !isGarbageMessage(m.content) // Fix iter 58: filtro defensivo contra DB sucia
                    }
                    _messages.value = filtered.map { msg ->
                        var result = msg
                        val contentProcessed: String = if (msg.encrypted && sessionKey != null) {
                            try {
                                SessionCipher.decrypt(msg.content, sessionKey!!)
                            } catch (e: Exception) {
                                com.malla.mvp.core.engine.LogBuffer.add("MeshChatVM", "[SEC] ERROR descifrando msg ${msg.id.take(8)}: ${e.message}")
                                msg.content
                            }
                        } else msg.content
                        // Fase 2k: detectar prefijo de media
                        if (contentProcessed.startsWith("__IMG__:") || contentProcessed.startsWith("__AUD__:")) {
                            val parts = contentProcessed.split(":", limit = 3)
                            val mimeType = parts.getOrNull(1) ?: ""
                            val b64 = parts.getOrNull(2) ?: ""
                            if (mimeType.isNotEmpty() && b64.isNotEmpty()) {
                                if (msg.mediaUri == null) {
                                    try {
                                        val ext = if (mimeType.startsWith("audio/")) ".m4a" else ".jpg"
                                        val file = java.io.File(getApplication<Application>().cacheDir, "malla_media_${msg.id}$ext")
                                        file.writeBytes(Base64.decode(b64, Base64.NO_WRAP))
                                        db?.messageDao()?.updateMediaUri(msg.id, file.absolutePath, mimeType)
                                        result = msg.copy(mediaUri = file.absolutePath, mimeType = mimeType)
                                        com.malla.mvp.core.engine.LogBuffer.add("MeshChatVM", "[SEC] Media guardada: ${file.name} (${mimeType})")
                                    } catch (e: Exception) {
                                        com.malla.mvp.core.engine.LogBuffer.add("MeshChatVM", "[SEC] Error guardando media: ${e.message}")
                                        result = msg.copy(mimeType = mimeType)
                                    }
                                } else {
                                    result = msg.copy(mimeType = mimeType)
                                }
                            } else {
                                result = msg.copy(content = contentProcessed)
                            }
                        } else {
                            if (msg.encrypted && sessionKey != null) {
                                com.malla.mvp.core.engine.LogBuffer.add("MeshChatVM", "[SEC] Descifrado OK para msg ${msg.id.take(8)}")
                            }
                            result = msg.copy(content = contentProcessed)
                        }
                        result
                    }.map { MessageMapper.toMessageData(it) }
                    _pinnedMessage.value = _messages.value.firstOrNull { it.isPinned }
                    if (filtered.isNotEmpty()) {
                        lastMessageTimestamp = filtered.maxOf { it.timestamp }
                    }
                } catch (e: Exception) {
                    Log.e("MeshChatVM", "Error cargando mensajes", e)
                }
            }
        }
    }

    /**
     * Fix iter 58: defensa contra mensajes basura que puedan existir en Room
     * por migraciones v16→v17 (todos quedaron como type="chat") o inserts
     * previos sin filtro. No toca la DB, solo filtra la vista.
     */
    private fun isGarbageMessage(content: String): Boolean {
        val t = content.trim()
        if (t.isEmpty()) return true
        if (t == "1" || t == "0" || t == "2") return true
        if (t == "read_all") return true
        if (t.startsWith("{")) return true  // JSON de invitación/accept
        if (t.startsWith("ACCEPT|")) return true
        if (t.startsWith("typing|")) return true
        if (t.length > 150 && (t.startsWith("MFkw") || t.startsWith("MII"))) return true  // clave pública
        return false
    }

    suspend fun getPollData(pollId: String): Pair<PollEntity?, List<PollOptionEntity>> {
        val poll = db?.pollDao()?.getPollById(pollId)
        val options = if (poll != null) db?.pollDao()?.getOptionsForPollOnce(pollId) ?: emptyList() else emptyList()
        return poll to options
    }

    fun getOptionsForPoll(pollId: String): kotlinx.coroutines.flow.Flow<List<PollOptionEntity>> {
        return db?.pollDao()?.getOptionsForPoll(pollId) ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }

    private fun loadPolls(convId: String) {
        viewModelScope.launch {
            db?.pollDao()?.getPollsForGroup(convId)?.collect { pollList ->
                _polls.value = pollList
                pollList.forEach { poll ->
                    db.pollDao().getOptionsForPoll(poll.id).collect { options ->
                        _optionsMap.value = _optionsMap.value + (poll.id to options)
                    }
                }
            }
        }
    }

    private suspend fun handleIncomingMessage(msg: MeshMessage) {
        // Fix 1c: Si es un ACK, el senderId es nuestro propio ID. Refrescamos la conversación actual.
        if (msg.type == "ack") {
            _conversationId.value?.let { refreshMessages(it) }
            return
        }
        val convId = msg.senderId
        if (convId == _conversationId.value) {
            refreshMessages(convId)
        }
    }

    fun updateInputText(text: String) {
        _inputText.value = text
    }

    fun startRecording() { _isRecording.value = true }
    fun stopRecording() { _isRecording.value = false }

    fun isMessageNew(timestamp: Long): Boolean {
        return timestamp > lastMessageTimestamp
    }


    private var typingStartJob: Job? = null
    private var typingStopJob: Job? = null
    private var lastSentTyping: Boolean = false
    private var remoteTypingExpiryJob: Job? = null  // Fix iter 61: auto-expiry del typing remoto

    fun sendTyping(isTyping: Boolean) {
        val convId = _conversationId.value ?: return
        if (convId == "self_chat") return

        if (isTyping) {
            // Resetear auto-stop: usuario sigue activo
            typingStopJob?.cancel()
            // Si ya avisamos "escribiendo", no reenviar — solo reprogramar el stop
            if (lastSentTyping) {
                scheduleTypingStop(convId)
                return
            }
            // Primer keystroke: debounce corto y avisar una sola vez
            typingStartJob?.cancel()
            typingStartJob = viewModelScope.launch {
                delay(300L)
                TransportManager.sendTyping(convId, true)
                lastSentTyping = true
                scheduleTypingStop(convId)
            }
        } else {
            // "Dejó de escribir" explícito: enviar inmediato
            typingStartJob?.cancel()
            typingStopJob?.cancel()
            if (lastSentTyping) {
                viewModelScope.launch {
                    TransportManager.sendTyping(convId, false)
                    lastSentTyping = false
                }
            }
        }
    }

    private fun scheduleTypingStop(convId: String) {
        typingStopJob?.cancel()
        typingStopJob = viewModelScope.launch {
            delay(4000L)
            if (lastSentTyping) {
                TransportManager.sendTyping(convId, false)
                lastSentTyping = false
            }
        }
    }

    fun sendZumbido() {
        val convId = _conversationId.value ?: return
        val myUserId = IdentityManager.getIdentityId()
        viewModelScope.launch {
            MallaEventBus.zumbidoReceived.tryEmit(
                MeshMessage(content = "📳 Zumbido", senderId = myUserId, type = "zumbido")
            )
            if (convId != "self_chat") {
                TransportManager.send(convId, MeshMessage(content = "📳 Zumbido", senderId = myUserId, type = "zumbido"))
            }
        }
    }

    fun sendMessage(
        text: String,
        quotedMessageId: String? = null,
        quotedMessageContent: String? = null,
        expireAt: Long? = null,
        viewOnce: Boolean = false,
        mediaUri: String? = null
    ) {
        val convId = _conversationId.value ?: return
        viewModelScope.launch {
            // Fase 2k: detectar media y comprimir a Base64
            var base64Image: String? = null
            var mediaType: String? = null
            if (mediaUri != null) {
                try {
                    val resolver = getApplication<Application>().contentResolver
                    val inputStream = resolver.openInputStream(Uri.parse(mediaUri)) ?: return@launch
                    // Fase 2p: deteccion de audio robusta.
                    // 1) resolver.getType() detecta MIME real (content:// SAF sin extension).
                    // 2) contains("voice_") matchea archivos de VoiceRecorder que no terminan
                    //    en .m4a/.3gp (bug reportado: Cubot enviaba audio como imagen porque
                    //    el sender no detectaba isAudio; el receptor si tenia voice_ en su
                    //    heuristica de render, pero el sender nunca marcaba __AUD__).
                    val uri = Uri.parse(mediaUri)
                    val mimeFromResolver = try { resolver.getType(uri) } catch (_: Exception) { null }
                    val isAudio = mimeFromResolver?.startsWith("audio/") == true ||
                        mediaUri.contains("audio", ignoreCase = true) ||
                        mediaUri.contains("voice_", ignoreCase = true) ||
                        mediaUri.endsWith(".m4a", ignoreCase = true) ||
                        mediaUri.endsWith(".3gp", ignoreCase = true) ||
                        mediaUri.endsWith(".aac", ignoreCase = true) ||
                        mediaUri.endsWith(".ogg", ignoreCase = true)
                    if (isAudio) {
                        val bytes = inputStream.readBytes()
                        inputStream.close()
                        if (bytes.size > 500_000) {
                            Log.w("MeshChatVM", "Audio demasiado grande (${bytes.size}B), abortando")
                            return@launch
                        }
                        base64Image = Base64.encodeToString(bytes, Base64.NO_WRAP)
                        mediaType = "audio/mp4"
                    } else {
                        val bitmap = BitmapFactory.decodeStream(inputStream)
                        inputStream.close()
                        if (bitmap != null) {
                            // Fase 2p: leer EXIF orientation y rotar antes de comprimir.
                            // Bug: imagenes de camara acostadas en receptor porque createScaledBitmap
                            // descarta el tag EXIF_ORIENTATION. Se lee el EXIF del URI original
                            // y se aplica rotacion al bitmap en memoria antes del scale+compress.
                            var rotated = bitmap
                            try {
                                resolver.openInputStream(uri)?.use { exifStream ->
                                    val exif = androidx.exifinterface.media.ExifInterface(exifStream)
                                    val orientation = exif.getAttributeInt(
                                        androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION,
                                        androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
                                    )
                                    val degrees = when (orientation) {
                                        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                                        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                                        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                                        else -> 0f
                                    }
                                    if (degrees != 0f) {
                                        val matrix = android.graphics.Matrix()
                                        matrix.postRotate(degrees)
                                        rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                                    }
                                }
                            } catch (_: Exception) {}
                            val scaled = Bitmap.createScaledBitmap(rotated, 320, 320, false)
                            val baos = java.io.ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, 70, baos)
                            base64Image = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                            mediaType = "image/jpeg"
                        }
                    }
                } catch (e: Exception) {
                    Log.e("MeshChatVM", "Error convirtiendo media a Base64", e)
                }
            }
            // Fase 2k: SIEMPRE cifrar. Prefijo __IMG__ / __AUD__ dentro del plaintext
            // para que el receptor sepa el tipo al descifrar.
            val payloadToEncrypt = if (base64Image != null && mediaType != null) {
                val prefix = if (mediaType.startsWith("image/")) "__IMG__" else "__AUD__"
                "$prefix:$mediaType:$base64Image"
            } else {
                text.ifBlank { "📷 Imagen" }
            }
            val finalContent = if (encryptionEnabled && sessionKey != null) {
                try {
                    val encrypted = SessionCipher.encrypt(payloadToEncrypt, sessionKey!!)
                    com.malla.mvp.core.engine.LogBuffer.add("MeshChatVM", "[SEC] Cifrado OK (${mediaType ?: "text"}). Ciphertext: ${encrypted.take(10)}...")
                    encrypted
                } catch (e: Exception) {
                    com.malla.mvp.core.engine.LogBuffer.add("MeshChatVM", "[SEC] ERROR cifrando: ${e.message}")
                    payloadToEncrypt
                }
            } else {
                com.malla.mvp.core.engine.LogBuffer.add("MeshChatVM", "[SEC] WARN: SIN cifrar (encryptionEnabled=$encryptionEnabled)")
                payloadToEncrypt
            }
            val contentToSend = finalContent

            val msg = MessageEntity(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                content = contentToSend,
                isOwn = true,
                expireAt = expireAt,
                mediaUri = mediaUri,
                viewOnce = viewOnce,
                quotedMessageId = quotedMessageId,
                quotedMessageContent = quotedMessageContent,
                encrypted = encryptionEnabled && sessionKey != null,
                mimeType = mediaType
            )
            db?.messageDao()?.insertMessage(msg)
            if (convId != "self_chat") {
                // Enviar dirigido al contactId correcto (convId)
                try {
                    val meshMsg = MeshMessage(
                        content = contentToSend,
                        senderId = IdentityManager.getIdentityId(),
                        timestamp = System.currentTimeMillis(),
                        type = "chat",
                        messageId = msg.id,
                        quotedMessageId = quotedMessageId,
                        quotedMessageContent = quotedMessageContent,
                        expireAt = expireAt,
                        viewOnce = viewOnce
                    )
                    val delivered = TransportManager.send(convId, meshMsg)
                    if (delivered) {
                        db?.messageDao()?.updateStatus(msg.id, MessageEntity.STATUS_SENT)
                    } else {
                        // Iter 73 (1b): encolar reintento persistente (WorkManager).
                        // El worker subirá el status a SENT cuando logre entregar,
                        // o a FAILED si agota MAX_RETRIES.
                        MessageRetryScheduler.ensurePeriodicScheduled(getApplication())
                        MessageRetryScheduler.scheduleImmediate(getApplication())
                    }
                } catch (e: Exception) {
                    // Fallback: si TransportManager.send lanza, también encolamos.
                    MessageRetryScheduler.ensurePeriodicScheduled(getApplication())
                    MessageRetryScheduler.scheduleImmediate(getApplication())
                }
            } else {
                db?.messageDao()?.updateStatus(msg.id, MessageEntity.STATUS_DELIVERED)  // self_chat: leído por definición
            }
            _inputText.value = ""
            refreshMessages(convId)
        }
    }

    fun votePoll(optionId: String, pollId: String) {
        val convId = _conversationId.value ?: return
        viewModelScope.launch {
            db?.pollDao()?.incrementVoteCount(optionId, 1)
            val currentOptions = _optionsMap.value[pollId] ?: return@launch
            val updated = currentOptions.map { opt ->
                if (opt.id == optionId) opt.copy(voteCount = opt.voteCount + 1) else opt
            }
            _optionsMap.value = _optionsMap.value + (pollId to updated)

            if (convId != "self_chat") {
                val json = org.json.JSONObject().apply {
                    put("pollId", pollId)
                    put("optionId", optionId)
                }.toString()
                TransportManager.send(
                    convId,
                    MeshMessage(content = json, senderId = IdentityManager.getIdentityId(), type = "poll_vote")
                )
            }
        }
    }

    fun createPoll(question: String, options: List<String>) {
        val convId = _conversationId.value ?: return
        viewModelScope.launch {
            val pollId = UUID.randomUUID().toString()
            db?.pollDao()?.insertPoll(PollEntity(id = pollId, groupId = convId, question = question, creatorId = "self"))
            options.forEach { text ->
                if (text.isNotBlank()) {
                    db?.pollDao()?.insertOption(PollOptionEntity(id = UUID.randomUUID().toString(), pollId = pollId, text = text))
                }
            }

            // Insertar mensaje local para que la encuesta aparezca en el historial
            val localMsg = MessageEntity(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                content = "📊 $question",
                timestamp = System.currentTimeMillis(),
                isOwn = true,
                status = 0,
                pollId = pollId
            )
            db?.messageDao()?.insertMessage(localMsg)
            refreshMessages(convId)
            loadPolls(convId)

            if (convId != "self_chat") {
                val json = org.json.JSONObject().apply {
                    put("pollId", pollId)
                    put("question", question)
                    put("options", org.json.JSONArray(options.filter { it.isNotBlank() }))
                }.toString()
                TransportManager.send(
                    convId,
                    MeshMessage(content = json, senderId = IdentityManager.getIdentityId(), type = "poll_create")
                )
            }
        }
    }

    fun editMessage(messageId: String, newContent: String) {
        viewModelScope.launch {
            db?.messageDao()?.updateContent(messageId, newContent)
            val convId = _conversationId.value ?: return@launch
            if (convId != "self_chat") {
                TransportManager.send(convId, MeshMessage(
                    content = newContent,
                    senderId = IdentityManager.getIdentityId(),
                    type = "edit",
                    quotedMessageId = messageId,
                    quotedMessageContent = null
                ))
            }
            refreshMessages(convId)
        }
    }

    fun deleteForAll(messageId: String) {
        viewModelScope.launch {
            db?.messageDao()?.markAsDeleted(messageId)
            val convId = _conversationId.value ?: return@launch
            if (convId != "self_chat") {
                TransportManager.send(convId, MeshMessage(
                    content = "",
                    senderId = IdentityManager.getIdentityId(),
                    type = "delete_for_all",
                    quotedMessageId = messageId,
                    quotedMessageContent = null
                ))
            }
            refreshMessages(convId)
        }
    }

    fun addReaction(messageId: String, emoji: String) {
        val convId = _conversationId.value ?: return
        viewModelScope.launch {
            db?.messageDao()?.updateReaction(messageId, emoji)
            refreshMessages(convId)
            if (convId != "self_chat") {
                TransportManager.send(convId, MeshMessage(
                    content = emoji,
                    senderId = IdentityManager.getIdentityId(),
                    type = "reaction",
                    quotedMessageId = messageId
                ))
            }
        }
    }

    fun removeReaction(messageId: String) {
        val convId = _conversationId.value ?: return
        viewModelScope.launch {
            db?.messageDao()?.updateReaction(messageId, null)
            refreshMessages(convId)
            if (convId != "self_chat") {
                TransportManager.send(convId, MeshMessage(
                    content = "",
                    senderId = IdentityManager.getIdentityId(),
                    type = "reaction",
                    quotedMessageId = messageId
                ))
            }
        }
    }

    fun togglePinMessage(messageId: String, pinned: Boolean) {
        val convId = _conversationId.value ?: return
        viewModelScope.launch {
            db?.messageDao()?.setPinned(messageId, pinned)
            refreshMessages(convId)
        }
    }

    suspend fun getConversationsOnce(): List<ConversationEntity> {
        return db?.conversationDao()?.getAllConversations()?.first() ?: emptyList()
    }

    fun forwardMessages(messageIds: List<String>, targetConversationId: String) {
        viewModelScope.launch {
            val messageDao = db?.messageDao() ?: return@launch
            messageIds.forEach { id ->
                val original = messageDao.getMessageById(id) ?: return@forEach
                val forwarded = original.copy(
                    id = UUID.randomUUID().toString(),
                    conversationId = targetConversationId,
                    timestamp = System.currentTimeMillis(),
                    isOwn = true,
                    status = 0,
                    reaction = null,
                    expireAt = null,
                    viewOnce = false,
                    quotedMessageId = null,
                    quotedMessageContent = null,
                    isEdited = false,
                    isDeleted = false,
                    isPinned = false
                )
                messageDao.insertMessage(forwarded)
            }
            val last = messageIds.lastOrNull()?.let { messageDao.getMessageById(it) }
            if (targetConversationId != "self_chat" && last != null) {
                TransportManager.send(
                    targetConversationId,
                    MeshMessage(
                        content = last.content,
                        senderId = IdentityManager.getIdentityId(),
                        timestamp = System.currentTimeMillis(),
                        type = "forward",
                        quotedMessageId = null,
                        quotedMessageContent = null
                    )
                )
            }
        }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            db?.messageDao()?.deleteMessage(messageId)
            val convId = _conversationId.value ?: return@launch
            refreshMessages(convId)
        }
    }
}
