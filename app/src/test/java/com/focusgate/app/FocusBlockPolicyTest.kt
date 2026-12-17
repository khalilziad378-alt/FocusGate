package com.focusgate.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusBlockPolicyTest {
    @Test
    fun studyModeNeverBlocksApps() {
        assertFalse(
            FocusBlockPolicy.shouldBlockForMode(
                mode = "study",
                packageName = "com.example.social",
                ownPackage = "com.focusgate.app",
                allowedPackages = emptySet()
            )
        )
    }

    @Test
    fun allowlistModeBlocksUnselectedAppsAndAllowsSelectedApps() {
        assertTrue(
            FocusBlockPolicy.shouldBlockFromSelection(
                packageName = "com.example.social",
                ownPackage = "com.focusgate.app",
                selectedPackages = setOf("com.example.study"),
                blockSelectedPackages = false
            )
        )
        assertFalse(
            FocusBlockPolicy.shouldBlockFromSelection(
                packageName = "com.example.study",
                ownPackage = "com.focusgate.app",
                selectedPackages = setOf("com.example.study"),
                blockSelectedPackages = false
            )
        )
    }

    @Test
    fun blocklistModeBlocksSelectedAppsAndAllowsOthers() {
        assertTrue(
            FocusBlockPolicy.shouldBlockFromSelection(
                packageName = "com.example.social",
                ownPackage = "com.focusgate.app",
                selectedPackages = setOf("com.example.social"),
                blockSelectedPackages = true
            )
        )
        assertFalse(
            FocusBlockPolicy.shouldBlockFromSelection(
                packageName = "com.example.study",
                ownPackage = "com.focusgate.app",
                selectedPackages = setOf("com.example.social"),
                blockSelectedPackages = true
            )
        )
    }

    @Test
    fun dailyUsageSafetyExemptsOnlyEssentialDestinations() {
        assertTrue(
            FocusBlockPolicy.isSafetyExemptPackage(
                packageName = "com.android.settings",
                ownPackage = "com.focusgate.app"
            )
        )
        assertTrue(
            FocusBlockPolicy.isSafetyExemptPackage(
                packageName = "com.focusgate.app",
                ownPackage = "com.focusgate.app"
            )
        )
        assertTrue(
            "Wireless emergency alerts must never be blocked by daily limits",
            FocusBlockPolicy.isSafetyExemptPackage(
                packageName = "com.android.cellbroadcastreceiver",
                ownPackage = "com.focusgate.app"
            )
        )
        assertFalse(
            FocusBlockPolicy.isSafetyExemptPackage(
                packageName = "com.example.social",
                ownPackage = "com.focusgate.app"
            )
        )
    }

    @Test
    fun essentialAndOwnPackagesRemainAvailableInBothListModes() {
        for (blockSelected in listOf(false, true)) {
            assertFalse(
                FocusBlockPolicy.shouldBlockFromSelection(
                    packageName = "com.android.settings",
                    ownPackage = "com.focusgate.app",
                    selectedPackages = setOf("com.android.settings"),
                    blockSelectedPackages = blockSelected
                )
            )
            assertFalse(
                FocusBlockPolicy.shouldBlockFromSelection(
                    packageName = "com.focusgate.app",
                    ownPackage = "com.focusgate.app",
                    selectedPackages = setOf("com.focusgate.app"),
                    blockSelectedPackages = blockSelected
                )
            )
        }
    }
}
