package com.malla.mvp.core.crypto.x3dh

/**
 * Bloque 3: X3DH result types (split identity variant).
 *
 * El resultado del handshake es una SessionKey de 32 bytes lista para
 * DoubleRatchet.initialize(sharedSecret, contactId, isInitiator).
 *
 * Errores separados por fase para diagnóstico forense:
 *   - BundleVerificationError: falla verificando el bundle del peer.
 *   - X3dhHandshakeError: bundle OK pero el handshake matemático falla.
 *
 * Nunca se lanza excepción por error de protocolo: siempre se retorna un
 * Error sellado, para forzar al caller a manejarlo explícitamente.
 */
/**
 * Resultado de X3dh.responder: solo la sessionKey. Bob no devuelve mensaje
 * de handshake (la primera respuesta va en el primer mensaje del ratchet).
 */
sealed class X3dhResult {
    data class Success(val sessionKey: ByteArray) : X3dhResult()
    data class Error(val reason: X3dhError) : X3dhResult()
}

sealed class X3dhError {
    data class BundleInvalid(val reason: BundleVerificationError) : X3dhError()
    data class MissingOpk(val opkId: String) : X3dhError()
    data class SpkIdMismatch(val expected: String, val received: String) : X3dhError()
    data class SpkSignatureInvalid(val spkId: String) : X3dhError()
    data class IkDhSignatureInvalid(val peerId: String) : X3dhError()
    data class MalformedInput(val detail: String) : X3dhError()
    data class InternalError(val detail: String) : X3dhError()
}

sealed class BundleVerificationError {
    object Malformed : BundleVerificationError()
    object IkDhSignatureInvalid : BundleVerificationError()
    data class SpkSignatureInvalid(val spkId: String) : BundleVerificationError()
    data class IkSignKeyMismatch(val detail: String) : BundleVerificationError()
}

/**
 * Resultado de X3dh.initiator: sessionKey + el mensaje que Alice debe
 * enviar a Bob por cualquier canal (wire o señal de control).
 *
 * Sealed (no data class sola) para forzar manejo de Error en compile-time.
 */
sealed class X3dhInitiatorResult {
    data class Success(
        val sessionKey: ByteArray,
        val message: X3dhInitiationMessage
    ) : X3dhInitiatorResult()
    data class Error(val reason: X3dhError) : X3dhInitiatorResult()
}

/**
 * Material DH propio que ya fue firmado por IdentityManager. Se pasa a X3dh
 * para que lo empaquete en el mensaje de iniciación. La privada NO viaja aquí.
 */
data class LocalDhIdentity(
    val ikDhPub: ByteArray,
    val ikDhSig: ByteArray
)
