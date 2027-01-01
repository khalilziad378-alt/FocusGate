package com.focusgate.app

import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Counters belonging to one VPN session. */
internal class DnsStats {
    val queries = AtomicLong()
    val blocked = AtomicLong()
}

/**
 * Lets only the current session write the persisted counters. [save] runs under
 * the lock, so it must not block (SharedPreferences.apply()).
 */
internal class DnsStatsOwner(private val save: (queries: Int, blocked: Int) -> Unit) {
    private var current: DnsStats? = null

    @Synchronized
    fun begin(): DnsStats = DnsStats().also {
        current = it
        save(0, 0)
    }

    /** Same persistence cadence as before: every blocked query and every 4th query. */
    @Synchronized
    fun record(stats: DnsStats, isBlocked: Boolean) {
        val total = stats.queries.incrementAndGet()
        if (isBlocked) stats.blocked.incrementAndGet()
        if (current === stats && (isBlocked || total % 4L == 0L)) persist(stats)
    }

    /** Saves the final snapshot and revokes ownership. */
    @Synchronized
    fun retire(stats: DnsStats) {
        if (current !== stats) return
        persist(stats)
        current = null
    }

    private fun persist(stats: DnsStats) = save(clamp(stats.queries), clamp(stats.blocked))

    private fun clamp(value: AtomicLong) = value.get().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

/** Everything that belongs to one tunnel. Stopping one never touches another. */
internal class DnsSession(
    val dispatcher: DnsDispatcher,
    private val tunnel: Closeable,
    val stats: DnsStats,
    private val owner: DnsStatsOwner
) {
    private val stopped = AtomicBoolean()

    /** Never waits for workers or for an in-progress write. Safe to repeat. */
    fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        dispatcher.close() // No new work or writes; unblocks upstream sockets.
        try { tunnel.close() } catch (_: Exception) {}
        owner.retire(stats)
    }

    fun record(isBlocked: Boolean) {
        if (!stopped.get()) owner.record(stats, isBlocked)
    }
}
