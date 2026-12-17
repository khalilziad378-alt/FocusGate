package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommitmentUsageTrackerTest {
    @Test
    fun tracksForegroundDurationAndSwitchesPackages() {
        val tracker = CommitmentUsageTracker()
        assertNull(tracker.switchTo("com.example.reader", 1_000L))
        val first = tracker.switchTo("com.example.notes", 11_000L)
        assertEquals(10_000L, first?.elapsedMillis)
        assertEquals("com.example.reader", first?.packageName)
        val second = tracker.stop(16_000L)
        assertEquals(5_000L, second?.elapsedMillis)
        assertEquals("com.example.notes", second?.packageName)
        assertNull(tracker.activePackage())
    }

    @Test
    fun repeatedForegroundEventsDoNotLoseElapsedTime() {
        val tracker = CommitmentUsageTracker()
        tracker.switchTo("com.example.reader", 10_000L)
        val first = tracker.switchTo("com.example.reader", 14_000L)
        val second = tracker.checkpoint(19_000L)
        assertEquals(4_000L, first?.elapsedMillis)
        assertEquals(5_000L, second?.elapsedMillis)
        assertEquals("com.example.reader", tracker.activePackage())
    }

    @Test
    fun resetStartsANewSessionWithoutCarryingOldForegroundInterval() {
        val tracker = CommitmentUsageTracker()
        tracker.switchTo("com.example.reader", 1_000L)
        tracker.checkpoint(6_000L)

        tracker.reset()
        assertNull(tracker.activePackage())

        assertNull(tracker.switchTo("com.example.notes", 20_000L))
        val nextDelta = tracker.checkpoint(25_000L)
        assertEquals("com.example.notes", nextDelta?.packageName)
        assertEquals(5_000L, nextDelta?.elapsedMillis)
    }

    @Test
    fun negativeClockDeltaIsIgnored() {
        val tracker = CommitmentUsageTracker()
        tracker.switchTo("com.example.reader", 20_000L)
        assertNull(tracker.checkpoint(18_000L))
        assertEquals("com.example.reader", tracker.activePackage())
    }
}

class CommitmentUsagePolicyTest {
    @Test
    fun quotaTriggersAtOneHourAndNotBefore() {
        val limit = CommitmentUsagePolicy.DEFAULT_LIMIT_MILLIS
        assertFalse(CommitmentUsagePolicy.isLimitReached(limit - 1L))
        assertTrue(CommitmentUsagePolicy.isLimitReached(limit))
        assertTrue(CommitmentUsagePolicy.isLimitReached(limit + 10_000L))
    }

    @Test
    fun remainingTimeNeverBecomesNegative() {
        val limit = CommitmentUsagePolicy.DEFAULT_LIMIT_MILLIS
        assertEquals(limit, CommitmentUsagePolicy.remainingMillis(0L))
        assertEquals(1_000L, CommitmentUsagePolicy.remainingMillis(limit - 1_000L))
        assertEquals(0L, CommitmentUsagePolicy.remainingMillis(limit + 5L))
    }

    @Test
    fun phoneSmsAndSystemAppsAreExcludedFromQuota() {
        val result = CommitmentUsagePolicy.timeLimitedPackages(
            selectedOptionalApps = setOf(
                "com.example.reader",
                "com.android.dialer",
                "com.example.messaging",
                "com.example.sms",
                "com.android.settings"
            ),
            installedWhatsAppPackages = setOf("com.whatsapp"),
            essentialPackages = setOf("com.android.settings"),
            phonePackage = "com.android.dialer",
            messagingPackage = "com.example.messaging",
            smsPackage = "com.example.sms"
        )
        assertEquals(setOf("com.example.reader", "com.whatsapp"), result)
    }
}
