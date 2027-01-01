package com.focusgate.app

import java.io.Closeable
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsDispatcherTest {
    private fun CountDownLatch.ok() = assertTrue(await(5, TimeUnit.SECONDS))

    private fun dispatcher(
        onFailure: () -> Unit = {},
        write: (ByteArray) -> Unit = {}
    ) = DnsDispatcher(write, onFailure)

    private fun DnsDispatcher.finish() {
        close()
        assertTrue(awaitTermination(5_000))
    }

    @Test
    fun floodIsBoundedToTwoThreadsAndSixteenQueuedPackets() {
        val started = CountDownLatch(2)
        val release = CountDownLatch(1)
        val done = CountDownLatch(18)
        val threads = Collections.synchronizedSet(HashSet<Thread>())
        val running = AtomicInteger()
        val maximum = AtomicInteger()
        val subject = dispatcher()
        val accepted = (1..500).count {
            subject.submit(byteArrayOf(1), 1) { _, _ ->
                threads.add(Thread.currentThread())
                val now = running.incrementAndGet()
                synchronized(maximum) { if (now > maximum.get()) maximum.set(now) }
                started.countDown()
                release.await()
                running.decrementAndGet()
                done.countDown()
                null
            }
        }
        started.ok()
        assertEquals(18, accepted)
        release.countDown()
        done.ok()
        assertEquals(2, maximum.get())
        assertEquals(2, threads.size)
        assertFalse(threads.contains(Thread.currentThread()))
        subject.finish()
    }

    @Test
    fun queuedPacketKeepsItsBytesWhenReadBufferIsReused() {
        val release = CountDownLatch(1)
        val written = CountDownLatch(1)
        var result = ByteArray(0)
        val subject = dispatcher { result = it; written.countDown() }
        val buffer = byteArrayOf(1, 2, 3, 99)
        subject.submit(buffer, 3) { packet, _ -> release.await(); packet }
        buffer.fill(0)
        release.countDown()
        written.ok()
        assertArrayEquals(byteArrayOf(1, 2, 3), result)
        subject.finish()
    }

    @Test
    fun writesNeverOverlap() {
        val inside = AtomicInteger()
        val overlaps = AtomicInteger()
        val written = CountDownLatch(16)
        val subject = dispatcher {
            if (inside.incrementAndGet() > 1) overlaps.incrementAndGet()
            Thread.sleep(2) // Widens the window in which an unlocked write would overlap.
            inside.decrementAndGet()
            written.countDown()
        }
        repeat(16) { subject.submit(byteArrayOf(it.toByte()), 1) { p, _ -> p } }
        written.ok()
        assertEquals(0, overlaps.get())
        subject.finish()
    }

    @Test
    fun closeDropsQueuedWorkAndLateResponses() {
        val started = CountDownLatch(2)
        val release = CountDownLatch(1)
        val writes = AtomicInteger()
        val handled = AtomicInteger()
        val subject = dispatcher { writes.incrementAndGet() }
        repeat(10) {
            subject.submit(byteArrayOf(1), 1) { p, _ ->
                handled.incrementAndGet()
                started.countDown()
                // Simulates work that ignores interrupt, like a socket receive.
                while (true) {
                    try { release.await(); break } catch (_: InterruptedException) {}
                }
                p
            }
        }
        started.ok()
        subject.close()
        assertFalse(subject.submit(byteArrayOf(1), 1) { p, _ -> p })
        release.countDown()
        assertTrue(subject.awaitTermination(5_000))
        assertEquals(2, handled.get())
        assertEquals(0, writes.get())
    }

    @Test
    fun closeUnblocksTrackedResourceAndRejectsLaterOnes() {
        val tracked = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val subject = dispatcher()
        subject.submit(byteArrayOf(1), 1) { _, _ ->
            subject.track(Closeable { closed.countDown() })
            tracked.countDown()
            while (closed.count > 0) {
                try { closed.await() } catch (_: InterruptedException) {}
            }
            null
        }
        tracked.ok()
        subject.finish()
        closed.ok()
        val late = AtomicInteger()
        assertFalse(subject.track(Closeable { late.incrementAndGet() }))
        assertEquals(1, late.get())
    }

    @Test
    fun handlerAndWriteErrorsDoNotStopOtherQueries() {
        val failures = AtomicInteger()
        val written = CountDownLatch(1)
        val failed = CountDownLatch(1)
        val subject = dispatcher(onFailure = { failures.incrementAndGet(); failed.countDown() }) {
            if (it[0] == 1.toByte()) error("write failed")
            written.countDown()
        }
        subject.submit(byteArrayOf(0), 1) { _, _ -> error("handler failed") }
        subject.submit(byteArrayOf(1), 1) { p, _ -> p }
        subject.submit(byteArrayOf(2), 1) { p, _ -> p }
        written.ok()
        failed.ok()
        subject.finish()
        assertEquals(1, failures.get())
    }

    @Test
    fun repeatedSessionsLeaveNoWorkerThreads() {
        val threads = Collections.synchronizedSet(HashSet<Thread>())
        repeat(50) {
            val done = CountDownLatch(1)
            val subject = dispatcher()
            subject.submit(byteArrayOf(1), 1) { _, _ ->
                threads.add(Thread.currentThread()); done.countDown(); null
            }
            done.ok()
            subject.finish()
            subject.close() // Closing twice is safe.
        }
        threads.forEach { it.join(5_000); assertFalse(it.isAlive) }
    }
}
