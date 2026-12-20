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
    fun commitmentSessionFailsClosedAfterAccessibilityGracePeriod() {
        assertFalse(
            FocusModePolicy.shouldAbortCommitmentSession(
                FocusModePolicy.MODE_COMMITMENT, false, 5_999L, 6_000L
            )
        )
        assertTrue(
            FocusModePolicy.shouldAbortCommitmentSession(
                FocusModePolicy.MODE_COMMITMENT, false, 6_000L, 6_000L
            )
        )
        assertFalse(
            FocusModePolicy.shouldAbortCommitmentSession(
                FocusModePolicy.MODE_COMMITMENT, true, 20_000L, 6_000L
            )
        )
        assertFalse(
            FocusModePolicy.shouldAbortCommitmentSession(
                FocusModePolicy.MODE_BLOCKING, false, 20_000L, 6_000L
            )
        )
    }

    @Test
    fun scheduledStartIsDeferredWhenAnotherSessionIsActive() {
        assertTrue(FocusModePolicy.canAutoStartScheduledProfile(sessionAlreadyActive = false))
        assertFalse(FocusModePolicy.canAutoStartScheduledProfile(sessionAlreadyActive = true))
    }

    @Test
    fun scheduledStartRequiresVisibleReminderAndSessionChannels() {
        assertTrue(
            FocusModePolicy.notificationSurfacesReady(
                permissionGranted = true,
                appNotificationsEnabled = true,
                reminderChannelImportance = null,
                sessionChannelImportance = null,
                importanceNone = 0
            )
        )
        assertFalse(
            FocusModePolicy.notificationSurfacesReady(
                permissionGranted = true,
                appNotificationsEnabled = true,
                reminderChannelImportance = 0,
                sessionChannelImportance = 2,
                importanceNone = 0
            )
        )
        assertFalse(
            FocusModePolicy.notificationSurfacesReady(
                permissionGranted = true,
                appNotificationsEnabled = true,
                reminderChannelImportance = 3,
                sessionChannelImportance = 0,
                importanceNone = 0
            )
        )
        assertFalse(
            FocusModePolicy.notificationSurfacesReady(
                permissionGranted = false,
                appNotificationsEnabled = true,
                reminderChannelImportance = 3,
                sessionChannelImportance = 2,
                importanceNone = 0
            )
        )
        assertFalse(
            FocusModePolicy.notificationSurfacesReady(
                permissionGranted = true,
                appNotificationsEnabled = false,
                reminderChannelImportance = 3,
                sessionChannelImportance = 2,
                importanceNone = 0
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
