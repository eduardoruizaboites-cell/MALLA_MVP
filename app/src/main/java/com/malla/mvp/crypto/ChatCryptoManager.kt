package com.malla.mvp.crypto

import android.content.Context
import android.util.Base64
import android.util.Log
import com.malla.mvp.core.crypto.DoubleRatchet
import com.malla.mvp.core.crypto.x3dh.LocalDhIdentity
import com.malla.mvp.core.crypto.x3dh.OneTimePrekey
import com.malla.mvp.core.crypto.x3dh.OneTimePrekeyGenerator
import com.malla.mvp.core.crypto.x3dh.PrekeyBundle
import com.malla.mvp.core.crypto.x3dh.SignedPrekey
import com.malla.mvp.core.crypto.x3dh.SignedPrekeyGenerator
import com.malla.mvp.core.crypto.x3dh.X3dh
import com.malla.mvp.core.crypto.x3dh.X3dhInitiatorResult
import com.malla.mvp.core.crypto.x3dh.X3dhInitiationMessage
import com.malla.mvp.core.crypto.x3dh.X3dhResult
import com.malla.mvp.data.AppDatabase
import com.malla.mvp.data.entity.RatchetSessionEntity
import com.malla.mvp.identity.IdentityManager

/**
 * B5: Orquestador de criptografía E2E para el wire de chat.
 *
 * Responsabilidades:
 *  - Generar PrekeyBundle local para incluir en el handshake TCP.
 *  - Encriptar mensajes salientes: si no hay sesión, inicia X3DH; si la hay,
 *    solo ratchea.
 *  - Desencriptar entrantes: si llega x3dh_init, responde el handshake; si
 *    llega chat, usa la sesión persistida.
 *  - Persistir el estado del DoubleRatchet en Room (tabla ratchet_sessions)
 *    después de cada operación.
 *
 * Formato del campo 'content' del wire:
 *  - type="x3dh_init" → content = "base64(X3dhInitiationMessage)|wire(RatchetMessage)"
 *  - type="chat"      → content = wire(RatchetMessage)   // "v2:..." o "v1:..."
 *
 * NOTA: los prekeys activos viven en memoria. Persistirlos en Room es deuda
 * abierta para B5.4+ (si la app muere, hay que regenerar y reanunciar).
 */
object ChatCryptoManager {
    private const val TAG = "ChatCrypto"

    private val activeSpks = mutableMapOf<String, SignedPrekey>()
    private val activeOpks = mutableMapOf<String, OneTimePrekey>()
    private val activeRatchets = mutableMapOf<String, DoubleRatchet>()

