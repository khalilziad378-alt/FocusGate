package com.focusgate.app

/**
 * Normal exit from a commitment session has a fresh cooldown per request.
 * The unlock time is never persisted across cancelled dialogs.
 */
internal object StrictExitPolicy {
    const val COOLDOWN_MS = 30_000L

    fun unlockAt(requestedAtMs: Long): Long = requestedAtMs + COOLDOWN_MS

    fun canEndNormally(requestedAtMs: Long, nowMs: Long): Boolean =
        nowMs >= unlockAt(requestedAtMs)
}
