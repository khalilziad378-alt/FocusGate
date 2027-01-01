package com.focusgate.app

import com.focusgate.app.ForegroundTime.Companion.PAUSED
import com.focusgate.app.ForegroundTime.Companion.RESUMED
import com.focusgate.app.ForegroundTime.Companion.SCREEN_OFF
import com.focusgate.app.ForegroundTime.Companion.STARTUP
import com.focusgate.app.ForegroundTime.Companion.STOPPED
import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundTimeTest {
    private class Timeline(from: Long, private val now: Long) {
        private val counter = ForegroundTime("app", from)

        fun event(type: Int, time: Long, activity: String = "Main", pkg: String = "app") =
            apply { counter.add(type, time, pkg, activity) }

        fun total(at: Long = now) = counter.total(at)
    }

    @Test
    fun timeBeforeMidnightIsNotCounted() {
        val day = Timeline(1_000L, 10_000L)
            .event(RESUMED, 400L).event(PAUSED, 1_500L)
            .event(RESUMED, 2_000L).event(PAUSED, 2_300L)
        assertEquals(800L, day.total())
    }

    @Test
    fun appStillOpenIsCountedUntilNow() {
        assertEquals(3_000L, Timeline(0L, 10_000L).event(RESUMED, 7_000L).total())
    }

    @Test
    fun changingScreensInsideTheAppIsNotCountedTwice() {
        val day = Timeline(0L, 10_000L)
            .event(RESUMED, 1_000L, "A").event(PAUSED, 2_000L, "A")
            .event(RESUMED, 2_000L, "B").event(STOPPED, 2_100L, "A")
            .event(PAUSED, 3_000L, "B")
        assertEquals(2_000L, day.total())
    }

    @Test
    fun laterBatchesAddOnlyNewTimeEvenWhenTheLastEventIsReadAgain() {
        val day = Timeline(0L, 10_000L).event(RESUMED, 1_000L)
        assertEquals(4_000L, day.total(5_000L))
        day.event(PAUSED, 6_000L)
        assertEquals(5_000L, day.total(7_000L))
        day.event(PAUSED, 6_000L) // Read again by the overlap.
        assertEquals(5_000L, day.total(9_000L))
    }

    @Test
    fun screenOffEndsTheInterval() {
        val day = Timeline(0L, 10_000L)
            .event(RESUMED, 1_000L).event(SCREEN_OFF, 2_000L, pkg = "android")
            .event(PAUSED, 2_005L)
        assertEquals(1_000L, day.total())
    }

    @Test
    fun intervalCutByShutdownAndOtherAppsAreNotCounted() {
        val day = Timeline(0L, 10_000L)
            .event(RESUMED, 1_000L).event(STARTUP, 8_000L, pkg = "android")
            .event(RESUMED, 8_500L, pkg = "other").event(PAUSED, 9_000L, pkg = "other")
        assertEquals(0L, day.total())
    }

    @Test
    fun replayingTheWholeOverlapDoesNotDoubleCountAnInterval() {
        val day = Timeline(0L, 10_000L).event(RESUMED, 1_000L)
        assertEquals(4_000L, day.total(5_000L))

        // The next UsageEvents query intentionally starts before its previous
        // cursor. Both events are repeated and must be applied only once.
        day.event(RESUMED, 1_000L).event(PAUSED, 6_000L)
        assertEquals(5_000L, day.total(7_000L))
    }
}
