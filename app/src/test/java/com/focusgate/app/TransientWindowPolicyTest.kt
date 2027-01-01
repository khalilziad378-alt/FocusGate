package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransientWindowPolicyTest {
    private fun isTransient(packageName: String) =
        TransientWindowPolicy.isTransient(packageName, "launcher", "keyboard")

    @Test
    fun activeKeyboardAndSystemWindowsAreTransient() {
        assertTrue(isTransient("keyboard"))
        assertTrue(isTransient("com.android.systemui"))
        assertTrue(isTransient("android"))
    }

    @Test
    fun ordinaryAppsAndHomeAreNotTransient() {
        assertFalse(isTransient("social"))
        assertFalse(isTransient("launcher"))
    }

    @Test
    fun typingAndSystemPanelsDoNotSplitTheUnderlyingAppSession() {
        var previous: String? = null
        var opens = 0
        fun window(packageName: String) {
            val transient = isTransient(packageName)
            if (TransientWindowPolicy.isNewEntry(previous, packageName, transient)) {
                previous = packageName
                if (packageName == "app") opens++
            }
        }
        window("app")
        window("keyboard")
        window("app")
        window("com.android.systemui")
        window("app")
        window("launcher")
        window("app")
        assertEquals(2, opens)
    }
}
