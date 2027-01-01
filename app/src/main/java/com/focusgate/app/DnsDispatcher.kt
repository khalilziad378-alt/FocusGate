package com.focusgate.app

import java.io.Closeable
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Bounded DNS processing for one VPN tunnel session. A new tunnel needs a new
 * instance; a closed instance never accepts or writes anything again.
 *
 * Overload policy: when all workers are busy and the queue is full the packet is
 * dropped (DNS clients retry). The TUN reader never blocks or runs a query.
 *
 * [close] never takes the write lock and never waits. A write that has not passed
 * the closed check by then is refused; one that already passed it may still be
 * running, or about to run, when [close] returns. Closing the tunnel is the
 * owner's job.
 */
internal class DnsDispatcher(
    private val write: (ByteArray) -> Unit,
    private val onWriteFailure: () -> Unit,
    workers: Int = WORKERS,
    queueCapacity: Int = QUEUE_CAPACITY
) : Closeable {
    private val writeLock = Any()
    private val resources = HashSet<Closeable>()

    private val closed = AtomicBoolean()
    val isClosed: Boolean get() = closed.get()

    private val threadNumber = AtomicInteger()
    private val executor = ThreadPoolExecutor(
        workers, workers, 0L, TimeUnit.MILLISECONDS,
        ArrayBlockingQueue<Runnable>(queueCapacity),
        ThreadFactory { task ->
            Thread(task, "FocusGate-DNS-worker-${threadNumber.incrementAndGet()}")
                .apply { isDaemon = true }
        },
        ThreadPoolExecutor.AbortPolicy()
    )

    /** Copies the packet before returning. Returns false if it was not accepted. */
    fun submit(buffer: ByteArray, length: Int, handler: (ByteArray, Int) -> ByteArray?): Boolean {
        if (isClosed) return false
        val packet = buffer.copyOf(length)
        return try {
            executor.execute { process(packet, handler) }
            true
        } catch (_: RejectedExecutionException) {
            false
        }
    }

    private fun process(packet: ByteArray, handler: (ByteArray, Int) -> ByteArray?) {
        if (isClosed) return
        val response = try {
            handler(packet, packet.size)
        } catch (_: Exception) {
            null // One bad query must not affect the others.
        } ?: return

        val failed = synchronized(writeLock) {
            if (isClosed) return
            try {
                write(response)
                false
            } catch (_: Exception) {
                true
            }
        }
        if (failed) onWriteFailure()
    }

    /**
     * Registers a blocking resource (the upstream socket) so that [close] can
     * unblock it. Returns false, and closes it, if this session already ended.
     */
    fun track(resource: Closeable): Boolean {
        synchronized(resources) {
            if (!isClosed) {
                resources.add(resource)
                return true
            }
        }
        closeQuietly(resource)
        return false
    }

    fun untrack(resource: Closeable) {
        synchronized(resources) { resources.remove(resource) }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        executor.shutdownNow() // Also discards queued packets.
        val active = synchronized(resources) {
            resources.toList().also { resources.clear() }
        }
        // Interrupt does not unblock DatagramSocket.receive(); closing does.
        active.forEach(::closeQuietly)
    }

    /** For tests. Never called on the main thread. */
    fun awaitTermination(timeoutMillis: Long): Boolean =
        executor.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS)

    private fun closeQuietly(resource: Closeable) {
        try { resource.close() } catch (_: Exception) {}
    }

    companion object {
        const val WORKERS = 2
        const val QUEUE_CAPACITY = 16
    }
}
