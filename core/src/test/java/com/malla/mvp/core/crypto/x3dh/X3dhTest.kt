package com.malla.mvp.core.crypto.x3dh

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

class X3dhTest {

    // ── Helpers ──

    private fun generateEc(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        return kpg.generateKeyPair()
    }

    private fun sign(data: ByteArray, priv: PrivateKey): ByteArray {
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(priv)
        sig.update(data)
        return sig.sign()
    }

    private data class BobMaterial(
        val ikDh: KeyPair,
        val ikSign: KeyPair,
        val spk: KeyPair,
        val opk: KeyPair?,
        val bundle: PrekeyBundle
    )

    private fun setupBob(withOpk: Boolean): BobMaterial {
        val ikDh = generateEc()
        val ikSign = generateEc()
        val spk = generateEc()
        val opk = if (withOpk) generateEc() else null
        val ikDhSig = sign(ikDh.public.encoded, ikSign.private)
        val spkSig = sign(spk.public.encoded, ikSign.private)
        val bundle = PrekeyBundle(
            ikSignPub = ikSign.public.encoded,
            ikDhPub = ikDh.public.encoded,
            ikDhSig = ikDhSig,
            spkId = "spk-1",
            spkPub = spk.public.encoded,
            spkSig = spkSig,
            opkId = if (withOpk) "opk-1" else null,
            opkPub = opk?.public?.encoded
        )
        return BobMaterial(ikDh, ikSign, spk, opk, bundle)
    }

    private data class AliceMaterial(
        val ikDh: KeyPair,
        val ikSign: KeyPair,
        val local: LocalDhIdentity
    )

    private fun setupAlice(): AliceMaterial {
        val ikDh = generateEc()
        val ikSign = generateEc()
        val ikDhSig = sign(ikDh.public.encoded, ikSign.private)
        return AliceMaterial(
            ikDh = ikDh,
            ikSign = ikSign,
            local = LocalDhIdentity(
                ikDhPub = ikDh.public.encoded,
                ikDhSig = ikDhSig
            )
        )
    }

    // ── 1. Handshake completo con OPK ──
    @Test
    fun roundTrip_withOpk_bothSidesSameSk() {
        val bob = setupBob(withOpk = true)
        val alice = setupAlice()

        val initR = X3dh.initiator(
            alice.ikDh.private, alice.local, bob.bundle,
            bob.ikSign.public.encoded
        )
        assertTrue(initR is X3dhInitiatorResult.Success)
        val init = initR as X3dhInitiatorResult.Success

        val respR = X3dh.responder(
            bob.ikDh.private, bob.spk.private, bob.opk!!.private,
            init.message, alice.ikSign.public.encoded
        )
        assertTrue(respR is X3dhResult.Success)
        val resp = respR as X3dhResult.Success

        assertArrayEquals(init.sessionKey, resp.sessionKey)
        assertEquals(32, init.sessionKey.size)
    }

    // ── 2. Handshake sin OPK (3-DH) ──
    @Test
    fun roundTrip_withoutOpk_bothSidesSameSk() {
        val bob = setupBob(withOpk = false)
        val alice = setupAlice()

        val init = X3dh.initiator(
            alice.ikDh.private, alice.local, bob.bundle
        ) as X3dhInitiatorResult.Success

        val resp = X3dh.responder(
            bob.ikDh.private, bob.spk.private, null,
            init.message, alice.ikSign.public.encoded
        ) as X3dhResult.Success

        assertArrayEquals(init.sessionKey, resp.sessionKey)
    }

    // ── 3. Forward secrecy: dos initiations → SKs distintas, pero ambas respondibles ──
    @Test
    fun twoInitiations_differentSk() {
        val bob = setupBob(withOpk = true)
        val alice = setupAlice()

        val r1 = X3dh.initiator(
            alice.ikDh.private, alice.local, bob.bundle
        ) as X3dhInitiatorResult.Success
        val r2 = X3dh.initiator(
            alice.ikDh.private, alice.local, bob.bundle
        ) as X3dhInitiatorResult.Success

        assertNotEquals(r1.sessionKey.toList(), r2.sessionKey.toList())

        val resp1 = X3dh.responder(
            bob.ikDh.private, bob.spk.private, bob.opk!!.private,
            r1.message, alice.ikSign.public.encoded
        ) as X3dhResult.Success
        assertArrayEquals(r1.sessionKey, resp1.sessionKey)
    }

    // ── 4. Responder con SPK equivocada → SK distinta ──
    @Test
    fun responderWithWrongSpk_differentSk() {
        val bob = setupBob(withOpk = true)
        val alice = setupAlice()
        val init = X3dh.initiator(
            alice.ikDh.private, alice.local, bob.bundle
        ) as X3dhInitiatorResult.Success

        val wrongSpk = generateEc()
        val resp = X3dh.responder(
            bob.ikDh.private, wrongSpk.private, bob.opk!!.private,
            init.message, alice.ikSign.public.encoded
        ) as X3dhResult.Success

        assertNotEquals(init.sessionKey.toList(), resp.sessionKey.toList())
    }

