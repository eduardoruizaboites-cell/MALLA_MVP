package com.malla.mvp.core.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM. Wire format: [IV(12) || ciphertext || tag(16)].
 * Fresh IV per call → same plaintext twice yields different ciphertext.
 * GCM authenticates; decrypt throws on tamper.
 * Pure JVM — no Android dependency.
 */
internal object AesGcm {
    private const val ALGORITHM = "AES/GCM/NoPadding"
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    fun encrypt(key: ByteArray, plaintext: ByteArray): ByteArray {
        require(key.size == 32) { "AES-256 requires 32-byte key" }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance(ALGORITHM)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        return iv + cipher.doFinal(plaintext)
    }

    fun decrypt(key: ByteArray, blob: ByteArray): ByteArray {
        require(key.size == 32) { "AES-256 requires 32-byte key" }
        require(blob.size >= IV_LEN + TAG_BITS / 8) { "ciphertext too short" }
        val iv = blob.copyOfRange(0, IV_LEN)
        val cipher = Cipher.getInstance(ALGORITHM)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(blob.copyOfRange(IV_LEN, blob.size))
    }
}
