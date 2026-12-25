package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageLimitPolicyTest {
    @Test
    fun launchTrackingRequiresTheFeatureToBeEnabled() {
        assertFalse(UsageLimitPolicy.shouldRecordLaunch(featureEnabled = false, launchesPerDay = 3))
    }

    @Test
    fun launchTrackingRequiresAnExplicitPositiveLimit() {
        assertFalse(UsageLimitPolicy.shouldRecordLaunch(featureEnabled = true, launchesPerDay = 0))
        assertFalse(UsageLimitPolicy.shouldRecordLaunch(featureEnabled = true, launchesPerDay = -1))
        assertTrue(UsageLimitPolicy.shouldRecordLaunch(featureEnabled = true, launchesPerDay = 1))
    }

    @Test
    fun theConfiguredLaunchCountIsAllowedAndTheNextLaunchExceedsIt() {
        assertFalse(UsageLimitPolicy.isLaunchLimitReached(launchesToday = 2, launchesPerDay = 2))
        assertTrue(UsageLimitPolicy.isLaunchLimitReached(launchesToday = 3, launchesPerDay = 2))
        assertFalse(UsageLimitPolicy.isLaunchLimitReached(launchesToday = 100, launchesPerDay = 0))
    }

    @Test
    fun nextLaunchCountSaturatesAtOneOverTheQuota() {
        assertEquals(1, UsageLimitPolicy.nextLaunchCount(0, 3))
        assertEquals(3, UsageLimitPolicy.nextLaunchCount(2, 3))
        assertEquals(4, UsageLimitPolicy.nextLaunchCount(3, 3))
        assertEquals(4, UsageLimitPolicy.nextLaunchCount(Int.MAX_VALUE, 3))
        assertEquals(1, UsageLimitPolicy.nextLaunchCount(-20, 3))
        assertEquals(0, UsageLimitPolicy.nextLaunchCount(10, 0))
    }
}
