package com.malla.mvp.core.crypto.x3dh

import com.malla.mvp.core.crypto.DhKeyPair
import java.util.UUID

/**
 * Bloque 3: generación de pool de OneTimePrekeys.
 *
 * Signal recomienda mantener un pool de ~100 OPKs disponibles. Cada OPK se
 * consume UNA vez: cuando Bob recibe un X3dhInitiationMessage con opkId="X",
 * Bob busca la OPK con ese id en su pool, la usa para DH4, y la elimina.
 *
 * En B3 se genera el pool en memoria. B4 lo persiste en Room (tabla
 * ratchet_sessions o one_time_prekeys) y maneja relleno automático.
 *
 * Los IDs son UUID v4 (128 bits aleatorios). Colisión prácticamente nula
 * incluso con pools de millones.
 */
object OneTimePrekeyGenerator {

    /**
     * Genera un pool nuevo de [count] OneTimePrekeys con IDs UUID v4 únicos.
     *
     * @param count número de OPKs a generar (típicamente 100 en producción).
     * @throws IllegalArgumentException si count <= 0.
     */
    fun generate(count: Int): List<OneTimePrekey> {
        require(count > 0) { "count must be > 0, got $count" }
        return (1..count).map {
            val pair = DhKeyPair.generate()
            OneTimePrekey(
                opkId = UUID.randomUUID().toString(),
                keyPair = LocalKeyPair(public = pair.public, private = pair.private)
            )
        }
    }
}