    // ── 5. Bundle serialize/deserialize round-trip ──
    @Test
    fun bundleSerializeDeserialize_roundTrip() {
        val bob = setupBob(withOpk = true)
        val restored = PrekeyBundle.deserialize(bob.bundle.serialize())
        assertArrayEquals(bob.bundle.ikSignPub, restored.ikSignPub)
        assertArrayEquals(bob.bundle.ikDhPub, restored.ikDhPub)
        assertArrayEquals(bob.bundle.ikDhSig, restored.ikDhSig)
        assertEquals(bob.bundle.spkId, restored.spkId)
        assertArrayEquals(bob.bundle.spkPub, restored.spkPub)
        assertArrayEquals(bob.bundle.spkSig, restored.spkSig)
        assertEquals(bob.bundle.opkId, restored.opkId)
        assertArrayEquals(bob.bundle.opkPub, restored.opkPub)
    }

    // ── 6. Message serialize/deserialize round-trip ──
    @Test
    fun initiationMessageSerializeDeserialize_roundTrip() {
        val bob = setupBob(withOpk = true)
        val alice = setupAlice()
        val init = X3dh.initiator(
            alice.ikDh.private, alice.local, bob.bundle
        ) as X3dhInitiatorResult.Success

        val restored = X3dhInitiationMessage.deserialize(init.message.serialize())
        assertArrayEquals(init.message.ekPub, restored.ekPub)
        assertArrayEquals(init.message.ikDhPub, restored.ikDhPub)
        assertArrayEquals(init.message.ikDhSig, restored.ikDhSig)
        assertEquals(init.message.spkId, restored.spkId)
        assertEquals(init.message.opkId, restored.opkId)
    }

    // ── 7. Tampering de ikDhSig → bundle inválido ──
    @Test
    fun tamperedIkDhSig_bundleRejected() {
        val bob = setupBob(withOpk = true)
        val tamperedSig = bob.bundle.ikDhSig.copyOf().also { it[0] = (it[0] + 1).toByte() }
        val tampered = PrekeyBundle(
            bob.bundle.ikSignPub, bob.bundle.ikDhPub, tamperedSig,
            bob.bundle.spkId, bob.bundle.spkPub, bob.bundle.spkSig,
            bob.bundle.opkId, bob.bundle.opkPub
        )
        val err = BundleVerifier.verify(tampered)
        assertTrue(err is BundleVerificationError.IkDhSignatureInvalid)
    }

    // ── 8. Tampering de spkSig → bundle inválido ──
    @Test
    fun tamperedSpkSig_bundleRejected() {
        val bob = setupBob(withOpk = true)
        val tamperedSig = bob.bundle.spkSig.copyOf().also { it[0] = (it[0] + 1).toByte() }
        val tampered = PrekeyBundle(
            bob.bundle.ikSignPub, bob.bundle.ikDhPub, bob.bundle.ikDhSig,
            bob.bundle.spkId, bob.bundle.spkPub, tamperedSig,
            bob.bundle.opkId, bob.bundle.opkPub
        )
        val err = BundleVerifier.verify(tampered)
        assertTrue(err is BundleVerificationError.SpkSignatureInvalid)
    }

    // ── 9. expectedIkSignPub distinto → IkSignKeyMismatch ──
    @Test
    fun wrongExpectedIkSignPub_rejected() {
        val bob = setupBob(withOpk = true)
        val other = generateEc()
        val err = BundleVerifier.verify(bob.bundle, other.public.encoded)
        assertTrue(err is BundleVerificationError.IkSignKeyMismatch)
    }

    // ── 10. Responder con ikDhSig tampered → rechazo ──
    @Test
    fun responderTamperedIkDhSig_rejected() {
        val bob = setupBob(withOpk = true)
        val alice = setupAlice()
        val init = X3dh.initiator(
            alice.ikDh.private, alice.local, bob.bundle
        ) as X3dhInitiatorResult.Success

        val tamperedSig = init.message.ikDhSig.copyOf().also { it[0] = (it[0] + 1).toByte() }
        val tamperedMsg = X3dhInitiationMessage(
            init.message.ekPub, init.message.ikDhPub, tamperedSig,
            init.message.spkId, init.message.opkId
        )

        val result = X3dh.responder(
            bob.ikDh.private, bob.spk.private, bob.opk!!.private,
            tamperedMsg, alice.ikSign.public.encoded
        )
        assertTrue(result is X3dhResult.Error)
        assertTrue((result as X3dhResult.Error).reason is X3dhError.IkDhSignatureInvalid)
    }

