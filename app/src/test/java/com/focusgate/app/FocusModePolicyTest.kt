package com.focusgate.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusModePolicyTest {
    @Test
    fun appBlockingIsIndependentFromPomodoroAndHonorsBlockToggle() {
        val now = 10_000L
        val end = 20_000L
        assertFalse(FocusModePolicy.shouldBlockApps("study", end, now, true))
        assertFalse(FocusModePolicy.shouldBlockApps("determined", end, now, false))
        assertTrue(FocusModePolicy.shouldBlockApps("determined", end, now, true))
        assertTrue(FocusModePolicy.shouldBlockApps("strict", end, now, false))
        assertFalse(FocusModePolicy.shouldBlockApps("determined", now, now, true))
    }

    @Test
    fun pomodoroCanRunInsideBlockingButNotCommitment() {
        assertTrue(FocusModePolicy.shouldUsePomodoro("study", true, false))
        assertTrue(FocusModePolicy.shouldUsePomodoro("determined", true, true))
        assertTrue(FocusModePolicy.shouldUsePomodoro("determined", false, true))
        assertFalse(FocusModePolicy.shouldUsePomodoro("determined", true, false))
        assertFalse(FocusModePolicy.shouldUsePomodoro("strict", true, true))
    }

    @Test
    fun commitmentRemainsBlockedWhileInvalidClockIsBeingCleanedUp() {
        assertTrue(
            FocusModePolicy.shouldHoldCommitmentDuringInvalidClock(
                sessionMode = FocusModePolicy.MODE_COMMITMENT,
                sessionStartedAt = 10_000L,
                hasSessionEndMarker = true,
                sessionRemainingMillis = 0L,
                deadlineExpired = false
            )
        )
    }

    @Test
    fun interruptedCommitmentStartupWithoutDeadlineDoesNotKeepAppsBlocked() {
        assertFalse(
            FocusModePolicy.shouldHoldCommitmentDuringInvalidClock(
                sessionMode = FocusModePolicy.MODE_COMMITMENT,
                sessionStartedAt = 10_000L,
                hasSessionEndMarker = false,
                sessionRemainingMillis = 0L,
                deadlineExpired = false
            )
        )
    }

    @Test
    fun invalidClockDoesNotHideCommitmentUiButRealExpiryDoes() {
        val invalidClock = FocusModePolicy.shouldHoldCommitmentDuringInvalidClock(
            sessionMode = FocusModePolicy.MODE_COMMITMENT,
            sessionStartedAt = 10_000L,
            hasSessionEndMarker = true,
            sessionRemainingMillis = 0L,
            deadlineExpired = false
        )
        val expiredClock = FocusModePolicy.shouldHoldCommitmentDuringInvalidClock(
            sessionMode = FocusModePolicy.MODE_COMMITMENT,
            sessionStartedAt = 10_000L,
            hasSessionEndMarker = true,
            sessionRemainingMillis = 0L,
            deadlineExpired = true
        )
        assertTrue(invalidClock)
        assertFalse(expiredClock)
    }

    @Test
    fun commitmentDoesNotRemainBlockedAfterRealDeadlineExpiry() {
        assertFalse(
            FocusModePolicy.shouldHoldCommitmentDuringInvalidClock(
                sessionMode = FocusModePolicy.MODE_COMMITMENT,
                sessionStartedAt = 10_000L,
                hasSessionEndMarker = true,
                sessionRemainingMillis = 0L,
                deadlineExpired = true
            )
        )
        assertFalse(
            FocusModePolicy.shouldHoldCommitmentDuringInvalidClock(
                sessionMode = FocusModePolicy.MODE_COMMITMENT,
                sessionStartedAt = 0L,
                hasSessionEndMarker = true,
                sessionRemainingMillis = 0L,
                deadlineExpired = false
            )
        )
        assertFalse(
            FocusModePolicy.shouldHoldCommitmentDuringInvalidClock(
                sessionMode = FocusModePolicy.MODE_BLOCKING,
                sessionStartedAt = 10_000L,
                hasSessionEndMarker = true,
                sessionRemainingMillis = 0L,
                deadlineExpired = false
            )
        )
    }

    @Test
    fun commitmentSessionFailsClosedAfterAccessibilityGracePeriod() {
        assertFalse(
            FocusModePolicy.shouldAbortCommitmentSession(
                FocusModePolicy.MODE_COMMITMENT, 1L, false, 5_999L, 6_000L
            )
        )
        assertTrue(
            FocusModePolicy.shouldAbortCommitmentSession(
                FocusModePolicy.MODE_COMMITMENT, 1L, false, 6_000L, 6_000L
            )
        )
        assertFalse(
            FocusModePolicy.shouldAbortCommitmentSession(
                FocusModePolicy.MODE_COMMITMENT, 1L, true, 20_000L, 6_000L
            )
        )
        assertFalse(
            FocusModePolicy.shouldAbortCommitmentSession(
                FocusModePolicy.MODE_BLOCKING, 1L, false, 20_000L, 6_000L
            )
        )
    }

    @Test
    fun elapsedCommitmentSessionCompletesEvenIfAccessibilityIsUnavailable() {
        assertFalse(
            FocusModePolicy.shouldAbortCommitmentSession(
                sessionMode = FocusModePolicy.MODE_COMMITMENT,
                sessionRemainingMillis = 0L,
                accessibilityReady = false,
                unavailableDurationMillis = 30_000L,
                gracePeriodMillis = 6_000L
            )
        )
    }

    @Test
    fun notificationListenerPlatformSupportFollowsAndroidQLowRamLimit() {
        assertFalse(FocusModePolicy.notificationListenerPlatformSupported(29, true))
        assertTrue(FocusModePolicy.notificationListenerPlatformSupported(29, false))
        assertTrue(FocusModePolicy.notificationListenerPlatformSupported(30, true))
    }

    @Test
    fun scheduledStartIsDeferredWhenAnotherSessionIsActive() {
        assertTrue(FocusModePolicy.canAutoStartScheduledProfile(sessionAlreadyActive = false))
        assertFalse(FocusModePolicy.canAutoStartScheduledProfile(sessionAlreadyActive = true))
    }

    @Test
    fun autoStartChecksSessionChannelButFallbackReminderChecksItsOwnChannel() {
        val none = 0
        val sessionChannelReady = FocusModePolicy.notificationChannelReady(
            permissionGranted = true,
            appNotificationsEnabled = true,
            channelImportance = none,
            importanceNone = none
        )
        val reminderChannelReady = FocusModePolicy.notificationChannelReady(
            permissionGranted = true,
            appNotificationsEnabled = true,
            channelImportance = 2,
            importanceNone = none
        )

        assertFalse("A disabled session channel must prevent automatic start", sessionChannelReady)
        assertTrue("An enabled reminder channel can still deliver the fallback reminder", reminderChannelReady)
        assertTrue(
            FocusModePolicy.notificationChannelReady(
                permissionGranted = true,
                appNotificationsEnabled = true,
                channelImportance = null,
                importanceNone = none
            )
        )
        assertFalse(
            FocusModePolicy.notificationChannelReady(
                permissionGranted = false,
                appNotificationsEnabled = true,
                channelImportance = 2,
                importanceNone = none
            )
        )
        assertFalse(
            FocusModePolicy.notificationChannelReady(
                permissionGranted = true,
                appNotificationsEnabled = false,
                channelImportance = 2,
                importanceNone = none
            )
        )
    }

    @Test
    fun websiteAndNotificationReadinessAreExplicit() {
        assertTrue(FocusModePolicy.websitesReady(false, 0, false))
        assertFalse(FocusModePolicy.websitesReady(true, 0, true))
        assertFalse(FocusModePolicy.websitesReady(true, 2, false))
        assertTrue(FocusModePolicy.websitesReady(true, 2, true))
        assertTrue(FocusModePolicy.notificationsReady(false, false))
        assertFalse(FocusModePolicy.notificationsReady(true, false))
        assertTrue(FocusModePolicy.notificationsReady(true, true))
    }
}
