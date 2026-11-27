package com.malla.mvp.core.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DoubleRatchetTest {

    private val sharedSecret = ByteArray(32) { it.toByte() }

    @Test
    fun sameInput_differentCiphertext() {
        val alice = DoubleRatchet.initialize(sharedSecret, "bob", isInitiator = true)
        assertNotEquals(alice.encrypt("hola"), alice.encrypt("hola"))
    }

    @Test
    fun roundTrip_sequential() {
        val alice = DoubleRatchet.initialize(sharedSecret, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(sharedSecret, "alice", isInitiator = false)
        repeat(10) { i ->
            val plain = "msg-$i"
            assertEquals(plain, bob.decrypt(alice.encrypt(plain)))
        }
    }

    @Test
    fun bidirectional_alternating() {
        val alice = DoubleRatchet.initialize(sharedSecret, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(sharedSecret, "alice", isInitiator = false)
        assertEquals("a1", bob.decrypt(alice.encrypt("a1")))
        assertEquals("a2", bob.decrypt(alice.encrypt("a2")))
        assertEquals("b1", alice.decrypt(bob.encrypt("b1")))
        assertEquals("a3", bob.decrypt(alice.encrypt("a3")))
        assertEquals("b2", alice.decrypt(bob.encrypt("b2")))
    }

    @Test
    fun replay_fails() {
        val alice = DoubleRatchet.initialize(sharedSecret, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(sharedSecret, "alice", isInitiator = false)
        val ct = alice.encrypt("hola")
        assertEquals("hola", bob.decrypt(ct))
        assertThrows(IllegalStateException::class.java) { bob.decrypt(ct) }
    }

    @Test
    fun outOfOrder_withinWindow_succeeds() {
        val alice = DoubleRatchet.initialize(sharedSecret, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(sharedSecret, "alice", isInitiator = false)
        val c0 = alice.encrypt("m0")
        val c1 = alice.encrypt("m1")
        val c2 = alice.encrypt("m2")
        assertEquals("m2", bob.decrypt(c2))
        assertEquals("m0", bob.decrypt(c0))
        assertEquals("m1", bob.decrypt(c1))
    }

    @Test
    fun tooFarAhead_fails() {
        val alice = DoubleRatchet.initialize(sharedSecret, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(sharedSecret, "alice", isInitiator = false)
        repeat(1001) { alice.encrypt("x") }
        val ct = alice.encrypt("y")
        assertThrows(IllegalStateException::class.java) { bob.decrypt(ct) }
    }

    @Test
    fun exportRestore_continues() {
        val alice = DoubleRatchet.initialize(sharedSecret, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(sharedSecret, "alice", isInitiator = false)
        repeat(3) { i ->
            val ct = alice.encrypt("pre-$i")
            assertEquals("pre-$i", bob.decrypt(ct))
        }
        val restored = DoubleRatchet.restoreState(bob.exportState(), "alice")
        assertEquals("post", restored.decrypt(alice.encrypt("post")))
    }

    @Test
    fun differentSharedSecret_fails() {
        val alice = DoubleRatchet.initialize(ByteArray(32) { 1 }, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(ByteArray(32) { 2 }, "alice", isInitiator = false)
        val ct = alice.encrypt("hola")
        assertThrows(Exception::class.java) { bob.decrypt(ct) }
    }

    @Test
    fun rotateDh_singleSide_bothSidesDecrypt() {
        val shared = ByteArray(32) { it.toByte() }
        val alice = DoubleRatchet.initialize(shared, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(shared, "alice", isInitiator = false)
        assertEquals("a1", bob.decrypt(alice.encrypt("a1")))
        assertEquals("b1", alice.decrypt(bob.encrypt("b1")))
        alice.rotateDh()
        assertEquals("a2", bob.decrypt(alice.encrypt("a2")))
        assertEquals("b2", alice.decrypt(bob.encrypt("b2")))
        assertEquals("a3", bob.decrypt(alice.encrypt("a3")))
    }

    @Test
    fun bidirectionalDHRatchet_multipleRounds() {
        val shared = ByteArray(32) { it.toByte() }
        val alice = DoubleRatchet.initialize(shared, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(shared, "alice", isInitiator = false)
        assertEquals("a0", bob.decrypt(alice.encrypt("a0")))
        assertEquals("b0", alice.decrypt(bob.encrypt("b0")))
        repeat(5) { r ->
            alice.rotateDh()
            assertEquals("ar$r", bob.decrypt(alice.encrypt("ar$r")))
            bob.rotateDh()
            assertEquals("br$r", alice.decrypt(bob.encrypt("br$r")))
        }
    }

    @Test
    fun outOfOrderAcrossDhRatchet_withinWindow() {
        val shared = ByteArray(32) { it.toByte() }
        val alice = DoubleRatchet.initialize(shared, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(shared, "alice", isInitiator = false)
        assertEquals("a0", bob.decrypt(alice.encrypt("a0")))
        assertEquals("b0", alice.decrypt(bob.encrypt("b0")))
        alice.rotateDh()
        val c1 = alice.encrypt("m1")
        val c2 = alice.encrypt("m2")
        val c3 = alice.encrypt("m3")
        assertEquals("m3", bob.decrypt(c3))
        assertEquals("m1", bob.decrypt(c1))
        assertEquals("m2", bob.decrypt(c2))
    }

    @Test
    fun replayAfterDhRatchet_oldChain_fails() {
        val shared = ByteArray(32) { it.toByte() }
        val alice = DoubleRatchet.initialize(shared, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(shared, "alice", isInitiator = false)
        val old = alice.encrypt("old")
        assertEquals("old", bob.decrypt(old))
        assertEquals("b0", alice.decrypt(bob.encrypt("b0")))
        alice.rotateDh()
        assertEquals("new", bob.decrypt(alice.encrypt("new")))
        assertThrows(Exception::class.java) { bob.decrypt(old) }
    }

    @Test
    fun exportRestore_afterDhRatchet_continues() {
        val shared = ByteArray(32) { it.toByte() }
        val alice = DoubleRatchet.initialize(shared, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(shared, "alice", isInitiator = false)
        assertEquals("a0", bob.decrypt(alice.encrypt("a0")))
        assertEquals("b0", alice.decrypt(bob.encrypt("b0")))
        alice.rotateDh()
        assertEquals("a1", bob.decrypt(alice.encrypt("a1")))
        val restored = DoubleRatchet.restoreState(bob.exportState(), "alice")
        assertEquals("a2", restored.decrypt(alice.encrypt("a2")))
        assertEquals("b1", alice.decrypt(restored.encrypt("b1")))
    }

    @Test
    fun dhRatchet_skipsOldChainKeysCorrectly() {
        val shared = ByteArray(32) { it.toByte() }
        val alice = DoubleRatchet.initialize(shared, "bob", isInitiator = true)
        val bob = DoubleRatchet.initialize(shared, "alice", isInitiator = false)
        assertEquals("a0", bob.decrypt(alice.encrypt("a0")))
        assertEquals("b0", alice.decrypt(bob.encrypt("b0")))
        val old1 = alice.encrypt("old1")
        val old2 = alice.encrypt("old2")
        val old3 = alice.encrypt("old3")
        alice.rotateDh()
        val newMsg = alice.encrypt("new")
        assertEquals("new", bob.decrypt(newMsg))
        assertEquals("old1", bob.decrypt(old1))
        assertEquals("old2", bob.decrypt(old2))
        assertEquals("old3", bob.decrypt(old3))
    }
}
