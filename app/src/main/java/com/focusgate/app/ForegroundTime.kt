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
    private data class EventKey(
        val type: Int,
        val time: Long,
        val packageName: String?,
        val activity: String?
    )

    private val recentEvents = LinkedHashSet<EventKey>()
    private var newestEventTime = Long.MIN_VALUE
    private val resumed = HashSet<String>()
    private var since = 0L
    private var closed = 0L

    fun add(type: Int, time: Long, eventPackage: String?, activity: String?) {
        // UsageLimitManager intentionally re-reads a short overlap to catch late
        // UsageEvents. Deduplicate that overlap so a repeated RESUMED/PAUSED pair
        // cannot charge the same foreground interval twice.
        val key = EventKey(type, time, eventPackage, activity)
        if (!recentEvents.add(key)) return
        newestEventTime = maxOf(newestEventTime, time)
        val cutoff = newestEventTime - DEDUPE_WINDOW_MS
        recentEvents.removeAll { it.time < cutoff }
        while (recentEvents.size > MAX_DEDUPE_EVENTS) {
            recentEvents.remove(recentEvents.first())
        }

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
        private const val DEDUPE_WINDOW_MS = 60_000L
        private const val MAX_DEDUPE_EVENTS = 512
    }
}
