package com.malla.mvp.core.crypto.x3dh

import com.malla.mvp.core.crypto.DhKeyPair
import java.security.PrivateKey
import java.security.Signature

/**
 * Bloque 3: generación de SignedPrekey firmada por la IK_sign del dispositivo.
 *
 * Uso típico (en B4/B5, no en B3):
 *   val spk = SignedPrekeyGenerator.generate(
 *       spkId = "spk-${System.currentTimeMillis()}",
 *       signingPriv = IdentityManager.getPrivateKey()  // Keystore, no exportable
 *   )
 *
 * En tests se usa un KeyPair JCE generado in-test.
 *
 * La SPK se rota periódicamente (Signal recomienda cada ~7 días). En B3 no
 * hay rotación: cada llamada genera una SPK nueva. B4 persiste la SPK en
 * Room y maneja rotación.
 */
object SignedPrekeyGenerator {

    private const val SIG_ALG = "SHA256withECDSA"

    /**
     * Genera un par DH P-256 nuevo, firma su public key con [signingPriv], y
     * retorna la SignedPrekey completa.
     *
     * @throws IllegalArgumentException si spkId es vacío.
     * @throws java.security.SignatureException si la firma falla.
     */
    fun generate(spkId: String, signingPriv: PrivateKey): SignedPrekey {
        require(spkId.isNotEmpty()) { "spkId empty" }
        val pair = DhKeyPair.generate()
        val pubEncoded = DhKeyPair.publicToBytes(pair.public)
        val sig = Signature.getInstance(SIG_ALG).apply {
            initSign(signingPriv)
            update(pubEncoded)
        }.sign()
        return SignedPrekey(
            spkId = spkId,
            keyPair = LocalKeyPair(public = pair.public, private = pair.private),
            signature = sig
        )
    }
}