    // ── 11. Responder sin OPK cuando el msg la requiere → MissingOpk ──
    @Test
    fun responderMissingOpk_rejected() {
        val bob = setupBob(withOpk = true)
        val alice = setupAlice()
        val init = X3dh.initiator(
            alice.ikDh.private, alice.local, bob.bundle
        ) as X3dhInitiatorResult.Success

        val result = X3dh.responder(
            bob.ikDh.private, bob.spk.private, null,
            init.message, alice.ikSign.public.encoded
        )
        assertTrue(result is X3dhResult.Error)
        assertTrue((result as X3dhResult.Error).reason is X3dhError.MissingOpk)
    }

    // ── 12. Bundle truncado → excepción en deserialize ──
    @Test
    fun bundleDeserialize_truncated_throws() {
        val bob = setupBob(withOpk = true)
        val bytes = bob.bundle.serialize()
        val truncated = bytes.copyOfRange(0, bytes.size - 10)
        assertThrows(Exception::class.java) { PrekeyBundle.deserialize(truncated) }
    }

    // ── 13. Message truncado → excepción en deserialize ──
    @Test
    fun initiationMessageDeserialize_truncated_throws() {
        val bob = setupBob(withOpk = true)
        val alice = setupAlice()
        val init = X3dh.initiator(
            alice.ikDh.private, alice.local, bob.bundle
        ) as X3dhInitiatorResult.Success
        val bytes = init.message.serialize()
        val truncated = bytes.copyOfRange(0, bytes.size - 5)
        assertThrows(Exception::class.java) { X3dhInitiationMessage.deserialize(truncated) }
    }

    // ── 14. Bundle con opkId sin opkPub → constructor rechaza ──
    @Test
    fun bundleOpkMismatch_constructorRejects() {
        val bob = setupBob(withOpk = true)
        assertThrows(IllegalArgumentException::class.java) {
            PrekeyBundle(
                bob.bundle.ikSignPub, bob.bundle.ikDhPub, bob.bundle.ikDhSig,
                bob.bundle.spkId, bob.bundle.spkPub, bob.bundle.spkSig,
                opkId = "opk-1", opkPub = null
            )
        }
    }

    // ── 15. SignedPrekeyGenerator: firma verificable con la ik_sign_pub ──
    @Test
    fun signedPrekeyGenerator_producesVerifiableSignature() {
        val ikSign = generateEc()
        val spk = SignedPrekeyGenerator.generate("spk-test-1", ikSign.private)
        assertEquals("spk-test-1", spk.spkId)

        // Verificar firma contra la pública de signing
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initVerify(ikSign.public)
        sig.update(spk.keyPair.public.encoded)
        assertTrue("spkSig no verifica con ikSign.public", sig.verify(spk.signature))
    }

    // ── 16. SignedPrekeyGenerator: SPK generada → bundle válido → handshake OK ──
    @Test
    fun signedPrekeyGenerator_endToEndHandshakeWithGeneratedSpk() {
        val bobIkDh = generateEc()
        val bobIkSign = generateEc()
        val bobSpk = SignedPrekeyGenerator.generate("spk-gen-1", bobIkSign.private)
        val bobIkDhSig = sign(bobIkDh.public.encoded, bobIkSign.private)

        val bundle = PrekeyBundle(
            ikSignPub = bobIkSign.public.encoded,
            ikDhPub = bobIkDh.public.encoded,
            ikDhSig = bobIkDhSig,
            spkId = bobSpk.spkId,
            spkPub = bobSpk.keyPair.public.encoded,
            spkSig = bobSpk.signature,
            opkId = null,
            opkPub = null
        )

        // BundleVerifier debe aceptarlo
        assertEquals(null, BundleVerifier.verify(bundle))

        val alice = setupAlice()
        val init = X3dh.initiator(
            alice.ikDh.private, alice.local, bundle
        ) as X3dhInitiatorResult.Success

        val resp = X3dh.responder(
            bobIkDh.private, bobSpk.keyPair.private, null,
            init.message, alice.ikSign.public.encoded
        ) as X3dhResult.Success

        assertArrayEquals(init.sessionKey, resp.sessionKey)
    }

    // ── 17. OneTimePrekeyGenerator: pool con count exacto, IDs y claves únicos ──
    @Test
    fun oneTimePrekeyGenerator_producesUniquePool() {
        val pool = OneTimePrekeyGenerator.generate(50)
        assertEquals(50, pool.size)

        val ids = pool.map { it.opkId }.toSet()
        assertEquals("IDs duplicados", 50, ids.size)

        val pubkeys = pool.map { it.keyPair.public.encoded.toList() }.toSet()
        assertEquals("pubkeys duplicadas", 50, pubkeys.size)
    }

    // ── 18. OneTimePrekeyGenerator: count inválido rechazado ──
    @Test
    fun oneTimePrekeyGenerator_zeroCountRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            OneTimePrekeyGenerator.generate(0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            OneTimePrekeyGenerator.generate(-1)
        }
    }
}
