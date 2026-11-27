package com.malla.mvp.core.crypto

import java.nio.ByteBuffer
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Wire representation of a ratchet-encrypted message.
 *
 * v1 (Bloque 1, no DH): "v1:" + base64([n:4][ciphertext])
 * v2 (Bloque 2, DH header):
 *     "v2:" + base64([dhLen:2][dhPub:dhLen][pn:4][n:4][ciphertext])
 *
 * - dhPublic           : sender's current DH ratchet public key (X.509 P-256, ~91 B)
 * - previousChainLength: length of the sender's previous send chain (Signal PN)
 * - messageNumber     : this message's index in the sender's current send chain (Signal N)
 *
 * v1 is still parsed for compat with persisted state from Bloque 1, but new
 * messages are always emitted as v2 because the DH ratchet requires the header.
 *
 * Base64 comes from kotlin.io.encoding (stdlib, JVM-pure) — no Android dep, no desugaring.
 */
@OptIn(ExperimentalEncodingApi::class)
internal data class RatchetMessage(
    val messageNumber: Int,
    val ciphertext: ByteArray,
    val dhPublic: ByteArray?,
    val previousChainLength: Int = 0
) {
    fun serialize(): String {
        val dh = dhPublic
        return if (dh != null) {
            require(dh.size in 1..1024) { "invalid DH public key size: ${dh.size}" }
            val buf = ByteBuffer.allocate(2 + dh.size + 4 + 4 + ciphertext.size)
            buf.putShort(dh.size.toShort())
            buf.put(dh)
            buf.putInt(previousChainLength)
            buf.putInt(messageNumber)
            buf.put(ciphertext)
            PREFIX_V2 + Base64.encode(buf.array())
        } else {
            val buf = ByteBuffer.allocate(4 + ciphertext.size)
            buf.putInt(messageNumber)
            buf.put(ciphertext)
            PREFIX_V1 + Base64.encode(buf.array())
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RatchetMessage) return false
        if (messageNumber != other.messageNumber) return false
        if (previousChainLength != other.previousChainLength) return false
        if (!ciphertext.contentEquals(other.ciphertext)) return false
        val a = dhPublic
        val b = other.dhPublic
        return when {
            a == null && b == null -> true
            a != null && b != null -> a.contentEquals(b)
            else -> false
        }
    }

    override fun hashCode(): Int {
        var h = messageNumber
        h = 31 * h + previousChainLength
        h = 31 * h + ciphertext.contentHashCode()
        h = 31 * h + (dhPublic?.contentHashCode() ?: 0)
        return h
    }

    companion object {
        private const val PREFIX_V1 = "v1:"
        private const val PREFIX_V2 = "v2:"

        fun deserialize(s: String): RatchetMessage = when {
            s.startsWith(PREFIX_V2) -> parseV2(s.substring(PREFIX_V2.length))
            s.startsWith(PREFIX_V1) -> parseV1(s.substring(PREFIX_V1.length))
            else -> error("Unsupported ratchet message version: ${s.take(3)}")
        }

        private fun parseV2(bodyB64: String): RatchetMessage {
            val body = Base64.decode(bodyB64)
            require(body.size >= 2 + 4 + 4) { "v2 ratchet message too short" }
            val bb = ByteBuffer.wrap(body)
            val dhLen = bb.short.toInt() and 0xFFFF
            require(dhLen in 1..1024 && bb.remaining() >= dhLen + 8) {
                "invalid DH public key size: $dhLen"
            }
            val dhPub = ByteArray(dhLen).also { bb.get(it) }
            val pn = bb.int
            val n = bb.int
            val ct = ByteArray(bb.remaining()).also { bb.get(it) }
            return RatchetMessage(n, ct, dhPub, pn)
        }

        private fun parseV1(bodyB64: String): RatchetMessage {
            val body = Base64.decode(bodyB64)
            require(body.size >= 4) { "v1 ratchet message too short" }
            val bb = ByteBuffer.wrap(body)
            val n = bb.int
            val ct = ByteArray(bb.remaining()).also { bb.get(it) }
            return RatchetMessage(n, ct, dhPublic = null, previousChainLength = 0)
        }
    }
}
