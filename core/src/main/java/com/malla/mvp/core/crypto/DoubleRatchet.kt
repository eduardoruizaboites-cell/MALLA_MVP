package com.malla.mvp.core.crypto

import java.nio.ByteBuffer
import java.security.KeyPair
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Double Ratchet — Bloque 2: symmetric ratchet + DH ratchet (Signal spec).
 *
 * Bloque 1 (shipped): HMAC-SHA256 chain ratchet, AES-256-GCM per message,
 * replay rejection, out-of-order window MAX_SKIPPED=1000, export/restore state.
 *
 * Bloque 2 (this code) adds the DH ratchet:
 *  - both peers hold an EC P-256 DH ratchet key pair [dhKeyPair];
 *  - every outgoing message carries the current DH public in the header (v2);
 *  - bootstrap: the first message with a non-null [remoteDhPublic] unknown to the
 *    receiver only ADOPTS the incoming DH public; it does NOT derive chains. Both
 *    peers keep using the symmetric chains derived at initialize() time;
 *  - explicit rotation via [rotateDh]: the caller generates a fresh DH pair,
 *    derives the new send chain from KDF_RK(root, DH(newPriv, remotePub)), and
 *    resets the send message counter capturing previousSendCount;
 *  - when a message arrives with a different DH public than [remoteDhPublic],
 *    [dhRatchet] runs: derive a new recv chain from KDF_RK(RK, DH(currentDHPriv,
 *    theirNewDH)) and reset the recv counter. The responder does NOT rotate its
 *    own DH pair here — that happens lazily in [rotateDh] when the responder is
 *    ready to send on the new chain. This matches Signal's lazy DH rotation and
 *    avoids advancing the root key twice on a single inbound message.
 *
 * KDF_RK uses a single HKDF invocation (salt=root, ikm=DH_out, info=INFO_RATCHET,
 * 64 bytes → new root + chain). No send/recv distinction in the info string,
 * matching Signal: the DH output is symmetric so both sides reach the same root.
 *
 * NOT in this block (by design):
 *  - X3DH handshake (Bloque 3) — initialize() still takes a raw sharedSecret.
 *  - Room persistence (Bloque 4) — D2.
 *  - Wire integration (Bloque 5) — D3, MeshChatViewModel keeps using SessionCipher.
 *
 * Known limitation (matches Signal spec): a replay of a message whose DH public
 * was already consumed triggers an unnecessary DH ratchet step. The follow-up AEAD
 * authentication fails so no forgery is possible, but the session state needs reset.
 * A consumed-DH set would fix it; deferred past Bloque 5.
 */
