package com.focusgate.app

/**
 * In Commitment mode, an ordinary exit is allowed only when the session's
 * configured end time has actually been reached.
 */
internal object StrictExitPolicy {
    fun canEndNormally(sessionEndAtMs: Long, nowMs: Long): Boolean =
        sessionEndAtMs > 0L && nowMs >= sessionEndAtMs
}
