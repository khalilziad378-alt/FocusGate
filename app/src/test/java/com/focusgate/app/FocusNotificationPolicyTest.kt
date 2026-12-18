package com.focusgate.app

import android.app.Notification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusNotificationPolicyTest {
    private val essential = setOf(
        "com.android.phone",
        "com.android.settings",
        "com.android.cellbroadcastreceiver"
    )

    @Test
    fun snoozedNotificationsAreRecheckedWithinOneMinute() {
        assertEquals(60_000L, FocusNotificationPolicy.snoozeDurationMillis(120_000L))
        assertEquals(45_000L, FocusNotificationPolicy.snoozeDurationMillis(45_000L))
        assertEquals(1L, FocusNotificationPolicy.snoozeDurationMillis(0L))
        assertEquals(1L, FocusNotificationPolicy.snoozeDurationMillis(-10L))
    }

    @Test
    fun disabledOrInactiveFilterKeepsNotifications() {
        assertFalse(policy(enabled = false, active = true, packageName = "com.example.social"))
        assertFalse(policy(enabled = true, active = false, packageName = "com.example.social"))
    }

    @Test
    fun allowListSuppressesOnlyPackagesOutsideSelection() {
        assertTrue(
            FocusNotificationPolicy.shouldSuppress(
                packageName = "com.example.social",
                ownPackage = "com.focusgate.app",
                selectedPackages = setOf("com.example.reader"),
                blockSelectedPackages = false,
                essentialPackages = essential,
                enabled = true,
                sessionActive = true
            )
        )
        assertFalse(
            FocusNotificationPolicy.shouldSuppress(
                packageName = "com.example.reader",
                ownPackage = "com.focusgate.app",
                selectedPackages = setOf("com.example.reader"),
                blockSelectedPackages = false,
                essentialPackages = essential,
                enabled = true,
                sessionActive = true
            )
        )
    }

    @Test
    fun blockListSuppressesOnlySelectedPackages() {
        assertTrue(policy(enabled = true, active = true, packageName = "com.example.social", blockSelected = true))
        assertFalse(policy(enabled = true, active = true, packageName = "com.example.reader", blockSelected = true))
    }

    @Test
    fun alarmAndCallNotificationCategoriesAreNeverSnoozed() {
        assertFalse(
            "Alarm notifications must remain visible even when their app is selected for blocking",
            policy(
                enabled = true,
                active = true,
                packageName = "com.example.social",
                blockSelected = true,
                notificationCategory = Notification.CATEGORY_ALARM
            )
        )
        assertFalse(
            "Call notifications must remain visible even when their app is selected for blocking",
            policy(
                enabled = true,
                active = true,
                packageName = "com.example.social",
                blockSelected = true,
                notificationCategory = Notification.CATEGORY_CALL
            )
        )
        assertFalse(
            "Missed-call notifications must remain visible even when their app is selected for blocking",
            policy(
                enabled = true,
                active = true,
                packageName = "com.example.social",
                blockSelected = true,
                notificationCategory = Notification.CATEGORY_MISSED_CALL
            )
        )
    }

    @Test
    fun essentialAndFocusGateNotificationsAreNeverSuppressed() {
        assertFalse(policy(enabled = true, active = true, packageName = "com.android.phone"))
        assertFalse(policy(enabled = true, active = true, packageName = "com.android.settings"))
        assertFalse(
            "Wireless emergency alerts must not be snoozed",
            policy(enabled = true, active = true, packageName = "com.android.cellbroadcastreceiver")
        )
        assertFalse(policy(enabled = true, active = true, packageName = "com.focusgate.app"))
    }

    private fun policy(
        enabled: Boolean,
        active: Boolean,
        packageName: String,
        blockSelected: Boolean = false,
        notificationCategory: String? = null
    ): Boolean = FocusNotificationPolicy.shouldSuppress(
        packageName = packageName,
        ownPackage = "com.focusgate.app",
        selectedPackages = if (blockSelected) setOf("com.example.social") else setOf("com.example.reader"),
        blockSelectedPackages = blockSelected,
        essentialPackages = essential,
        enabled = enabled,
        sessionActive = active,
        notificationCategory = notificationCategory
    )
}