@OptIn(ExperimentalEncodingApi::class)
class DoubleRatchet private constructor(
    private var rootKey: ByteArray,
    private var sendChainKey: ByteArray,
    private var recvChainKey: ByteArray,
    private var sendCount: Int,
    private var recvCount: Int,
    private var previousSendCount: Int,
    private var dhKeyPair: KeyPair,
    private var remoteDhPublic: ByteArray?,
    private val skippedKeys: MutableMap<String, ByteArray>,
    private val contactId: String
) {

    fun encrypt(plaintext: String): String {
        val messageKey = deriveMessageKey(sendChainKey)
        sendChainKey = deriveNextChainKey(sendChainKey)
        val messageNumber = sendCount
        sendCount += 1
        val ciphertext = AesGcm.encrypt(messageKey, plaintext.toByteArray(Charsets.UTF_8))
        messageKey.fill(0)
        return RatchetMessage(
            messageNumber = messageNumber,
            ciphertext = ciphertext,
            dhPublic = dhKeyPair.public.encoded,
            previousChainLength = previousSendCount
        ).serialize()
    }

    fun decrypt(ciphertext: String): String {
        val msg = RatchetMessage.deserialize(ciphertext)
        val incomingDh = msg.dhPublic
            ?: throw IllegalStateException("v1 message received in Bloque 2 — DH header required")

        val skipped = skippedKeys.remove(skippedKeyId(incomingDh, msg.messageNumber))
        if (skipped != null) {
            val plain = AesGcm.decrypt(skipped, msg.ciphertext)
            skipped.fill(0)
            return String(plain, Charsets.UTF_8)
        }

        val currentRemote = remoteDhPublic
        when {
            currentRemote == null -> {
                // Bootstrap: adopt incoming DH public, do NOT ratchet chains.
                remoteDhPublic = incomingDh
            }
            !currentRemote.contentEquals(incomingDh) -> {
                skipMessageKeys(until = msg.previousChainLength)
                dhRatchet(incomingDh)
            }
            // else: same DH as before, no ratchet, continue on current chain.
        }

        skipMessageKeys(until = msg.messageNumber)
        if (msg.messageNumber < recvCount) {
            throw IllegalStateException(
                "Replay or duplicate message (num=${msg.messageNumber}, expected>=${recvCount})"
            )
        }
        val messageKey = deriveMessageKey(recvChainKey)
        recvChainKey = deriveNextChainKey(recvChainKey)
        recvCount += 1
        val plain = AesGcm.decrypt(messageKey, msg.ciphertext)
        messageKey.fill(0)
        return String(plain, Charsets.UTF_8)
    }

    /**
     * Explicit DH ratchet rotation on the send side. Requires [remoteDhPublic]
     * to be known (i.e. at least one message from the peer has been processed).
     * After this call, the next encrypt() carries the new DH public; the peer's
     * next decrypt() will run its own dhRatchet step and re-synchronize chains.
     */
    fun rotateDh() {
        val remote = remoteDhPublic
            ?: throw IllegalStateException("cannot rotate DH without remote DH public")
        val remotePub = DhKeyPair.bytesToPublic(remote)
        val newPair = DhKeyPair.generate()
        val dhOut = DhKeyPair.dh(newPair.private, remotePub)
        val out = kdfRk(rootKey, dhOut)
        rootKey.fill(0)
        rootKey = out.copyOfRange(0, 32)
        sendChainKey = out.copyOfRange(32, 64)
        previousSendCount = sendCount
        sendCount = 0
        dhKeyPair = newPair
    }

    private fun skipMessageKeys(until: Int) {
        if (until <= recvCount) return
        if (until - recvCount > MAX_SKIPPED) {
            throw IllegalStateException(
                "Too many skipped messages: ${until - recvCount} > $MAX_SKIPPED"
            )
        }
        val remoteDh = remoteDhPublic ?: return
        while (recvCount < until) {
            val mk = deriveMessageKey(recvChainKey)
            skippedKeys[skippedKeyId(remoteDh, recvCount)] = mk
            recvChainKey = deriveNextChainKey(recvChainKey)
            recvCount += 1
        }
    }

    private fun dhRatchet(newRemoteDh: ByteArray) {
        val remotePub = DhKeyPair.bytesToPublic(newRemoteDh)
        val dhOutRecv = DhKeyPair.dh(dhKeyPair.private, remotePub)
        val outRecv = kdfRk(rootKey, dhOutRecv)
        rootKey.fill(0)
        rootKey = outRecv.copyOfRange(0, 32)
        recvChainKey = outRecv.copyOfRange(32, 64)
        recvCount = 0
        remoteDhPublic = newRemoteDh
    }

    private fun kdfRk(currentRoot: ByteArray, dhOut: ByteArray): ByteArray {
        return Hkdf.derive(dhOut, currentRoot, INFO_RATCHET, 64)
    }

    private fun deriveMessageKey(chainKey: ByteArray): ByteArray = Hmac.sha256(chainKey, MSG_LABEL)
    private fun deriveNextChainKey(chainKey: ByteArray): ByteArray = Hmac.sha256(chainKey, NEXT_LABEL)

    private fun skippedKeyId(dh: ByteArray, n: Int): String {
        val prefix = dh.takeLast(8).joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
        return "$prefix:$n"
    }

    /**
     * Serialize full session state (version 2).
     * Layout:
     *   [ver:1=0x02][root:32][send:32][recv:32]
     *   [sendCount:4][recvCount:4][previousSendCount:4]
     *   [dhPrivLen:2][dhPriv][dhPubLen:2][dhPub]
     *   [remoteDhLen:2][remoteDh]   (0 = null)
     *   [skippedCount:4]
     *   [ (idLen:2 || idUTF8 || key:32) * skippedCount ]
     */
    fun exportState(): ByteArray {
        val privBytes = dhKeyPair.private.encoded
        val pubBytes = dhKeyPair.public.encoded
        val remoteDh = remoteDhPublic ?: ByteArray(0)
        val skippedEntries = skippedKeys.entries.toList()
        var size = 1 + 32 + 32 + 32 + 4 + 4 + 4
        size += 2 + privBytes.size
        size += 2 + pubBytes.size
        size += 2 + remoteDh.size
        size += 4
        for ((id, _) in skippedEntries) {
            val idBytes = id.toByteArray(Charsets.UTF_8)
            size += 2 + idBytes.size + 32
        }
        val buf = ByteBuffer.allocate(size)
        buf.put(STATE_VERSION)
        buf.put(rootKey)
        buf.put(sendChainKey)
        buf.put(recvChainKey)
        buf.putInt(sendCount)
        buf.putInt(recvCount)
        buf.putInt(previousSendCount)
        buf.putShort(privBytes.size.toShort())
        buf.put(privBytes)
        buf.putShort(pubBytes.size.toShort())
        buf.put(pubBytes)
        buf.putShort(remoteDh.size.toShort())
        buf.put(remoteDh)
        buf.putInt(skippedEntries.size)
        for ((id, key) in skippedEntries) {
            val idBytes = id.toByteArray(Charsets.UTF_8)
            buf.putShort(idBytes.size.toShort())
            buf.put(idBytes)
            buf.put(key)
        }
        return buf.array()
    }

    companion object {
        private const val MAX_SKIPPED = 1000
        private const val STATE_VERSION: Byte = 2
        private const val INFO_ROOT = "MALLA-1a-root"
        private const val INFO_CHAIN_A2B = "MALLA-1a-chain-A2B"
        private const val INFO_CHAIN_B2A = "MALLA-1a-chain-B2A"
        private val INFO_RATCHET = "MALLA-1a-ratchet".toByteArray()
        private val MSG_LABEL = byteArrayOf(0x01)
        private val NEXT_LABEL = byteArrayOf(0x02)

        /**
         * Fresh ratchet. Both peers derive mirrored symmetric chains from
         * [sharedSecret]; the DH ratchet is bootstrapped later (see [decrypt]).
         */
        fun initialize(sharedSecret: ByteArray, contactId: String, isInitiator: Boolean): DoubleRatchet {
            require(sharedSecret.size == 32) { "sharedSecret must be 32 bytes (SHA-256 output)" }
            val rootKey = Hkdf.derive(sharedSecret, null, INFO_ROOT.toByteArray(), 32)
            val sendInfo = if (isInitiator) INFO_CHAIN_A2B else INFO_CHAIN_B2A
            val recvInfo = if (isInitiator) INFO_CHAIN_B2A else INFO_CHAIN_A2B
            val sendChain = Hkdf.derive(rootKey, null, sendInfo.toByteArray(), 32)
            val recvChain = Hkdf.derive(rootKey, null, recvInfo.toByteArray(), 32)
            return DoubleRatchet(
                rootKey = rootKey,
                sendChainKey = sendChain,
                recvChainKey = recvChain,
                sendCount = 0,
                recvCount = 0,
                previousSendCount = 0,
                dhKeyPair = DhKeyPair.generate(),
                remoteDhPublic = null,
                skippedKeys = mutableMapOf(),
                contactId = contactId
            )
        }

        fun restoreState(state: ByteArray, contactId: String): DoubleRatchet {
            require(state.isNotEmpty()) { "empty state blob" }
            val buf = ByteBuffer.wrap(state)
            val version = buf.get()
            require(version == STATE_VERSION) { "unsupported ratchet state version: $version" }
            require(buf.remaining() >= 32 + 32 + 32 + 4 + 4 + 4 + 2 + 2 + 2) {
                "state blob too short"
            }
            val root = ByteArray(32).also { buf.get(it) }
            val send = ByteArray(32).also { buf.get(it) }
            val recv = ByteArray(32).also { buf.get(it) }
            val sendCount = buf.int
            val recvCount = buf.int
            val previousSendCount = buf.int
            val privLen = buf.short.toInt() and 0xFFFF
            require(privLen in 1..1024) { "invalid dh priv length: $privLen" }
            val privBytes = ByteArray(privLen).also { buf.get(it) }
            val pubLen = buf.short.toInt() and 0xFFFF
            require(pubLen in 1..1024) { "invalid dh pub length: $pubLen" }
            val pubBytes = ByteArray(pubLen).also { buf.get(it) }
            val remoteLen = buf.short.toInt() and 0xFFFF
            require(remoteLen <= 1024) { "invalid remote dh length: $remoteLen" }
            val remoteDh: ByteArray? = if (remoteLen == 0) null else ByteArray(remoteLen).also { buf.get(it) }
            val dhKeyPair = DhKeyPair.fromEncoded(privBytes, pubBytes)
            val skippedCount = buf.int
            require(skippedCount >= 0) { "invalid skipped count" }
            if (skippedCount > 0) {
                require(buf.remaining() >= 2) { "skipped entries declared but no data" }
            }
            val skipped = mutableMapOf<String, ByteArray>()
            repeat(skippedCount) {
                require(buf.remaining() >= 2) { "truncated skipped entry" }
                val idLen = buf.short.toInt() and 0xFFFF
                require(idLen > 0 && buf.remaining() >= idLen + 32) { "invalid skipped id length: $idLen" }
                val idBytes = ByteArray(idLen).also { buf.get(it) }
                val id = String(idBytes, Charsets.UTF_8)
                val key = ByteArray(32).also { buf.get(it) }
                skipped[id] = key
            }
            return DoubleRatchet(
                rootKey = root,
                sendChainKey = send,
                recvChainKey = recv,
                sendCount = sendCount,
                recvCount = recvCount,
                previousSendCount = previousSendCount,
                dhKeyPair = dhKeyPair,
                remoteDhPublic = remoteDh,
                skippedKeys = skipped,
                contactId = contactId
            )
        }
    }
}
