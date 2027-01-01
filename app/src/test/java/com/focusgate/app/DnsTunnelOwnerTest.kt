package com.focusgate.app

import java.io.Closeable
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DnsTunnelOwnerTest {
    private var saved: Pair<Int, Int>? = null
    private val stats = DnsStatsOwner { q, b -> saved = q to b }
    private val subject = DnsTunnelOwner()

    private class FakeTunnel : Closeable {
        val closes = AtomicInteger()
        override fun close() {
            closes.incrementAndGet()
        }
    }

    private fun dispatcher() = DnsDispatcher({}, {})

    @Test
    fun failureAfterTunnelExistsButBeforeSessionClosesTunnel() {
        val tunnel = FakeTunnel()
        try {
            subject.open(tunnel, stats) { throw IllegalStateException("init") }
            fail("open must rethrow")
        } catch (_: IllegalStateException) {
        }
        assertEquals(1, tunnel.closes.get())
        assertFalse(subject.isOpen)
        assertNull(subject.session)
        assertNull(saved)
        subject.close()
        assertEquals(1, tunnel.closes.get())
    }

    @Test
    fun failureAfterDispatcherExistsClosesDispatcherAndTunnel() {
        val tunnel = FakeTunnel()
        val created = dispatcher()
        val failingStats = DnsStatsOwner { _, _ -> error("save failed") }
        try {
            subject.open(tunnel, failingStats) { created }
            fail("open must rethrow")
        } catch (_: IllegalStateException) {
        }
        assertTrue(created.isClosed)
        assertEquals(1, tunnel.closes.get())
        assertFalse(subject.isOpen)
    }

    @Test
    fun closeStopsSessionOnceAndKeepsFinalSnapshot() {
        val tunnel = FakeTunnel()
        val session = subject.open(tunnel, stats, ::dispatcher)
        session.record(false)
        subject.close()
        subject.close()
        assertTrue(session.dispatcher.isClosed)
        assertEquals(1, tunnel.closes.get())
        assertEquals(1 to 0, saved)
    }

    @Test
    fun lateCleanupOfOldSessionLeavesNewerSessionUntouched() {
        val oldTunnel = FakeTunnel()
        val newTunnel = FakeTunnel()
        val old = subject.open(oldTunnel, stats, ::dispatcher)
        val newer = subject.open(newTunnel, stats, ::dispatcher)
        assertEquals(1, oldTunnel.closes.get())

        assertFalse(subject.closeIfCurrent(old))

        assertSame(newer, subject.session)
        assertFalse(newer.dispatcher.isClosed)
        assertEquals(0, newTunnel.closes.get())
        newer.record(true)
        assertEquals(1 to 1, saved)
        assertTrue(subject.closeIfCurrent(newer))
        assertEquals(1, newTunnel.closes.get())
    }
}
