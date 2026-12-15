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
    fun focusModeBlocksUnselectedApps() {
        assertTrue(
            FocusBlockPolicy.shouldBlockForMode(
                mode = "determined",
                packageName = "com.example.social",
                ownPackage = "com.focusgate.app",
                allowedPackages = emptySet()
            )
        )
    }

    @Test
    fun focusModeAllowsSelectedApps() {
        assertFalse(
            FocusBlockPolicy.shouldBlockForMode(
                mode = "determined",
                packageName = "com.example.study",
                ownPackage = "com.focusgate.app",
                allowedPackages = setOf("com.example.study")
            )
        )
    }

    @Test
    fun essentialPackagesRemainAvailable() {
        assertFalse(
            FocusBlockPolicy.shouldBlockForMode(
                mode = "determined",
                packageName = "com.android.settings",
                ownPackage = "com.focusgate.app",
                allowedPackages = emptySet()
            )
        )
    }
}
