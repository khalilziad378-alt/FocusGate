package com.focusgate.app

import java.io.Closeable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsSessionTest {
    private var saved = -1 to -1
    private val owner = DnsStatsOwner { q, b -> saved = q to b }

    private fun CountDownLatch.ok() = assertTrue(await(5, TimeUnit.SECONDS))

    private fun CountDownLatch.awaitIgnoringInterrupt() {
        while (true) {
            try { await(); return } catch (_: InterruptedException) {}
        }
    }

    private fun session(tunnel: Closeable = Closeable {}, write: (ByteArray) -> Unit = {}) =
        DnsSession(DnsDispatcher(write, {}), tunnel, owner.begin(), owner)

    @Test
    fun stopDoesNotWaitForStuckWriteAndClosingTunnelReleasesIt() {
        val writing = CountDownLatch(1)
        val tunnelClosed = CountDownLatch(1)
        val writes = AtomicInteger()
        val subject = session(Closeable { tunnelClosed.countDown() }) {
            writes.incrementAndGet()
            writing.countDown()
            tunnelClosed.awaitIgnoringInterrupt()
        }
        repeat(2) { subject.dispatcher.submit(byteArrayOf(1), 1) { p, _ -> p } }
        writing.ok()
        val stopped = CountDownLatch(1)
        Thread { subject.stop(); subject.stop(); stopped.countDown() }
            .apply { isDaemon = true }.start()
        stopped.ok() // Fails (times out) if stop waits for the write lock.
        assertTrue(subject.dispatcher.awaitTermination(5_000))
        assertEquals(1, writes.get())
    }

    @Test
    fun noWriteStartsAfterCloseEvenWhileAnotherIsStuck() {
        val writing = CountDownLatch(1)
        val release = CountDownLatch(1)
        val secondReady = CountDownLatch(1)
        val writes = AtomicInteger()
        val subject = session {
            writes.incrementAndGet()
            writing.countDown()
            release.awaitIgnoringInterrupt()
        }
        subject.dispatcher.submit(byteArrayOf(1), 1) { p, _ -> p }
        writing.ok()
        subject.dispatcher.submit(byteArrayOf(2), 1) { p, _ -> secondReady.countDown(); p }
        secondReady.ok()
        subject.stop()
        release.countDown()
        assertTrue(subject.dispatcher.awaitTermination(5_000))
        assertEquals(1, writes.get())
    }

    @Test
    fun oldSlowQueryCannotChangeNewSessionStats() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val a = session()
        a.dispatcher.submit(byteArrayOf(1), 1) { _, _ ->
            started.countDown()
            release.awaitIgnoringInterrupt()
            a.record(true)
            null
        }
        started.ok()
        a.stop()
        val b = session()
        b.record(true)
        release.countDown()
        assertTrue(a.dispatcher.awaitTermination(5_000))
        assertEquals(1 to 1, saved)
        assertEquals(1L, b.stats.queries.get())
        assertEquals(1L, b.stats.blocked.get())
        b.stop()
    }

    @Test
    fun stoppingOldSessionAfterNewOneStartsChangesNothingInNewOne() {
        val newTunnelClosed = AtomicInteger()
        val a = session()
        a.record(true)
        val b = session(Closeable { newTunnelClosed.incrementAndGet() })
        a.stop()
        assertEquals(0 to 0, saved)
        assertFalse(b.dispatcher.isClosed)
        assertEquals(0, newTunnelClosed.get())
        b.stop()
    }

    @Test
    fun normalStopKeepsFinalSnapshot() {
        val subject = session()
        repeat(3) { subject.record(false) }
        assertEquals(0 to 0, saved)
        subject.stop()
        assertEquals(3 to 0, saved)
    }

    @Test
    fun repeatedStopClosesTheTunnelExactlyOnce() {
        val closes = AtomicInteger()
        val subject = session(Closeable { closes.incrementAndGet() })
        subject.stop()
        subject.stop()
        assertEquals(1, closes.get())
    }
}
