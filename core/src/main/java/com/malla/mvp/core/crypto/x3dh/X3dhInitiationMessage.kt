package com.malla.mvp.core.crypto.x3dh

import java.nio.ByteBuffer

/**
 * Bloque 3: mensaje que Alice envía a Bob tras procesar su PrekeyBundle.
 *
 * Contiene el material necesario para que Bob reconstruya la misma SK:
 *   - ekPub: la clave pública efímera de Alice (EK_A).
 *   - ikDhPub: la clave DH de identidad de Alice, para que Bob calcule DH1.
 *   - ikDhSig: firma de ikDhPub por ik_sign_A. Bob la verifica contra
 *              el ik_sign_A que conoce del contacto en Room.
 *   - spkId: id de la SignedPrekey de Bob que Alice consumió.
 *   - opkId: id de la OneTimePrekey consumida (null si el bundle no tenía).
 *
 * Este mensaje NO va cifrado con SK (SK no existe aún en el receptor).
 * Va por el canal de señalización. La confidencialidad del payload lo
 * protege el primer mensaje que Alice envíe cifrado con SK.
 *
 * Formato serializado (v1):
 *   [version:1]
 *   [ekPubLen:2][ekPub]
 *   [ikDhPubLen:2][ikDhPub]
 *   [ikDhSigLen:2][ikDhSig]
 *   [spkIdLen:2][spkIdUtf8]
 *   [hasOpkId:1]  (si 1: [opkIdLen:2][opkIdUtf8])
 */
data class X3dhInitiationMessage(
    val ekPub: ByteArray,
    val ikDhPub: ByteArray,
    val ikDhSig: ByteArray,
    val spkId: String,
    val opkId: String?
) {
    init {
        require(ekPub.isNotEmpty()) { "ekPub empty" }
        require(ikDhPub.isNotEmpty()) { "ikDhPub empty" }
        require(ikDhSig.isNotEmpty()) { "ikDhSig empty" }
        require(spkId.isNotEmpty()) { "spkId empty" }
        if (opkId != null) require(opkId.isNotEmpty()) { "opkId empty" }
    }

    fun serialize(): ByteArray {
        val spkIdBytes = spkId.toByteArray(Charsets.UTF_8)
        val opkIdBytes = opkId?.toByteArray(Charsets.UTF_8)

        val size = 1 +
            2 + ekPub.size +
            2 + ikDhPub.size +
            2 + ikDhSig.size +
            2 + spkIdBytes.size +
            1 +
            (if (opkIdBytes != null) 2 + opkIdBytes.size else 0)

        val buf = ByteBuffer.allocate(size)
        buf.put(VERSION)
        putBytes(buf, ekPub)
        putBytes(buf, ikDhPub)
        putBytes(buf, ikDhSig)
        putBytes(buf, spkIdBytes)
        if (opkIdBytes != null) {
            buf.put(1)
            putBytes(buf, opkIdBytes)
        } else {
            buf.put(0)
        }
        return buf.array()
    }

    companion object {
        const val VERSION: Byte = 1

        fun deserialize(bytes: ByteArray): X3dhInitiationMessage {
            val buf = ByteBuffer.wrap(bytes)
            val version = buf.get()
            require(version == VERSION) { "unsupported message version: $version" }
            val ekPub = getBytes(buf)
            val ikDhPub = getBytes(buf)
            val ikDhSig = getBytes(buf)
            val spkId = String(getBytes(buf), Charsets.UTF_8)
            val hasOpk = buf.get().toInt()
            val opkId: String? = if (hasOpk == 1) {
                String(getBytes(buf), Charsets.UTF_8)
            } else null
            return X3dhInitiationMessage(ekPub, ikDhPub, ikDhSig, spkId, opkId)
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
