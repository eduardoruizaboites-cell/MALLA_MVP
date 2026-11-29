package com.malla.mvp.core.crypto.x3dh

import java.security.PrivateKey
import java.security.PublicKey

/**
 * Bloque 3: material local de una SignedPrekey del lado de Bob.
 *
 * NO se publica directamente: lo que se publica es [PrekeyBundle], que
 * contiene spkId + spkPub + spkSig (firma por ik_sign). Esta clase solo
 * viaja en memoria dentro del proceso que generó la SPK.
 *
 * En B4 (Room) esta clase se persistirá en tabla ratchet_sessions junto
 * con la sesión del ratchet.
 */
data class SignedPrekey(
    val spkId: String,
    val keyPair: LocalKeyPair,
    val signature: ByteArray
) {
    init {
        require(spkId.isNotEmpty()) { "spkId empty" }
        require(signature.isNotEmpty()) { "signature empty" }
    }

    val publicKey: PublicKey get() = keyPair.public
    val privateKey: PrivateKey get() = keyPair.private
}

/**
 * Bloque 3: material local de una OneTimePrekey.
 *
 * Vive un solo uso. Cuando Bob recibe un X3dhInitiationMessage con opkId
 * que corresponde a esta OPK, la consume (no se vuelve a usar).
 */
data class OneTimePrekey(
    val opkId: String,
    val keyPair: LocalKeyPair
) {
    init {
        require(opkId.isNotEmpty()) { "opkId empty" }
    }

    val publicKey: PublicKey get() = keyPair.public
    val privateKey: PrivateKey get() = keyPair.private
}

/**
 * Wrapper mínimo sobre java.security.KeyPair para evitar exponer tipos
 * JDK en data classes que se serializan. Esta clase SÍ vive solo en :core.
 */
data class LocalKeyPair(
    val public: PublicKey,
    val private: PrivateKey
)
