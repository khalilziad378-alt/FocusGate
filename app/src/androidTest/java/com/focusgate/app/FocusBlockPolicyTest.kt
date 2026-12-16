package com.focusgate.app

import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.ViewGroup
import android.widget.TextView
import android.widget.EditText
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
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                parser.getAttributeIntValue(androidNs, "accessibilityEventTypes", 0)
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
    fun domainInputAcceptsUrlsAndMatchesSubdomains() {
        assertEquals(
            "example.com",
            BlockedDomain.normalize("https://www.Example.com/path?q=1")
        )
        assertTrue(BlockedDomain.matches("www.example.com", setOf("example.com")))
        assertTrue(BlockedDomain.matches("cdn.images.example.com", setOf("example.com")))
        assertFalse(BlockedDomain.matches("notexample.com", setOf("example.com")))
        assertFalse(BlockedDomain.matches("example.com.attacker.test", setOf("example.com")))
    }

    @Test
    fun invalidDomainInputIsRejected() {
        assertEquals(null, BlockedDomain.normalize(""))
        assertEquals(null, BlockedDomain.normalize("not a domain"))
        assertEquals(null, BlockedDomain.normalize("127.0.0.1"))
    }

    @Test
    fun localDnsVpnIsDeclaredAndProtectedByAndroid() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val component = ComponentName(context, VpnDnsBlockService::class.java)
        val info = context.packageManager.getServiceInfo(component, PackageManager.GET_META_DATA)
        assertTrue(info.exported)
        assertEquals("android.permission.BIND_VPN_SERVICE", info.permission)
        val hasVpnIntent = info.permission == "android.permission.BIND_VPN_SERVICE" &&
            context.packageManager.queryIntentServices(
                Intent("android.net.VpnService").setPackage(context.packageName),
                PackageManager.MATCH_ALL
            ).any { it.serviceInfo.name == VpnDnsBlockService::class.java.name }
        assertTrue("The local VPN service must be registered with Android", hasVpnIntent)
    }

    @Test
    fun settingsAndWebsiteManagementScreensAreRegistered() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.packageManager.getActivityInfo(
            ComponentName(context, SettingsActivity::class.java),
            PackageManager.MATCH_ALL
        )
        context.packageManager.getActivityInfo(
            ComponentName(context, WebsiteBlockerActivity::class.java),
            PackageManager.MATCH_ALL
        )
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

    @Test
    fun settingsScreenRendersThemePermissionsAndNotifications() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val intent = Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as SettingsActivity
        try {
            instrumentation.waitForIdleSync()
            assertNotNull(findText(activity.window.decorView, "إعدادات التطبيق"))
            assertNotNull(findText(activity.window.decorView, "تبديل المظهر"))
            assertNotNull(findText(activity.window.decorView, "إعدادات إمكانية الوصول"))
            assertNotNull(findText(activity.window.decorView, "إدارة المواقع المحظورة"))
            assertNotNull(findText(activity.window.decorView, "إعدادات إشعارات FocusGate"))
        } finally {
            activity.finish()
            instrumentation.waitForIdleSync()
        }
    }

    @Test
    fun websiteBlockerScreenRendersEntryListAndInactiveVpnState() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldActive = prefs.getBoolean("site_vpn_active", false)
        val oldDomains = prefs.getStringSet("blocked_sites", emptySet())?.toSet() ?: emptySet()
        prefs.edit().putBoolean("site_vpn_active", false).putStringSet("blocked_sites", emptySet()).commit()

        val intent = Intent(context, WebsiteBlockerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as WebsiteBlockerActivity
        try {
            instrumentation.waitForIdleSync()
            assertNotNull(findText(activity.window.decorView, "حظر المواقع"))
            assertNotNull(findText(activity.window.decorView, "إضافة موقع"))
            assertNotNull(findText(activity.window.decorView, "إضافة إلى قائمة الحظر"))
            assertNotNull(findText(activity.window.decorView, "الحالة: الحظر متوقف"))
            assertNotNull(findText(activity.window.decorView, "لم تضف أي مواقع بعد."))
        } finally {
            activity.finish()
            prefs.edit().putBoolean("site_vpn_active", oldActive).putStringSet("blocked_sites", oldDomains).commit()
            instrumentation.waitForIdleSync()
        }
    }

    @Test
    fun addingWebsiteStoresNormalizedDomainInBlockList() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldActive = prefs.getBoolean("site_vpn_active", false)
        val oldDomains = prefs.getStringSet("blocked_sites", emptySet())?.toSet() ?: emptySet()
        // Pretend the user has already granted VPN and the service is active,
        // so adding a site does not open the first-use consent dialog.
        prefs.edit().putBoolean("site_vpn_active", true).putStringSet("blocked_sites", emptySet()).commit()

        val intent = Intent(context, WebsiteBlockerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as WebsiteBlockerActivity
        try {
            instrumentation.waitForIdleSync()
            val input = findEditText(activity.window.decorView, "example.com")
            assertNotNull("Website input field should be visible", input)
            instrumentation.runOnMainSync {
                input!!.setText("https://www.Example.com/path")
                val add = findText(activity.window.decorView, "إضافة إلى قائمة الحظر")
                assertNotNull("Add button should be visible", add)
                add!!.performClick()
            }
            instrumentation.waitForIdleSync()
            assertTrue(
                "A URL should be normalized and stored as its domain",
                (prefs.getStringSet("blocked_sites", emptySet()) ?: emptySet()).contains("example.com")
            )
            assertNotNull(findText(activity.window.decorView, "example.com"))
        } finally {
            activity.finish()
            prefs.edit().putBoolean("site_vpn_active", oldActive).putStringSet("blocked_sites", oldDomains).commit()
            instrumentation.waitForIdleSync()
        }
    }

    private fun findEditText(view: View, hint: String): EditText? {
        if (view is EditText && view.hint?.toString()?.contains(hint, ignoreCase = true) == true) {
            return view
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findEditText(view.getChildAt(index), hint)?.let { return it }
            }
        }
        return null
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