    /**
     * Genera un PrekeyBundle local con SPK firmada + una OPK nueva.
     * Se usa para incluir en el identityPayload del handshake TCP.
     */
    fun getLocalPrekeyBundle(): PrekeyBundle? {
        val ikDhPub = IdentityManager.getDhPublicKeyBytes() ?: run {
            Log.e(TAG, "IK_dh pública no disponible")
            return null
        }
        val ikDhSig = IdentityManager.getDhSignature() ?: run {
            Log.e(TAG, "IK_dh firma no disponible")
            return null
        }
        val ikSignPub = IdentityManager.getPublicKeyBase64()?.let {
            Base64.decode(it, Base64.NO_WRAP)
        } ?: run {
            Log.e(TAG, "IK_sign pública no disponible")
            return null
        }

        return try {
            val spkId = "spk-${System.currentTimeMillis()}"
            val spk = SignedPrekeyGenerator.generate(spkId, IdentityManager.getPrivateKey())
            activeSpks[spkId] = spk

            val opkId = "opk-${System.currentTimeMillis()}"
            val opk = OneTimePrekeyGenerator.generate(1).first()
            activeOpks[opkId] = opk

            PrekeyBundle(
                ikSignPub = ikSignPub,
                ikDhPub = ikDhPub,
                ikDhSig = ikDhSig,
                spkId = spkId,
                spkPub = spk.keyPair.public.encoded,
                spkSig = spk.signature,
                opkId = opkId,
                opkPub = opk.keyPair.public.encoded
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error generando PrekeyBundle: ${e.message}", e)
            null
        }
    }

    /**
     * Cifra un mensaje saliente. Si no hay sesión, inicia X3DH.
     * Retorna (tipoWire, contenidoString) o null si no se puede cifrar.
     */
    fun encrypt(
        context: Context,
        contactId: String,
        plaintext: String,
        peerBundle: PrekeyBundle?
    ): Pair<String, String>? {
        val db = AppDatabase.getInstance(context) ?: return null

        val localIkDhPriv = try {
            IdentityManager.getDhPrivateKey()
        } catch (e: Exception) {
            Log.e(TAG, "Sin IK_dh privada: ${e.message}")
            return null
        }
        val localIdentity = LocalDhIdentity(
            ikDhPub = IdentityManager.getDhPublicKeyBytes() ?: return null,
            ikDhSig = IdentityManager.getDhSignature() ?: return null
        )

        // Cargar ratchet desde memoria o Room.
        var ratchet = activeRatchets[contactId]
        var sessionEntity = kotlinx.coroutines.runBlocking {
            db.ratchetSessionDao().getByContactId(contactId)
        }
        if (ratchet == null && sessionEntity != null) {
            ratchet = DoubleRatchet.restoreState(sessionEntity.exportedState, contactId)
            activeRatchets[contactId] = ratchet
        }

        // Si no hay sesión y tenemos bundle del peer, iniciar X3DH.
        if (ratchet == null) {
            if (peerBundle == null) {
                Log.w(TAG, "Sin sesión ni bundle para $contactId — no se puede iniciar X3DH")
                return null
            }
            val x3dhResult = X3dh.initiator(localIkDhPriv, localIdentity, peerBundle)
            if (x3dhResult !is X3dhInitiatorResult.Success) {
                Log.e(TAG, "X3DH initiator falló para $contactId")
                return null
            }
            ratchet = DoubleRatchet.initialize(
                x3dhResult.sessionKey, contactId, isInitiator = true
            )
            activeRatchets[contactId] = ratchet

            persistSession(db, contactId, ratchet, sessionEntity)

            // Cifrar con el ratchet recién creado y empaquetar handshake + msg.
            val ratchetWire = ratchet.encrypt(plaintext)
            val initB64 = Base64.encodeToString(
                x3dhResult.message.serialize(), Base64.NO_WRAP
            )
            return "x3dh_init" to "$initB64|$ratchetWire"
        }

        // Sesión existente: solo ratchear.
        val ratchetWire = ratchet.encrypt(plaintext)
        persistSession(db, contactId, ratchet, sessionEntity)
        return "chat" to ratchetWire
    }

    /**
     * Descifra un mensaje entrante.
     *  - type="x3dh_init" → procesa handshake como responder + descifra payload.
     *  - type="chat"      → descifra con la sesión existente.
     */
    fun decrypt(
        context: Context,
        contactId: String,
        type: String,
        content: String
    ): String? {
        val db = AppDatabase.getInstance(context) ?: return null

        val localIkDhPriv = try {
            IdentityManager.getDhPrivateKey()
        } catch (e: Exception) {
            Log.e(TAG, "Sin IK_dh privada: ${e.message}")
            return null
        }
        val peerIkSignPub = kotlinx.coroutines.runBlocking {
            db.contactDao().getById(contactId)?.publicKey?.let {
                Base64.decode(it, Base64.NO_WRAP)
            }
        } ?: run {
            Log.e(TAG, "Sin publicKey de contacto $contactId")
            return null
        }

        var ratchet = activeRatchets[contactId]
        var sessionEntity = kotlinx.coroutines.runBlocking {
            db.ratchetSessionDao().getByContactId(contactId)
        }
        if (ratchet == null && sessionEntity != null) {
            ratchet = DoubleRatchet.restoreState(sessionEntity.exportedState, contactId)
            activeRatchets[contactId] = ratchet
        }

        if (type == "x3dh_init") {
            return try {
                val parts = content.split("|", limit = 2)
                if (parts.size != 2) {
                    Log.e(TAG, "x3dh_init con formato inválido")
                    return null
                }
                val initBytes = Base64.decode(parts[0], Base64.NO_WRAP)
                val ratchetWire = parts[1]
                val initMsg = X3dhInitiationMessage.deserialize(initBytes)

                val spk = activeSpks[initMsg.spkId] ?: run {
                    Log.e(TAG, "SPK no encontrada: ${initMsg.spkId}")
                    return null
                }
                val opk = initMsg.opkId?.let { activeOpks[it] }
                if (initMsg.opkId != null && opk == null) {
                    Log.w(TAG, "OPK no encontrada: ${initMsg.opkId} — continuando sin DH4")
                }

                val x3dhResult = X3dh.responder(
                    localIkDhPriv,
                    spk.keyPair.private,
                    opk?.keyPair?.private,
                    initMsg,
                    peerIkSignPub
                )
                if (x3dhResult !is X3dhResult.Success) {
                    Log.e(TAG, "X3DH responder falló para $contactId")
                    return null
                }
                ratchet = DoubleRatchet.initialize(
                    x3dhResult.sessionKey, contactId, isInitiator = false
                )
                activeRatchets[contactId] = ratchet
                persistSession(db, contactId, ratchet, sessionEntity)

                // Consumir OPK (un solo uso).
                initMsg.opkId?.let { activeOpks.remove(it) }

                ratchet.decrypt(ratchetWire)
            } catch (e: Exception) {
                Log.e(TAG, "Error descifrando x3dh_init: ${e.message}", e)
                null
            }
        }

        if (ratchet == null) {
            Log.e(TAG, "Mensaje 'chat' sin sesión para $contactId — descartado")
            return null
        }

        return try {
            val plaintext = ratchet.decrypt(content)
            persistSession(db, contactId, ratchet, sessionEntity)
            plaintext
        } catch (e: Exception) {
            Log.e(TAG, "Error descifrando chat de $contactId: ${e.message}", e)
            null
        }
    }

    private fun persistSession(
        db: AppDatabase,
        contactId: String,
        ratchet: DoubleRatchet,
        existing: RatchetSessionEntity?
    ) {
        val now = System.currentTimeMillis()
        val entity = RatchetSessionEntity(
            contactId = contactId,
            exportedState = ratchet.exportState(),
            createdAt = existing?.createdAt ?: now,
            lastUsedAt = now
        )
        kotlinx.coroutines.runBlocking {
            db.ratchetSessionDao().insertOrUpdate(entity)
        }
    }
}
