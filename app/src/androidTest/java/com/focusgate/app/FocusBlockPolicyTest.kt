package com.focusgate.app

import android.content.ComponentName
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.res.XmlResourceParser
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
class FocusBlockPolicyTest {
    @Test
    fun selectedAndEssentialAppsRemainAvailable() {
        assertFalse(
            FocusBlockPolicy.shouldBlock(
                "com.example.study",
                "com.focusgate.app",
                setOf("com.example.study")
            )
        )
        assertFalse(
            FocusBlockPolicy.shouldBlock(
                "com.android.settings",
                "com.focusgate.app",
                emptySet()
            )
        )
        assertFalse(
            FocusBlockPolicy.shouldBlock(
                "com.focusgate.app",
                "com.focusgate.app",
                emptySet()
            )
        )
    }

    @Test
    fun unselectedOrdinaryAppsAreBlocked() {
        assertTrue(
            FocusBlockPolicy.shouldBlock(
                "com.example.social",
                "com.focusgate.app",
                setOf("com.example.study")
            )
        )
    }

    @Test
    fun accessibilityServiceUsesOnlyWindowStatePackageEvents() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val component = ComponentName(context, FocusBlockAccessibilityService::class.java)
        val info = context.packageManager.getServiceInfo(component, PackageManager.GET_META_DATA)

        assertTrue(info.exported)
        assertEquals("android.permission.BIND_ACCESSIBILITY_SERVICE", info.permission)

        val xmlId = info.metaData?.getInt("android.accessibilityservice") ?: 0
        assertTrue("Accessibility XML metadata must be declared", xmlId != 0)

        val parser: XmlResourceParser = context.resources.getXml(xmlId)
        try {
            var event = parser.eventType
            while (event != XmlPullParser.START_TAG && event != XmlPullParser.END_DOCUMENT) {
                event = parser.next()
            }
            assertEquals(XmlPullParser.START_TAG, event)
            val androidNs = "http://schemas.android.com/apk/res/android"
            assertEquals(
                "typeWindowStateChanged",
                parser.getAttributeValue(androidNs, "accessibilityEventTypes")
            )
            assertFalse(
                "The service must not be able to read screen contents",
                parser.getAttributeBooleanValue(androidNs, "canRetrieveWindowContent", true)
            )
        } finally {
            parser.close()
        }
    }

    @Test
    fun accessibilityServiceCanBeEnabledOnTheEmulator() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(AccessibilityManager::class.java)
        val enabled = manager.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        )
        val serviceEnabled = enabled.any { info ->
            info.resolveInfo.serviceInfo.packageName == context.packageName &&
                info.resolveInfo.serviceInfo.name == FocusBlockAccessibilityService::class.java.name
        }
        assertTrue("The emulator should have FocusGate accessibility service enabled", serviceEnabled)
    }

    @Test
    fun mainScreenShowsTheAllowlistAndPermissionSetup() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as MainActivity
        try {
            instrumentation.waitForIdleSync()
            assertNotNull(findText(activity.window.decorView, "التطبيقات المسموح بها أثناء الجلسة"))
            assertNotNull(findText(activity.window.decorView, "حالة الحظر:"))
        } finally {
            activity.finish()
            instrumentation.waitForIdleSync()
        }
    }

    private fun findText(view: View, expected: String): TextView? {
        if (view is TextView && view.text?.toString()?.contains(expected) == true) {
            return view
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findText(view.getChildAt(index), expected)?.let { return it }
            }
        }
        return null
    }
}
