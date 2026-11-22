package com.malla.mvp.core.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * HMAC-SHA256. KDF primitive for Double Ratchet chain advancement.
 * Pure JVM — no Android dependency.
 */
internal object Hmac {
    private const val ALGORITHM = "HmacSHA256"

    fun sha256(key: ByteArray, message: ByteArray): ByteArray {
        val mac = Mac.getInstance(ALGORITHM)
        mac.init(SecretKeySpec(key, ALGORITHM))
        return mac.doFinal(message)
    }
}
