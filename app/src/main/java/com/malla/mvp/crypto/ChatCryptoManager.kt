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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import com.malla.mvp.core.engine.DiagnosticsLogger

object ChatCryptoManager {
    private const val TAG = "ChatCrypto"

    private fun logD(msg: String) {
        android.util.Log.d(TAG, msg)
        DiagnosticsLogger.log(TAG, msg)
    }
    private fun logE(msg: String, e: Throwable? = null) {
        if (e != null) android.util.Log.e(TAG, msg, e) else android.util.Log.e(TAG, msg)
        DiagnosticsLogger.log(TAG, msg)
    }
    private fun logW(msg: String) {
        android.util.Log.w(TAG, msg)
        DiagnosticsLogger.log(TAG, msg)
    }

    private val activeRatchets = mutableMapOf<String, DoubleRatchet>()
    private val peerBundles = java.util.concurrent.ConcurrentHashMap<String, PrekeyBundle>()
    private val bundleSentFlags = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    fun savePeerBundle(context: Context, contactId: String, bundle: PrekeyBundle) {
        peerBundles[contactId] = bundle
        try {
            val db = AppDatabase.getInstance(context)
            kotlinx.coroutines.runBlocking {
                db?.peerBundleDao()?.insertOrUpdate(
                    com.malla.mvp.data.entity.PeerBundleEntity(
                        contactId = contactId,
                        bundleBytes = bundle.serialize(),
                        receivedAt = System.currentTimeMillis()
                    )
                )
            }
            logD("[BUNDLE] Guardado bundle de $contactId en memoria + Room")
        } catch (e: Exception) {
            logE("[BUNDLE] Error persistiendo bundle: ${e.message}")
        }
    }

    fun getPeerBundle(context: Context, contactId: String): PrekeyBundle? {
        peerBundles[contactId]?.let { return it }
        // Fallback a Room
        return try {
            val db = AppDatabase.getInstance(context)
            val entity = kotlinx.coroutines.runBlocking { db?.peerBundleDao()?.getByContactId(contactId) }
            if (entity != null) {
                val bundle = PrekeyBundle.deserialize(entity.bundleBytes)
                peerBundles[contactId] = bundle
                logD("[BUNDLE] Recuperado bundle de $contactId desde Room")
                bundle
            } else null
        } catch (e: Exception) {
            logE("[BUNDLE] Error leyendo bundle de Room: ${e.message}")
            null
        }
    }

    fun hasPeerBundle(context: Context, contactId: String): Boolean {
        if (peerBundles.containsKey(contactId)) return true
        return getPeerBundle(context, contactId) != null
    }

    fun markBundleSent(contactId: String): Boolean {
        return bundleSentFlags.putIfAbsent(contactId, true) == null
    }

    fun resetBundleSent(contactId: String) {
        bundleSentFlags.remove(contactId)
    }

    fun hasBundleSent(contactId: String): Boolean = bundleSentFlags.containsKey(contactId)

    private val forceResetSet: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    fun resetRatchet(contactId: String) {
        activeRatchets.remove(contactId)
        forceResetSet.add(contactId)
        warmupSentSet.remove(contactId)
        logD("[RATCHET] Reset programado para $contactId")
    }

    private val warmupSentSet: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Convención determinista: userId lexicográficamente menor inicia el handshake warmup. */
    fun shouldInitiate(contactId: String): Boolean {
        val myId = IdentityManager.getIdentityId()
        return myId < contactId
    }

    fun markWarmupSent(contactId: String) {
        warmupSentSet.add(contactId)
    }

    fun hasWarmupSent(contactId: String): Boolean = warmupSentSet.contains(contactId)

    suspend fun hasActiveRatchet(context: android.content.Context, contactId: String): Boolean {
        // Si hay reset pendiente (forceResetSet), la sesión NO está activa.
        // Permite que el warmup se dispare tras un reset (Bug A).
        if (forceResetSet.contains(contactId)) return false
        if (activeRatchets.containsKey(contactId)) return true
        return try {
            val db = AppDatabase.getInstance(context) ?: return false
            db.ratchetSessionDao().getByContactId(contactId) != null
        } catch (e: Exception) {
            false
        }
    }

    private fun bytesToPrivateKey(privBytes: ByteArray): PrivateKey {
        val kf = KeyFactory.getInstance("EC")
        return kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
    }

