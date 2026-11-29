package com.malla.mvp.core.crypto.x3dh

import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Bloque 3: verificación de un [PrekeyBundle] recibido.
 *
 * Objetivo: que el receptor del bundle (Alice) rechace cualquier bundle
 * donde ikDhPub o spkPub no estén firmados por ikSignPub. Sin esto, un
 * MITM podría inyectar claves DH propias y romper X3DH.
 *
 * No toca el keystore. No firma nada. Solo verifica firmas SHA256withECDSA
 * sobre claves P-256 codificadas en X.509 DER.
 */
object BundleVerifier {

    private const val SIG_ALG = "SHA256withECDSA"
    private const val KEY_ALG = "EC"

    /**
     * Verifica que:
     *   1. ikSignPub sea una clave EC P-256 válida.
     *   2. ikDhPub sea una clave EC P-256 válida.
     *   3. ikDhSig = sign(ikDhPub) con la privada correspondiente a ikSignPub.
     *   4. spkPub sea una clave EC P-256 válida.
     *   5. spkSig = sign(spkPub) con la privada correspondiente a ikSignPub.
     *   6. Si opkPub está presente, sea una clave EC P-256 válida.
     *
     * Si [expectedIkSignPub] se pasa (byte array), verifica además que
     * bundle.ikSignPub sea byte-idéntico. Útil cuando Alice ya conoce la
     * ik_sign_pub de Bob por un canal previo (contacto en Room).
     */
    fun verify(
        bundle: PrekeyBundle,
        expectedIkSignPub: ByteArray? = null
    ): BundleVerificationError? {
        return try {
            val ikSignPub = decodeEcPublicKey(bundle.ikSignPub)
                ?: return BundleVerificationError.Malformed
            decodeEcPublicKey(bundle.ikDhPub)
                ?: return BundleVerificationError.Malformed
            decodeEcPublicKey(bundle.spkPub)
                ?: return BundleVerificationError.Malformed
            if (bundle.opkPub != null) {
                decodeEcPublicKey(bundle.opkPub)
                    ?: return BundleVerificationError.Malformed
            }

            if (expectedIkSignPub != null && !expectedIkSignPub.contentEquals(bundle.ikSignPub)) {
                return BundleVerificationError.IkSignKeyMismatch(
                    "expected ${expectedIkSignPub.size}B ikSignPub, got ${bundle.ikSignPub.size}B"
                )
            }

            if (!verifySignature(bundle.ikDhPub, bundle.ikDhSig, ikSignPub)) {
                return BundleVerificationError.IkDhSignatureInvalid
            }
            if (!verifySignature(bundle.spkPub, bundle.spkSig, ikSignPub)) {
                return BundleVerificationError.SpkSignatureInvalid(bundle.spkId)
            }

            null  // OK
        } catch (e: Exception) {
            BundleVerificationError.Malformed
        }
    }

    /**
     * Verifica la firma de un ikDhPub recibido en un X3dhInitiationMessage
     * contra el ik_sign_pub que el receptor ya conoce del contacto.
     */
    fun verifyIkDhSignature(
        ikDhPub: ByteArray,
        ikDhSig: ByteArray,
        expectedIkSignPub: ByteArray
    ): Boolean {
        return try {
            val ikSignPub = decodeEcPublicKey(expectedIkSignPub) ?: return false
            verifySignature(ikDhPub, ikDhSig, ikSignPub)
        } catch (e: Exception) {
            false
        }
    }

    private fun decodeEcPublicKey(encoded: ByteArray): PublicKey? {
        return try {
            KeyFactory.getInstance(KEY_ALG)
                .generatePublic(X509EncodedKeySpec(encoded))
        } catch (e: Exception) {
            null
        }
    }

    private fun verifySignature(
        data: ByteArray,
        signature: ByteArray,
        publicKey: PublicKey
    ): Boolean {
        return try {
            val sig = Signature.getInstance(SIG_ALG)
            sig.initVerify(publicKey)
            sig.update(data)
            sig.verify(signature)
        } catch (e: Exception) {
            false
        }
    }
}
