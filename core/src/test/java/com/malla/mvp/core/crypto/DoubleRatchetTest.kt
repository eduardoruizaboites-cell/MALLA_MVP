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
}
