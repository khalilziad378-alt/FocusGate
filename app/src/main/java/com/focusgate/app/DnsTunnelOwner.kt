package com.focusgate.app

import java.io.Closeable

/**
 * The single owner of the current tunnel. Until a session exists it closes the
 * tunnel itself; afterwards only through [DnsSession.stop]. Used on the main
 * thread, except that [session] may be read from any thread.
 */
internal class DnsTunnelOwner {
    private var tunnel: Closeable? = null

    @Volatile
    var session: DnsSession? = null
        private set

    val isOpen: Boolean get() = tunnel != null

    /**
     * Takes ownership of [newTunnel] and builds its session. If anything fails,
     * everything created so far is closed and the failure is rethrown.
     */
    fun open(
        newTunnel: Closeable,
        statsOwner: DnsStatsOwner,
        createDispatcher: () -> DnsDispatcher
    ): DnsSession {
        close()
        tunnel = newTunnel
        var dispatcher: DnsDispatcher? = null
        var opened: DnsSession? = null
        try {
            val created = createDispatcher()
            dispatcher = created
            val result = DnsSession(created, newTunnel, statsOwner.begin(), statsOwner)
            session = result
            opened = result
            return result
        } finally {
            if (opened == null) {
                dispatcher?.close()
                close()
            }
        }
    }

    /** Safe to repeat. */
    fun close() {
        val currentSession = session
        val currentTunnel = tunnel
        session = null
        tunnel = null
        if (currentSession != null) {
            currentSession.stop()
        } else {
            try { currentTunnel?.close() } catch (_: Exception) {}
        }
    }

    /** Ignores a late report from a session that is no longer current. */
    fun closeIfCurrent(expected: DnsSession): Boolean {
        if (session !== expected) return false
        close()
        return true
    }
}
