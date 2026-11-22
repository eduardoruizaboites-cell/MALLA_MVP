package com.malla.mvp.core.crypto

import java.nio.ByteBuffer
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Wire representation of a ratchet-encrypted message.
 * v1 format: "v1:" + base64([messageNumber:int32][ciphertext])
 *
 * The "vN:" prefix lets future blocks extend the wire format (Bloque 2: DH header,
 * Bloque 3: X3DH preamble) without breaking old parsers.
 *
 * Base64 comes from kotlin.io.encoding (stdlib, pure Kotlin) so this file requires
 * no Android dependency and no core-library desugaring on minSdk=24.
 */
@OptIn(ExperimentalEncodingApi::class)
internal data class RatchetMessage(
    val messageNumber: Int,
    val ciphertext: ByteArray
) {
    fun serialize(): String {
        val header = ByteBuffer.allocate(4).putInt(messageNumber).array()
        val body = header + ciphertext
        return "v1:" + Base64.encode(body)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RatchetMessage) return false
        return messageNumber == other.messageNumber && ciphertext.contentEquals(other.ciphertext)
    }

    override fun hashCode(): Int = 31 * messageNumber + ciphertext.contentHashCode()

    companion object {
        private const val PREFIX = "v1:"

        fun deserialize(s: String): RatchetMessage {
            require(s.startsWith(PREFIX)) { "Unsupported ratchet message version: ${s.take(3)}" }
            val body = Base64.decode(s.substring(PREFIX.length))
            require(body.size >= 4) { "ratchet message too short" }
            val bb = ByteBuffer.wrap(body)
            val messageNumber = bb.int
            val ciphertext = ByteArray(bb.remaining()).also { bb.get(it) }
            return RatchetMessage(messageNumber, ciphertext)
        }
    }
}
