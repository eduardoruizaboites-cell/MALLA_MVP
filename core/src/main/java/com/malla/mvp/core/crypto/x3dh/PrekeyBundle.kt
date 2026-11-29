package com.malla.mvp.core.crypto.x3dh

import java.nio.ByteBuffer

/**
 * Bloque 3: PrekeyBundle que Bob publica (QR o canal out-of-band).
 *
 * Contiene sus dos claves públicas de identidad (sign + dh), la firma
 * cruzada que las vincula, y una SignedPrekey con su firma. Opcionalmente
 * una OneTimePrekey.
 *
 * Estructura de trust:
 *   - ikSignPub es la raíz. Bob lo firma implícitamente por posesión.
 *   - ikDhSig = sign(ikDhPub) con ik_sign_priv. Vincula las dos identidades.
 *   - spkSig  = sign(spkPub)  con ik_sign_priv. Autentica la SPK.
 *   - opkPub no lleva firma (vive un solo uso, la autentica el DH).
 *
 * Formato serializado (v1):
 *   [version:1]
 *   [ikSignPubLen:2][ikSignPub]
 *   [ikDhPubLen:2][ikDhPub]
 *   [ikDhSigLen:2][ikDhSig]
 *   [spkIdLen:2][spkIdUtf8][spkPubLen:2][spkPub][spkSigLen:2][spkSig]
 *   [hasOpk:1]  (si 1: [opkIdLen:2][opkIdUtf8][opkPubLen:2][opkPub])
 */
data class PrekeyBundle(
    val ikSignPub: ByteArray,
    val ikDhPub: ByteArray,
    val ikDhSig: ByteArray,
    val spkId: String,
    val spkPub: ByteArray,
    val spkSig: ByteArray,
    val opkId: String?,
    val opkPub: ByteArray?
) {
    init {
        require(ikSignPub.isNotEmpty()) { "ikSignPub empty" }
        require(ikDhPub.isNotEmpty()) { "ikDhPub empty" }
        require(ikDhSig.isNotEmpty()) { "ikDhSig empty" }
        require(spkId.isNotEmpty()) { "spkId empty" }
        require(spkPub.isNotEmpty()) { "spkPub empty" }
        require(spkSig.isNotEmpty()) { "spkSig empty" }
        require((opkId == null) == (opkPub == null)) {
            "opkId and opkPub must be both null or both present"
        }
        if (opkPub != null) require(opkPub.isNotEmpty()) { "opkPub empty" }
    }

    fun serialize(): ByteArray {
        val spkIdBytes = spkId.toByteArray(Charsets.UTF_8)
        val opkIdBytes = opkId?.toByteArray(Charsets.UTF_8)

        val size = 1 +
            2 + ikSignPub.size +
            2 + ikDhPub.size +
            2 + ikDhSig.size +
            2 + spkIdBytes.size +
            2 + spkPub.size +
            2 + spkSig.size +
            1 +
            (if (opkIdBytes != null) 2 + opkIdBytes.size + 2 + opkPub!!.size else 0)

        val buf = ByteBuffer.allocate(size)
        buf.put(VERSION)
        putBytes(buf, ikSignPub)
        putBytes(buf, ikDhPub)
        putBytes(buf, ikDhSig)
        putBytes(buf, spkIdBytes)
        putBytes(buf, spkPub)
        putBytes(buf, spkSig)
        if (opkIdBytes != null) {
            buf.put(1)
            putBytes(buf, opkIdBytes)
            putBytes(buf, opkPub!!)
        } else {
            buf.put(0)
        }
        return buf.array()
    }

    companion object {
        const val VERSION: Byte = 1

        fun deserialize(bytes: ByteArray): PrekeyBundle {
            val buf = ByteBuffer.wrap(bytes)
            val version = buf.get()
            require(version == VERSION) { "unsupported bundle version: $version" }
            val ikSignPub = getBytes(buf)
            val ikDhPub = getBytes(buf)
            val ikDhSig = getBytes(buf)
            val spkId = String(getBytes(buf), Charsets.UTF_8)
            val spkPub = getBytes(buf)
            val spkSig = getBytes(buf)
            val hasOpk = buf.get().toInt()
            val opkId: String?
            val opkPub: ByteArray?
            if (hasOpk == 1) {
                opkId = String(getBytes(buf), Charsets.UTF_8)
                opkPub = getBytes(buf)
            } else {
                opkId = null
                opkPub = null
            }
            return PrekeyBundle(
                ikSignPub, ikDhPub, ikDhSig,
                spkId, spkPub, spkSig,
                opkId, opkPub
            )
        }

        private fun putBytes(buf: ByteBuffer, bytes: ByteArray) {
            require(bytes.size <= 0xFFFF) { "field too large: ${bytes.size}" }
            buf.putShort(bytes.size.toShort())
            buf.put(bytes)
        }

        private fun getBytes(buf: ByteBuffer): ByteArray {
            val len = buf.short.toInt() and 0xFFFF
            require(len <= buf.remaining()) { "field length exceeds buffer" }
            val out = ByteArray(len)
            buf.get(out)
            return out
        }
    }
}
