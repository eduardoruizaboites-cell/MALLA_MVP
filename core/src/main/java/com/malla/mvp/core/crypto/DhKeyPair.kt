package com.malla.mvp.core.crypto

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement

/**
 * Bloque 2: JCE-only EC P-256 helpers for the DH ratchet.
 *
 * Uses JDK primitives directly — no android.util.Base64, no CryptoEngine — so this
 * code compiles and runs in :core unit tests on plain JVM without desugaring.
 * CryptoEngine (in :crypto) also uses P-256 but cannot be a dependency of :core (R6).
 */
internal object DhKeyPair {
    private const val CURVE = "secp256r1"
    private const val ALGORITHM = "EC"
    private const val AGREEMENT = "ECDH"

    fun generate(): KeyPair {
        val kpg = KeyPairGenerator.getInstance(ALGORITHM)
        kpg.initialize(ECGenParameterSpec(CURVE))
        return kpg.generateKeyPair()
    }

    fun publicToBytes(publicKey: PublicKey): ByteArray = publicKey.encoded

    fun bytesToPublic(bytes: ByteArray): PublicKey {
        val kf = KeyFactory.getInstance(ALGORITHM)
        return kf.generatePublic(X509EncodedKeySpec(bytes))
    }

    fun fromEncoded(privBytes: ByteArray, pubBytes: ByteArray): KeyPair {
        val kf = KeyFactory.getInstance(ALGORITHM)
        val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
        val pub = kf.generatePublic(X509EncodedKeySpec(pubBytes))
        return KeyPair(pub, priv)
    }

    fun dh(privateKey: PrivateKey, publicKey: PublicKey): ByteArray {
        val ka = KeyAgreement.getInstance(AGREEMENT)
        ka.init(privateKey)
        ka.doPhase(publicKey, true)
        return ka.generateSecret()
    }
}
