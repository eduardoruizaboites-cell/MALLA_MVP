package com.malla.mvp.core.crypto

import java.nio.ByteBuffer

/**
 * Double Ratchet — Bloque 1: symmetric chain-key ratchet only.
 *
 * Two peers that call [initialize] with the same 32-byte shared secret (one as
 * initiator, one as responder) derive mirrored send/recv chains. Each encrypt/
 * decrypt advances the corresponding chain via HMAC-SHA256, so each message uses
 * a fresh key. Replay of an already-processed ciphertext fails.
 *
 * Not yet: DH ratchet (Bloque 2), X3DH handshake (Bloque 3), persistence wiring
 * (Bloque 4), wire integration (Bloque 5).
 */
class DoubleRatchet private constructor(
    private var rootKey: ByteArray,
    private var sendChainKey: ByteArray,
    private var recvChainKey: ByteArray,
    private var sendCount: Int,
    private var recvCount: Int,
    private val skippedKeys: MutableMap<Int, ByteArray>,
    private val contactId: String
) {
    /** Encrypt [plaintext], advancing the send chain. Same plaintext twice → different ciphertext. */
    fun encrypt(plaintext: String): String {
        val messageKey = deriveMessageKey(sendChainKey)
        sendChainKey = deriveNextChainKey(sendChainKey)
        val messageNumber = sendCount
        sendCount += 1
        val ciphertext = AesGcm.encrypt(messageKey, plaintext.toByteArray(Charsets.UTF_8))
        messageKey.fill(0)
        return RatchetMessage(messageNumber, ciphertext).serialize()
    }

    /**
     * Decrypt [ciphertext]. Handles out-of-order delivery within [MAX_SKIPPED]
     * by caching skipped message keys. Replay of an already-processed message throws.
     */
    fun decrypt(ciphertext: String): String {
        val msg = RatchetMessage.deserialize(ciphertext)

        skippedKeys.remove(msg.messageNumber)?.let { messageKey ->
            val plain = AesGcm.decrypt(messageKey, msg.ciphertext)
            messageKey.fill(0)
            return String(plain, Charsets.UTF_8)
        }

        val skipCount = msg.messageNumber - recvCount
        if (skipCount < 0) {
            throw IllegalStateException(
                "Replay or duplicate message (num=${msg.messageNumber}, expected>=${recvCount})"
            )
        }
        if (skipCount > MAX_SKIPPED) {
            throw IllegalStateException(
                "Message number too far ahead (num=${msg.messageNumber}, recvCount=${recvCount}, max=${MAX_SKIPPED})"
            )
        }

        repeat(skipCount) {
            skippedKeys[recvCount] = deriveMessageKey(recvChainKey)
            recvChainKey = deriveNextChainKey(recvChainKey)
            recvCount += 1
        }

        val messageKey = deriveMessageKey(recvChainKey)
        recvChainKey = deriveNextChainKey(recvChainKey)
        recvCount += 1
        val plain = AesGcm.decrypt(messageKey, msg.ciphertext)
        messageKey.fill(0)
        return String(plain, Charsets.UTF_8)
    }

    /**
     * Serialize full session state (version 1).
     * Layout: [ver:1][root:32][send:32][recv:32][sendCount:4][recvCount:4]
     *         [skippedCount:4][ (num:4 || key:32) * skippedCount ]
     */
    fun exportState(): ByteArray {
        val buf = ByteBuffer.allocate(1 + 32 + 32 + 32 + 4 + 4 + 4 + skippedKeys.size * 36)
        buf.put(STATE_VERSION)
        buf.put(rootKey)
        buf.put(sendChainKey)
        buf.put(recvChainKey)
        buf.putInt(sendCount)
        buf.putInt(recvCount)
        buf.putInt(skippedKeys.size)
        for ((num, key) in skippedKeys) {
            buf.putInt(num)
            buf.put(key)
        }
        return buf.array()
    }

    private fun deriveMessageKey(chainKey: ByteArray): ByteArray = Hmac.sha256(chainKey, MSG_LABEL)
    private fun deriveNextChainKey(chainKey: ByteArray): ByteArray = Hmac.sha256(chainKey, NEXT_LABEL)

    companion object {
        private const val MAX_SKIPPED = 1000
        private const val STATE_VERSION: Byte = 1
        private const val INFO_ROOT = "MALLA-1a-root"
        private const val INFO_CHAIN_A2B = "MALLA-1a-chain-A2B"
        private const val INFO_CHAIN_B2A = "MALLA-1a-chain-B2A"
        private val MSG_LABEL = byteArrayOf(0x01)
        private val NEXT_LABEL = byteArrayOf(0x02)

        /**
         * Fresh ratchet from a 32-byte shared secret (ECDH output, later X3DH output).
         * [isInitiator] must be true on exactly one side.
         */
        fun initialize(sharedSecret: ByteArray, contactId: String, isInitiator: Boolean): DoubleRatchet {
            require(sharedSecret.size == 32) { "sharedSecret must be 32 bytes (SHA-256 output)" }
            val rootKey = Hkdf.derive(sharedSecret, null, INFO_ROOT.toByteArray(), 32)
            val sendInfo = if (isInitiator) INFO_CHAIN_A2B else INFO_CHAIN_B2A
            val recvInfo = if (isInitiator) INFO_CHAIN_B2A else INFO_CHAIN_A2B
            val sendChain = Hkdf.derive(rootKey, null, sendInfo.toByteArray(), 32)
            val recvChain = Hkdf.derive(rootKey, null, recvInfo.toByteArray(), 32)
            return DoubleRatchet(rootKey, sendChain, recvChain, 0, 0, mutableMapOf(), contactId)
        }

        /** Restore a previously-exported session state. */
        fun restoreState(state: ByteArray, contactId: String): DoubleRatchet {
            require(state.isNotEmpty()) { "empty state blob" }
            val buf = ByteBuffer.wrap(state)
            val version = buf.get()
            require(version == STATE_VERSION) { "unsupported ratchet state version: $version" }
            require(buf.remaining() >= 32 + 32 + 32 + 4 + 4 + 4) { "state blob too short" }
            val rootKey = ByteArray(32).also { buf.get(it) }
            val sendChain = ByteArray(32).also { buf.get(it) }
            val recvChain = ByteArray(32).also { buf.get(it) }
            val sendCount = buf.int
            val recvCount = buf.int
            val skippedCount = buf.int
            require(buf.remaining() >= skippedCount * 36) { "state blob too short for skipped keys" }
            val skipped = mutableMapOf<Int, ByteArray>()
            repeat(skippedCount) {
                val num = buf.int
                skipped[num] = ByteArray(32).also { buf.get(it) }
            }
            return DoubleRatchet(rootKey, sendChain, recvChain, sendCount, recvCount, skipped, contactId)
        }
    }
}
