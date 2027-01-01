package com.focusgate.app

/**
 * Adds up how long one app has been in front since [from], fed with usage events
 * in time order. Events may be fed in several batches. Aggregated daily buckets
 * do not start at midnight, so they can include the previous day.
 */
internal class ForegroundTime(
    private val packageName: String,
    val from: Long
) {
    private val resumed = HashSet<String>()
    private var since = 0L
    private var closed = 0L

    fun add(type: Int, time: Long, eventPackage: String?, activity: String?) {
        when (type) {
            SCREEN_OFF, SHUTDOWN -> {
                if (resumed.isNotEmpty()) closed += inWindow(since, time)
                resumed.clear()
            }
            // The phone went down without saying when: drop the open interval.
            STARTUP -> resumed.clear()
            RESUMED -> if (eventPackage == packageName) {
                if (resumed.isEmpty()) since = time
                resumed.add(activity.orEmpty())
            }
            PAUSED, STOPPED -> if (eventPackage == packageName &&
                resumed.remove(activity.orEmpty()) && resumed.isEmpty()
            ) {
                closed += inWindow(since, time)
            }
        }
    }

    fun total(now: Long): Long = closed + if (resumed.isEmpty()) 0L else inWindow(since, now)

    private fun inWindow(start: Long, end: Long): Long =
        (end - maxOf(start, from)).coerceAtLeast(0L)

    companion object {
        // Values of android.app.usage.UsageEvents.Event, repeated for JVM tests.
        const val RESUMED = 1
        const val PAUSED = 2
        const val SCREEN_OFF = 16
        const val STOPPED = 23
        const val SHUTDOWN = 26
        const val STARTUP = 27
    }
}