    suspend fun getLocalPrekeyBundle(context: Context): PrekeyBundle? = withContext(Dispatchers.IO) {
        val db = AppDatabase.getInstance(context) ?: return@withContext null
        val ikDhPub = IdentityManager.getDhPublicKeyBytes() ?: return@withContext null
        val ikDhSig = IdentityManager.getDhSignature() ?: return@withContext null
        val ikSignPub = IdentityManager.getPublicKeyBase64()?.let {
            Base64.decode(it, Base64.NO_WRAP)
        } ?: return@withContext null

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
            logE("[BUNDLE] Error: ${e.message}", e)
            null
        }
    }

    suspend fun encrypt(context: Context, contactId: String, plaintext: String, peerBundle: PrekeyBundle?): Pair<String, String>? = withContext(Dispatchers.IO) {
        val db = AppDatabase.getInstance(context) ?: return@withContext null
        val localIkDhPriv = try {
            IdentityManager.getDhPrivateKey()
        } catch (e: Exception) {
            logE("[ENCRYPT] Sin IK_dh privada: ${e.message}")
            return@withContext null
        }
        val localIdentity = LocalDhIdentity(
            ikDhPub = IdentityManager.getDhPublicKeyBytes() ?: return@withContext null,
            ikDhSig = IdentityManager.getDhSignature() ?: return@withContext null
        )

        val forceReset = forceResetSet.contains(contactId)
        if (forceReset) activeRatchets.remove(contactId)
        var ratchet = activeRatchets[contactId]
        var sessionEntity = if (forceReset) null else db.ratchetSessionDao().getByContactId(contactId)
        if (ratchet == null && sessionEntity != null) {
            ratchet = DoubleRatchet.restoreState(sessionEntity.exportedState, contactId)
            activeRatchets[contactId] = ratchet
        }

        if (ratchet == null) {
            if (peerBundle == null) return@withContext null
            // Fix doble-initiation: solo el initiator (userId menor) puede crear sesión.
            // Evita que ambos lados inicien X3DH simultáneamente → divergencia de sessionKeys.
            if (!shouldInitiate(contactId)) {
                Log.d(TAG, "[ENCRYPT] Not initiator for $contactId - waiting for x3dh_init")
                return@withContext null
            }
            val x3dhResult = X3dh.initiator(localIkDhPriv, localIdentity, peerBundle)
            if (x3dhResult !is X3dhInitiatorResult.Success) return@withContext null
            ratchet = DoubleRatchet.initialize(x3dhResult.sessionKey, contactId, isInitiator = true)
            activeRatchets[contactId] = ratchet
            persistSession(db, contactId, ratchet, sessionEntity)
            forceResetSet.remove(contactId)

            val ratchetWire = ratchet.encrypt(plaintext)
            val initB64 = Base64.encodeToString(x3dhResult.message.serialize(), Base64.NO_WRAP)
            return@withContext "x3dh_init" to "$initB64|$ratchetWire"
        }

        val ratchetWire = ratchet.encrypt(plaintext)
        persistSession(db, contactId, ratchet, sessionEntity)
        return@withContext "chat" to ratchetWire
    }

    suspend fun decrypt(context: Context, contactId: String, type: String, content: String): String? = withContext(Dispatchers.IO) {
        val db = AppDatabase.getInstance(context) ?: run {
            logE("[DECRYPT] DB nula")
            return@withContext null
        }
        val localIkDhPriv = try {
            IdentityManager.getDhPrivateKey()
        } catch (e: Exception) {
            logE("[DECRYPT] Sin IK_dh privada: ${e.message}")
            return@withContext null
        }
        val contactEntity = db.contactDao().getById(contactId)
        if (contactEntity == null) {
            logE("[DECRYPT] Contacto $contactId NO encontrado en DB")
            return@withContext null
        }
        logD("[DECRYPT] Contacto $contactId publicKey.length=${contactEntity.publicKey.length}")
        var peerIkSignPub: ByteArray = try {
            if (contactEntity.publicKey.isNullOrEmpty()) ByteArray(0) else Base64.decode(contactEntity.publicKey, Base64.NO_WRAP)
        } catch (e: Exception) {
            logE("[DECRYPT] Error decodificando publicKey de $contactId: ${e.message}")
            ByteArray(0)
        }
        if (peerIkSignPub.isEmpty()) {
            val bundle = getPeerBundle(context, contactId)
            if (bundle != null && bundle.ikSignPub.isNotEmpty()) {
                logD("[DECRYPT] contact.publicKey vacía; usando peer_bundle.ikSignPub")
                peerIkSignPub = bundle.ikSignPub
            } else {
                logE("[DECRYPT] contact.publicKey vacía y sin peer_bundle")
                return@withContext null
            }
        }
        logD("[DECRYPT] peerIkSignPub size=${peerIkSignPub.size}")

        var ratchet = activeRatchets[contactId]
        var sessionEntity = db.ratchetSessionDao().getByContactId(contactId)
        if (ratchet == null && sessionEntity != null) {
            ratchet = DoubleRatchet.restoreState(sessionEntity.exportedState, contactId)
            activeRatchets[contactId] = ratchet
        }

        if (type == "x3dh_init") {
            return@withContext try {
                logD("[X3DH:RESP] Iniciando para $contactId, content.length=${content.length}")
                val parts = content.split("|", limit = 2)
                logD("[X3DH:RESP] split parts.size=${parts.size}")
                if (parts.size != 2) {
                    logE("[X3DH:RESP] Formato inválido: ${content.take(50)}")
                    return@withContext null
                }
                val initBytes = Base64.decode(parts[0], Base64.NO_WRAP)
                val ratchetWire = parts[1]
                val initMsg = X3dhInitiationMessage.deserialize(initBytes)
                logD("[X3DH:RESP] initMsg spkId=${initMsg.spkId}, opkId=${initMsg.opkId}, ikDhPub.size=${initMsg.ikDhPub.size}")

                val spkEntity = db.signedPrekeyDao().getById(initMsg.spkId)
                if (spkEntity == null) {
                    logE("[X3DH:RESP] SPK ${initMsg.spkId} NO encontrada en DB")
                    val allSpks = db.signedPrekeyDao().getLatest()
                    logE("[X3DH:RESP] SPK disponible: ${allSpks?.spkId ?: "NINGUNA"}")
                    return@withContext null
                }
                logD("[X3DH:RESP] SPK encontrada: ${spkEntity.spkId}")
                val spkPriv = bytesToPrivateKey(IdentityManager.unwrapKey(spkEntity.privKeyWrapped))

                var opkPriv: PrivateKey? = null
                if (initMsg.opkId != null) {
                    val opkEntity = db.oneTimePrekeyDao().getUnconsumed(100).find { it.opkId == initMsg.opkId }
                    if (opkEntity != null) {
                        opkPriv = bytesToPrivateKey(IdentityManager.unwrapKey(opkEntity.privKeyWrapped))
                        db.oneTimePrekeyDao().markConsumed(opkEntity.opkId)
                        logD("[X3DH:RESP] OPK ${opkEntity.opkId} consumida")
                    } else {
                        logW("[X3DH:RESP] OPK ${initMsg.opkId} NO encontrada — sin DH4")
                    }
                }

                val x3dhResult = X3dh.responder(localIkDhPriv, spkPriv, opkPriv, initMsg, peerIkSignPub)
                if (x3dhResult !is X3dhResult.Success) {
                    logE("[X3DH:RESP] X3dh.responder FALLÓ: $x3dhResult")
                    return@withContext null
                }
                logD("[X3DH:RESP] X3dh.responder OK para $contactId")

                ratchet = DoubleRatchet.initialize(x3dhResult.sessionKey, contactId, isInitiator = false)
                activeRatchets[contactId] = ratchet
                persistSession(db, contactId, ratchet, sessionEntity)
                forceResetSet.remove(contactId)

                val plaintext = ratchet.decrypt(ratchetWire)
                logD("[X3DH:RESP] Descifrado OK: ${plaintext.take(30)}")
                plaintext
            } catch (e: Exception) {
                logE("[X3DH:RESP] EXCEPCIÓN: ${e.message}", e)
                null
            }
        }

        if (ratchet == null) {
            logE("[DECRYPT] Sin sesión para $contactId")
            return@withContext null
        }

        try {
            val plaintext = ratchet.decrypt(content)
            persistSession(db, contactId, ratchet, sessionEntity)
            logD("[DECRYPT] Chat OK: ${plaintext.take(30)}")
            plaintext
        } catch (e: Exception) {
            logE("[DECRYPT] EXCEPCIÓN: ${e.message}", e)
            null
        }
    }

    private suspend fun persistSession(db: AppDatabase, contactId: String, ratchet: DoubleRatchet, existing: RatchetSessionEntity?) {
        val now = System.currentTimeMillis()
        val entity = RatchetSessionEntity(
            contactId = contactId,
            exportedState = ratchet.exportState(),
            createdAt = existing?.createdAt ?: now,
            lastUsedAt = now
        )
        db.ratchetSessionDao().insertOrUpdate(entity)
    }
}
