package com.malla.mvp.core.crypto

/**
 * HKDF per RFC 5869 (SHA-256 only). Extract-then-Expand.
 * Pure JVM — no Android dependency.
 */
internal object Hkdf {
    private const val HASH_LEN = 32

    fun derive(ikm: ByteArray, salt: ByteArray?, info: ByteArray, length: Int): ByteArray {
        require(length > 0) { "length must be positive" }
        require(length <= 255 * HASH_LEN) { "length too large for HKDF-SHA256" }

        val actualSalt = if (salt == null || salt.isEmpty()) ByteArray(HASH_LEN) else salt
        val prk = Hmac.sha256(actualSalt, ikm)

        val out = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            val input = t + info + byteArrayOf(counter.toByte())
            t = Hmac.sha256(prk, input)
            val toCopy = minOf(t.size, length - offset)
            System.arraycopy(t, 0, out, offset, toCopy)
            offset += toCopy
            counter++
        }
        return out
    }
}
