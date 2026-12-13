package com.malla.mvp.crypto

import android.content.Context
import android.util.Base64
import android.util.Log
import com.malla.mvp.core.crypto.DoubleRatchet
import com.malla.mvp.core.crypto.x3dh.*
import com.malla.mvp.data.AppDatabase
import com.malla.mvp.data.entity.OneTimePrekeyEntity
import com.malla.mvp.data.entity.RatchetSessionEntity
import com.malla.mvp.data.entity.SignedPrekeyEntity
import com.malla.mvp.identity.IdentityManager
import kotlinx.coroutines.runBlocking
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.spec.PKCS8EncodedKeySpec

object ChatCryptoManager {
    private const val TAG = "ChatCrypto"
    private val activeRatchets = mutableMapOf<String, DoubleRatchet>()

    // Helper para convertir bytes a PrivateKey sin usar DhKeyPair (que es internal en :core)
    private fun bytesToPrivateKey(privBytes: ByteArray): PrivateKey {
        val kf = KeyFactory.getInstance("EC")
        return kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
    }

    /**
     * Genera o recupera el PrekeyBundle local desde Room.
     */
    fun getLocalPrekeyBundle(context: Context): PrekeyBundle? {
        val db = AppDatabase.getInstance(context) ?: return null
        val ikDhPub = IdentityManager.getDhPublicKeyBytes() ?: return null
        val ikDhSig = IdentityManager.getDhSignature() ?: return null
        val ikSignPub = IdentityManager.getPublicKeyBase64()?.let {
            Base64.decode(it, Base64.NO_WRAP)
        } ?: return null

        return runBlocking {
            try {
                var spkEntity = db.signedPrekeyDao().getLatest()
                if (spkEntity == null) {
                    val spkId = "spk-${System.currentTimeMillis()}"
                    val spk = SignedPrekeyGenerator.generate(spkId, IdentityManager.getPrivateKey())
                    val wrappedPriv = IdentityManager.wrapKey(spk.keyPair.private.encoded)
                    spkEntity = SignedPrekeyEntity(
                        spkId = spkId,
                        privKeyWrapped = wrappedPriv,
                        pubKeyBytes = spk.keyPair.public.encoded,
                        signatureBytes = spk.signature,
                        createdAt = System.currentTimeMillis()
                    )
                    db.signedPrekeyDao().insertOrUpdate(spkEntity)
                }

                var opkEntity = db.oneTimePrekeyDao().getUnconsumed(1).firstOrNull()
                if (opkEntity == null) {
                    val opks = OneTimePrekeyGenerator.generate(100).map { opk ->
                        val wrappedPriv = IdentityManager.wrapKey(opk.keyPair.private.encoded)
                        OneTimePrekeyEntity(
                            opkId = opk.opkId,
                            spkId = spkEntity.spkId,
                            privKeyWrapped = wrappedPriv,
                            pubKeyBytes = opk.keyPair.public.encoded,
                            signatureBytes = ByteArray(0),
                            consumed = false,
                            createdAt = System.currentTimeMillis()
                        )
                    }
                    db.oneTimePrekeyDao().insertAll(opks)
                    opkEntity = db.oneTimePrekeyDao().getUnconsumed(1).first()
                }

                PrekeyBundle(
                    ikSignPub = ikSignPub,
                    ikDhPub = ikDhPub,
                    ikDhSig = ikDhSig,
                    spkId = spkEntity.spkId,
                    spkPub = spkEntity.pubKeyBytes,
                    spkSig = spkEntity.signatureBytes,
                    opkId = opkEntity.opkId,
                    opkPub = opkEntity.pubKeyBytes
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error obteniendo PrekeyBundle de Room: ${e.message}", e)
                null
            }
        }
    }

    fun encrypt(context: Context, contactId: String, plaintext: String, peerBundle: PrekeyBundle?): Pair<String, String>? {
        val db = AppDatabase.getInstance(context) ?: return null
        val localIkDhPriv = try { IdentityManager.getDhPrivateKey() } catch (e: Exception) { return null }
        val localIdentity = LocalDhIdentity(
            ikDhPub = IdentityManager.getDhPublicKeyBytes() ?: return null,
            ikDhSig = IdentityManager.getDhSignature() ?: return null
        )

        var ratchet = activeRatchets[contactId]
        var sessionEntity = runBlocking { db.ratchetSessionDao().getByContactId(contactId) }
        if (ratchet == null && sessionEntity != null) {
            ratchet = DoubleRatchet.restoreState(sessionEntity.exportedState, contactId)
            activeRatchets[contactId] = ratchet
        }

        if (ratchet == null) {
            if (peerBundle == null) return null
            val x3dhResult = X3dh.initiator(localIkDhPriv, localIdentity, peerBundle)
            if (x3dhResult !is X3dhInitiatorResult.Success) return null
            
            ratchet = DoubleRatchet.initialize(x3dhResult.sessionKey, contactId, isInitiator = true)
            activeRatchets[contactId] = ratchet
            persistSession(db, contactId, ratchet, sessionEntity)

            val ratchetWire = ratchet.encrypt(plaintext)
            val initB64 = Base64.encodeToString(x3dhResult.message.serialize(), Base64.NO_WRAP)
            return "x3dh_init" to "$initB64|$ratchetWire"
        }

        val ratchetWire = ratchet.encrypt(plaintext)
        persistSession(db, contactId, ratchet, sessionEntity)
        return "chat" to ratchetWire
    }

    fun decrypt(context: Context, contactId: String, type: String, content: String): String? {
        val db = AppDatabase.getInstance(context) ?: return null
        val localIkDhPriv = try { IdentityManager.getDhPrivateKey() } catch (e: Exception) { return null }
        val peerIkSignPub = runBlocking {
            db.contactDao().getById(contactId)?.publicKey?.let { Base64.decode(it, Base64.NO_WRAP) }
        } ?: return null

        var ratchet = activeRatchets[contactId]
        var sessionEntity = runBlocking { db.ratchetSessionDao().getByContactId(contactId) }
        if (ratchet == null && sessionEntity != null) {
            ratchet = DoubleRatchet.restoreState(sessionEntity.exportedState, contactId)
            activeRatchets[contactId] = ratchet
        }

        if (type == "x3dh_init") {
            return try {
                val parts = content.split("|", limit = 2)
                if (parts.size != 2) return null
                val initBytes = Base64.decode(parts[0], Base64.NO_WRAP)
                val ratchetWire = parts[1]
                val initMsg = X3dhInitiationMessage.deserialize(initBytes)

                // Buscar SPK y OPK en Room usando la función helper local
                val spkEntity = runBlocking { db.signedPrekeyDao().getById(initMsg.spkId) } ?: return null
                val spkPriv = bytesToPrivateKey(IdentityManager.unwrapKey(spkEntity.privKeyWrapped))

                var opkPriv: PrivateKey? = null
                if (initMsg.opkId != null) {
                    val opkEntity = runBlocking { db.oneTimePrekeyDao().getUnconsumed(100).find { it.opkId == initMsg.opkId } }
                    if (opkEntity != null) {
                        opkPriv = bytesToPrivateKey(IdentityManager.unwrapKey(opkEntity.privKeyWrapped))
                        runBlocking { db.oneTimePrekeyDao().markConsumed(opkEntity.opkId) }
                    }
                }

                val x3dhResult = X3dh.responder(localIkDhPriv, spkPriv, opkPriv, initMsg, peerIkSignPub)
                if (x3dhResult !is X3dhResult.Success) return null

                ratchet = DoubleRatchet.initialize(x3dhResult.sessionKey, contactId, isInitiator = false)
                activeRatchets[contactId] = ratchet
                persistSession(db, contactId, ratchet, sessionEntity)

                ratchet.decrypt(ratchetWire)
            } catch (e: Exception) {
                Log.e(TAG, "Error descifrando x3dh_init: ${e.message}", e)
                null
            }
        }

        if (ratchet == null) return null

        return try {
            val plaintext = ratchet.decrypt(content)
            persistSession(db, contactId, ratchet, sessionEntity)
            plaintext
        } catch (e: Exception) {
            Log.e(TAG, "Error descifrando chat de $contactId: ${e.message}", e)
            null
        }
    }

    private fun persistSession(db: AppDatabase, contactId: String, ratchet: DoubleRatchet, existing: RatchetSessionEntity?) {
        val now = System.currentTimeMillis()
        val entity = RatchetSessionEntity(
            contactId = contactId,
            exportedState = ratchet.exportState(),
            createdAt = existing?.createdAt ?: now,
            lastUsedAt = now
        )
        runBlocking { db.ratchetSessionDao().insertOrUpdate(entity) }
    }
}
