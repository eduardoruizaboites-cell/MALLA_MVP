package com.malla.mvp.core.crypto.x3dh

import com.malla.mvp.core.crypto.DhKeyPair
import com.malla.mvp.core.crypto.Hkdf
import java.security.PrivateKey

/**
 * Bloque 3: X3DH handshake (split identity variant).
 *
 * Split identity — contexto:
 *   La IK existente (malla_identity) fue creada con PURPOSE_SIGN or PURPOSE_VERIFY
 *   y NO puede hacer ECDH en Android Keystore. Por tanto cada dispositivo tiene
 *   además una IK_dh (malla_identity_dh, PURPOSE_AGREE_KEY) firmada por la IK_sign.
 *   El bundle vincula las dos identidades con ikDhSig.
 *
 * Fórmula canónica X3DH (con split identity):
 *   DH1 = DH(IK_dh_A, SPK_B)     // autentica a Alice, SPK fresca de Bob
 *   DH2 = DH(EK_A,   IK_dh_B)    // autentica a Bob, EK fresca de Alice
 *   DH3 = DH(EK_A,   SPK_B)      // forward secrecy
 *   DH4 = DH(EK_A,   OPK_B)      // forward secrecy extra (opcional)
 *   SK  = HKDF(DH1 || DH2 || DH3 [|| DH4], info="MALLA-X3DH-v1", 32)
 *
 * Autenticación:
 *   - initiator verifica ikDhSig y spkSig contra ikSignPub antes de usar el bundle.
 *   - responder verifica ikDhSig contra peerIkSignPub (conocida por contacto en Room).
 *   - MITM requiere romper SHA256withECDSA sobre P-256 (criptografía clásica inviable).
 */
object X3dh {

    private const val INFO_X3DH = "MALLA-X3DH-v1"
    private const val SESSION_KEY_LEN = 32

    /**
     * Alice (initiator) procesa el bundle de Bob y produce (sessionKey, message).
     *
     * @param localIkDhPriv la IK_dh privada de Alice (PURPOSE_AGREE_KEY).
     * @param localIdentity ikDhPub + ikDhSig de Alice, ya firmados por
     *        malla_identity. NO incluye la privada de signing: :core nunca
     *        ve esa privada.
     * @param bundle PrekeyBundle de Bob recibido por QR o canal OOB.
     * @param expectedIkSignPub opcional. Si se pasa, Alice rechaza bundles
     *        cuyo ikSignPub no coincida con el que ya conoce del contacto
     *        en Room. Si es null (primer contacto), se confía en el bundle
     *        tal cual, y la verificación de identidad real ocurre cuando el
     *        primer mensaje del ratchet descifre con la SK resultante.
     */
    fun initiator(
        localIkDhPriv: PrivateKey,
        localIdentity: LocalDhIdentity,
        bundle: PrekeyBundle,
        expectedIkSignPub: ByteArray? = null
    ): X3dhInitiatorResult {
        val verr = BundleVerifier.verify(bundle, expectedIkSignPub)
        if (verr != null) {
            return X3dhInitiatorResult.Error(X3dhError.BundleInvalid(verr))
        }

        val ek = DhKeyPair.generate()

        return try {
            val spkPub = DhKeyPair.bytesToPublic(bundle.spkPub)
            val ikDhPubB = DhKeyPair.bytesToPublic(bundle.ikDhPub)
            val opkPubB = bundle.opkPub?.let { DhKeyPair.bytesToPublic(it) }

            val dh1 = DhKeyPair.dh(localIkDhPriv, spkPub)
            val dh2 = DhKeyPair.dh(ek.private, ikDhPubB)
            val dh3 = DhKeyPair.dh(ek.private, spkPub)
            val dh4 = opkPubB?.let { DhKeyPair.dh(ek.private, it) }

            val ikm = if (dh4 != null) dh1 + dh2 + dh3 + dh4
                      else dh1 + dh2 + dh3

            val sk = Hkdf.derive(
                ikm = ikm,
                salt = null,
                info = INFO_X3DH.toByteArray(Charsets.UTF_8),
                length = SESSION_KEY_LEN
            )

            val msg = X3dhInitiationMessage(
                ekPub = DhKeyPair.publicToBytes(ek.public),
                ikDhPub = localIdentity.ikDhPub,
                ikDhSig = localIdentity.ikDhSig,
                spkId = bundle.spkId,
                opkId = bundle.opkId
            )

            X3dhInitiatorResult.Success(sk, msg)
        } catch (e: Exception) {
            X3dhInitiatorResult.Error(
                X3dhError.InternalError(e.message ?: "unknown")
            )
        }
    }

    /**
     * Bob (responder) procesa el X3dhInitiationMessage de Alice y produce
     * la misma sessionKey.
     *
     * @param localIkDhPriv IK_dh privada de Bob.
     * @param localSpkPriv SPK privada correspondiente al spkId del mensaje.
     * @param localOpkPriv OPK privada correspondiente al opkId del mensaje,
     *        o null si el mensaje no trae opkId.
     * @param message X3dhInitiationMessage recibido de Alice.
     * @param peerIkSignPub ikSignPub de Alice, conocido por contacto en Room.
     */
    fun responder(
        localIkDhPriv: PrivateKey,
        localSpkPriv: PrivateKey,
        localOpkPriv: PrivateKey?,
        message: X3dhInitiationMessage,
        peerIkSignPub: ByteArray
    ): X3dhResult {
        if (!BundleVerifier.verifyIkDhSignature(
                message.ikDhPub, message.ikDhSig, peerIkSignPub
            )
        ) {
            return X3dhResult.Error(
                X3dhError.IkDhSignatureInvalid(message.spkId)
            )
        }

        if (message.opkId != null && localOpkPriv == null) {
            return X3dhResult.Error(X3dhError.MissingOpk(message.opkId))
        }

        return try {
            val ikDhPubA = DhKeyPair.bytesToPublic(message.ikDhPub)
            val ekPubA = DhKeyPair.bytesToPublic(message.ekPub)

            val dh1 = DhKeyPair.dh(localSpkPriv, ikDhPubA)
            val dh2 = DhKeyPair.dh(localIkDhPriv, ekPubA)
            val dh3 = DhKeyPair.dh(localSpkPriv, ekPubA)
            val dh4 = localOpkPriv?.let { DhKeyPair.dh(it, ekPubA) }

            val ikm = if (dh4 != null) dh1 + dh2 + dh3 + dh4
                      else dh1 + dh2 + dh3

            val sk = Hkdf.derive(
                ikm = ikm,
                salt = null,
                info = INFO_X3DH.toByteArray(Charsets.UTF_8),
                length = SESSION_KEY_LEN
            )

            X3dhResult.Success(sk)
        } catch (e: Exception) {
            X3dhResult.Error(
                X3dhError.InternalError(e.message ?: "unknown")
            )
        }
    }
}
