package com.focusgate.app

import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.content.Intent
import android.provider.AlarmClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser
import java.util.Calendar
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class FocusBlockPolicyTest {
    @Test
    fun launcherIconIsRegisteredAndAdaptiveWithLegacyFallback() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val icon = context.packageManager.getApplicationIcon(context.packageName)
        assertNotNull("The application must expose a launcher icon", icon)

        val legacyIconId = context.resources.getIdentifier(
            "ic_focusgate",
            "mipmap",
            context.packageName
        )
        assertTrue("A legacy-compatible launcher icon resource must exist", legacyIconId != 0)

        if (android.os.Build.VERSION.SDK_INT >= 26) {
            assertTrue(
                "Modern Android versions should receive an adaptive launcher icon",
                icon is android.graphics.drawable.AdaptiveIconDrawable
            )
        }
    }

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
    fun commitmentAllowlistContainsCommunicationRolesButNotMaps() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val allowed = CommitmentAllowedPackages.resolve(context)
        val essential = EssentialAppPackages.resolve(context)

        val dialer = context.packageManager.resolveActivity(Intent(Intent.ACTION_DIAL), 0)
            ?.activityInfo?.packageName
        if (!dialer.isNullOrBlank()) {
            assertTrue("Default dialer must remain available", allowed.contains(dialer))
        }

        val messaging = context.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING),
            0
        )?.activityInfo?.packageName
        if (!messaging.isNullOrBlank()) {
            assertTrue("Default messaging app must remain available", allowed.contains(messaging))
        }

        val sms = context.packageManager.resolveActivity(
            Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")),
            0
        )?.activityInfo?.packageName
        if (!sms.isNullOrBlank()) {
            assertTrue("SMS handler must remain available", allowed.contains(sms))
        }

        val maps = context.packageManager.resolveActivity(
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=")),
            0
        )?.activityInfo?.packageName
        if (!maps.isNullOrBlank() && maps !in essential && maps != dialer &&
            maps != messaging && maps != sms
        ) {
            assertFalse("Maps is not one of the three Commitment shortcuts", allowed.contains(maps))
        }

        listOf("com.whatsapp", "com.whatsapp.w4b").forEach { packageName ->
            if (context.packageManager.getLaunchIntentForPackage(packageName) != null) {
                assertTrue("Installed WhatsApp must remain available", allowed.contains(packageName))
            }
        }
    }

    @Test
    fun commitmentModeKeepsSettingsPackageManagementAndEmergencyPhoneAvailable() {
        listOf(
            "com.android.settings",
            "com.google.android.settings",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.phone",
            "com.android.emergency"
        ).forEach { packageName ->
            assertFalse(
                "Android recovery and emergency package must remain available: $packageName",
                FocusBlockPolicy.shouldBlockFromSelection(
                    packageName = packageName,
                    ownPackage = "com.focusgate.app",
                    selectedPackages = setOf("com.whatsapp"),
                    blockSelectedPackages = false,
                    essentialPackages = FocusBlockPolicy.essentialPackages
                )
            )
        }
    }

    @Test
    fun resolvedAlarmClockHandlersRemainAvailableInCommitmentMode() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val alarmActions = listOf(
            AlarmClock.ACTION_SHOW_ALARMS,
            AlarmClock.ACTION_SET_ALARM
        )
        val alarmPackages = alarmActions.mapNotNull { action ->
            context.packageManager.resolveActivity(Intent(action), 0)
                ?.activityInfo?.packageName
        }.toSet()

        val essential = EssentialAppPackages.resolve(context)
        val allowed = CommitmentAllowedPackages.resolve(context)
        alarmPackages.forEach { alarmPackage ->
            assertTrue(
                "An app that handles Android alarm actions must be considered essential: $alarmPackage",
                alarmPackage in essential
            )
            assertTrue(
                "The default alarm app must remain in Commitment's allowlist: $alarmPackage",
                alarmPackage in allowed
            )
            assertFalse(
                "The default alarm app must not be blocked by Commitment: $alarmPackage",
                FocusBlockPolicy.shouldBlockFromSelection(
                    packageName = alarmPackage,
                    ownPackage = context.packageName,
                    selectedPackages = allowed,
                    blockSelectedPackages = false,
                    essentialPackages = essential
                )
            )
        }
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
            val eventTypes = parser.getAttributeIntValue(androidNs, "accessibilityEventTypes", 0)
            assertTrue(
                "The service must receive foreground-window state events",
                eventTypes and AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED != 0
            )
            assertTrue(
                "The service must receive window-list changes as a fallback",
                eventTypes and AccessibilityEvent.TYPE_WINDOWS_CHANGED != 0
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
    fun originalSessionSoundEffectsAreBundledAsValidWaveFiles() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resources = listOf(
            R.raw.focus_start,
            R.raw.focus_break,
            R.raw.focus_resume,
            R.raw.focus_complete
        )
        assertEquals("Four distinct sound resources must be packaged", 4, resources.distinct().size)

        resources.forEach { resourceId ->
            context.resources.openRawResource(resourceId).use { input ->
                val header = ByteArray(44)
                var offset = 0
                while (offset < header.size) {
                    val count = input.read(header, offset, header.size - offset)
                    assertTrue("WAV resource must contain a complete header", count > 0)
                    offset += count
                }
                assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
                assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
                assertEquals("fmt ", String(header, 12, 4, Charsets.US_ASCII))
                assertEquals("data", String(header, 36, 4, Charsets.US_ASCII))
                assertEquals("Audio files must be mono PCM", 1, header[22].toInt() and 0xFF)
                assertEquals("Audio files must be 16-bit PCM", 16, header[34].toInt() and 0xFF)
            }
        }
    }

    @Test
    fun sessionSoundDemoPlaysAllEnabledBundledCuesThroughMediaPlayer() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val cues = listOf(
            FocusSoundController.Cue.START,
            FocusSoundController.Cue.BREAK,
            FocusSoundController.Cue.FOCUS,
            FocusSoundController.Cue.WARNING,
            FocusSoundController.Cue.COMPLETE,
            FocusSoundController.Cue.SCHEDULE_REMINDER
        )
        val keys = cues.flatMap { cue ->
            listOf(
                FocusSoundController.cueEnabledPreferenceKey(cue),
                FocusSoundController.cueUriPreferenceKey(cue),
                FocusSoundController.cueNamePreferenceKey(cue)
            )
        } + "focus_sounds_enabled"
        val original = keys.associateWith { key ->
            prefs.contains(key) to prefs.all[key]
        }
        val completed = CountDownLatch(1)
        val result = AtomicReference<Pair<Boolean, String>?>(null)
        val audioManager = context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        val audioStreams = listOf(
            android.media.AudioManager.STREAM_MUSIC,
            android.media.AudioManager.STREAM_NOTIFICATION,
            android.media.AudioManager.STREAM_ALARM
        )
        val originalVolumes = audioStreams.associateWith { audioManager.getStreamVolume(it) }
        audioStreams.forEach { stream ->
            if (audioManager.getStreamVolume(stream) == 0) {
                try {
                    audioManager.setStreamVolume(stream, 1, 0)
                } catch (_: Exception) {}
            }
        }

        val editor = prefs.edit().putBoolean("focus_sounds_enabled", true)
        cues.forEach { cue ->
            editor.putBoolean(FocusSoundController.cueEnabledPreferenceKey(cue), true)
            editor.remove(FocusSoundController.cueUriPreferenceKey(cue))
            editor.remove(FocusSoundController.cueNamePreferenceKey(cue))
        }
        editor.commit()
        try {
            FocusSoundController.playSessionSoundDemo(context) { success, message ->
                result.set(success to message)
                completed.countDown()
            }

            assertTrue(
                "The all-cues audio test must finish instead of hanging",
                completed.await(25, TimeUnit.SECONDS)
            )
            val outcome = result.get()
            assertNotNull("The audio test must return a result", outcome)
            assertTrue(outcome!!.second, outcome.first)
            assertTrue(
                "All six enabled audio events should complete through MediaPlayer",
                outcome.second.contains("اكتمل تشغيل 6 أصوات مفعّلة عبر MediaPlayer")
            )
        } finally {
            FocusSoundController.stopAll()
            val restore = prefs.edit()
            keys.forEach { key ->
                val entry = original[key]!!
                val existed = entry.first
                val oldValue = entry.second
                if (!existed) {
                    restore.remove(key)
                } else when (oldValue) {
                    is Boolean -> restore.putBoolean(key, oldValue)
                    is String -> restore.putString(key, oldValue)
                }
            }
            restore.commit()
            originalVolumes.forEach { (stream, volume) ->
                try { audioManager.setStreamVolume(stream, volume, 0) } catch (_: Exception) {}
            }
        }
    }

    @Test
    fun anEventCanBeDisabledIndependentlyOfOtherSounds() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val cue = FocusSoundController.Cue.WARNING
        val key = FocusSoundController.cueEnabledPreferenceKey(cue)
        val otherKey = FocusSoundController.cueEnabledPreferenceKey(FocusSoundController.Cue.START)
        val hadPreviousValue = prefs.contains(key)
        val previousValue = prefs.getBoolean(key, true)
        val hadOtherValue = prefs.contains(otherKey)
        val otherValue = prefs.getBoolean(otherKey, true)
        val masterBefore = prefs.getBoolean("focus_sounds_enabled", true)
        try {
            prefs.edit()
                .putBoolean("focus_sounds_enabled", true)
                .putBoolean(key, false)
                .putBoolean(otherKey, true)
                .commit()
            assertFalse(FocusSoundController.isCueEnabled(context, cue))
            assertTrue("The master sound setting must remain enabled", prefs.getBoolean("focus_sounds_enabled", false))
            assertTrue(
                "Another event must remain enabled",
                FocusSoundController.isCueEnabled(context, FocusSoundController.Cue.START)
            )
        } finally {
            val restore = prefs.edit().putBoolean("focus_sounds_enabled", masterBefore)
            if (hadPreviousValue) restore.putBoolean(key, previousValue) else restore.remove(key)
            if (hadOtherValue) restore.putBoolean(otherKey, otherValue) else restore.remove(otherKey)
            restore.commit()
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
    fun exportedAndroidBoundServicesAreProtectedAndAppScreensStayPrivate() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.packageManager

        val protectedServices = listOf(
            FocusBlockAccessibilityService::class.java to "android.permission.BIND_ACCESSIBILITY_SERVICE",
            FocusGateNotificationListenerService::class.java to "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
            VpnDnsBlockService::class.java to "android.permission.BIND_VPN_SERVICE"
        )
        protectedServices.forEach { (serviceClass, requiredPermission) ->
            val info = manager.getServiceInfo(
                ComponentName(context, serviceClass),
                PackageManager.GET_META_DATA
            )
            assertTrue("${serviceClass.simpleName} must be available to Android system binding", info.exported)
            assertEquals("${serviceClass.simpleName} must require its Android bind permission", requiredPermission, info.permission)
        }

        val admin = manager.getReceiverInfo(
            ComponentName(context, FocusGateAdminReceiver::class.java),
            PackageManager.GET_META_DATA
        )
        assertTrue("Device-admin receiver must be available to Android", admin.exported)
        assertEquals("android.permission.BIND_DEVICE_ADMIN", admin.permission)

        val privateActivities = listOf(
            CommitmentHomeActivity::class.java,
            ScheduledStartActivity::class.java,
            FocusProfilesActivity::class.java,
            UsageLimitsActivity::class.java,
            FocusStatsActivity::class.java,
            WebsiteBlockerActivity::class.java,
            SettingsActivity::class.java
        )
        privateActivities.forEach { activityClass ->
            val info = manager.getActivityInfo(
                ComponentName(context, activityClass),
                PackageManager.MATCH_ALL
            )
            assertFalse("${activityClass.simpleName} must not be externally launchable", info.exported)
        }

        val appInfo = manager.getApplicationInfo(context.packageName, 0)
        assertFalse(
            "App must not opt in to cleartext network traffic",
            appInfo.flags and android.content.pm.ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC != 0
        )
        assertFalse(
            "App data must not be enabled for backup",
            appInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP != 0
        )
    }

    @Test
    fun scheduleBootReceiverIsNotExportedToOtherApplications() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val component = ComponentName(context, FocusScheduleBootReceiver::class.java)
        val info = context.packageManager.getReceiverInfo(component, PackageManager.MATCH_ALL)
        assertFalse("Boot/time receiver must not accept external app broadcasts", info.exported)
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
    fun secondaryScreensFollowSystemThemeInsteadOfStalePreference() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldDark = prefs.getBoolean("dark_theme", true)
        val expectedDark = ThemeMode.isDark(context)
        val screens = listOf(
            FocusProfilesActivity::class.java,
            FocusStatsActivity::class.java,
            UsageLimitsActivity::class.java,
            WebsiteBlockerActivity::class.java
        )

        try {
            for (screen in screens) {
                prefs.edit().putBoolean("dark_theme", !expectedDark).commit()
                val activity = instrumentation.startActivitySync(
                    Intent(context, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                try {
                    instrumentation.waitForIdleSync()
                    assertEquals(
                        "${screen.simpleName} must follow the Android system appearance",
                        expectedDark,
                        prefs.getBoolean("dark_theme", !expectedDark)
                    )
                } finally {
                    activity.finish()
                    instrumentation.waitForIdleSync()
                }
            }
        } finally {
            prefs.edit().putBoolean("dark_theme", oldDark).commit()
        }
    }

    @Test
    fun mainScreenShowsAllowlistInBlockingModeAndPermissionReview() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldMode = prefs.getString("focus_mode", "study")
        val oldListMode = prefs.getString("app_list_mode", "allow")
        val oldPomodoro = prefs.getBoolean("pomodoro_enabled", false)
        val oldEndAt = prefs.getLong("session_end_at", 0L)
        prefs.edit()
            .putString("focus_mode", "determined")
            .putString("app_list_mode", "allow")
            .putBoolean("pomodoro_enabled", true)
            .remove("session_end_at")
            .commit()
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as MainActivity
        try {
            instrumentation.waitForIdleSync()
            assertNotNull(findText(activity.window.decorView, "التطبيقات المسموح بها أثناء الجلسة"))
            assertNotNull(findText(activity.window.decorView, "إذن الحظر غير ممنوح"))
            assertNotNull(findText(activity.window.decorView, "مراجعة إعدادات الحظر"))
            val policySpinner = findSpinnerWithOptions(
                activity.window.decorView,
                "السماح بالتطبيقات المحددة فقط",
                "حظر التطبيقات المحددة فقط"
            )
            assertNotNull("The app list policy selector should expose allowlist and blocklist", policySpinner)
            instrumentation.runOnMainSync { policySpinner!!.setSelection(1) }
            instrumentation.waitForIdleSync()
            assertEquals("block", prefs.getString("app_list_mode", "allow"))
            assertNotNull(findText(activity.window.decorView, "التطبيقات المحظورة أثناء الجلسة"))
        } finally {
            activity.finish()
            prefs.edit().apply {
                putString("focus_mode", oldMode)
                putString("app_list_mode", oldListMode)
                putBoolean("pomodoro_enabled", oldPomodoro)
                if (oldEndAt > 0L) putLong("session_end_at", oldEndAt) else remove("session_end_at")
            }.commit()
            instrumentation.waitForIdleSync()
        }
    }

    @Test
    fun studyModeAndSegmentedModesRenderAndUpdateMode() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldMode = prefs.getString("focus_mode", "study")
        val oldPomodoro = prefs.getBoolean("pomodoro_enabled", false)
        val oldEnd = prefs.getLong("session_end_at", 0L)
        prefs.edit()
            .putString("focus_mode", "study")
            .putBoolean("pomodoro_enabled", false)
            .remove("session_end_at")
            .commit()
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as MainActivity
        try {
            instrumentation.waitForIdleSync()
            assertEquals("Study setup should start collapsed", null, findText(activity.window.decorView, "وضع التركيز"))
            val configurationToggle = findText(activity.window.decorView, "إعدادات الوضع والتطبيقات")
            assertNotNull("Configuration controls should remain reachable", configurationToggle)
            instrumentation.runOnMainSync { configurationToggle!!.performClick() }
            instrumentation.waitForIdleSync()
            assertNotNull(findText(activity.window.decorView, "وضع التركيز"))
            assertEquals(null, findText(activity.window.decorView, "تفعيل مؤقت بومودورو"))
            assertNotNull(findEditText(activity.window.decorView, "اكتب العدد هنا"))
            assertEquals("Pomodoro mode does not expose ordinary duration units", null, findText(activity.window.decorView, "ثوانٍ"))
            assertEquals("Pomodoro mode does not expose ordinary duration units", null, findText(activity.window.decorView, "دقائق"))
            assertEquals("Pomodoro mode does not expose ordinary duration units", null, findText(activity.window.decorView, "ساعات"))
            assertNotNull("Pomodoro panel should be visible in study mode", findText(activity.window.decorView, "🍅 تقنية بومودورو"))
            assertNotNull("Pomodoro focus input should be visible", findEditText(activity.window.decorView, "تركيز"))
            assertNotNull("Pomodoro break input should be visible", findEditText(activity.window.decorView, "راحة"))
            assertNotNull("Pomodoro rounds input should be visible", findEditText(activity.window.decorView, "جولات"))
            assertNotNull("Pomodoro mode selector should be visible", findText(activity.window.decorView, "بومودورو"))
            assertNotNull("Block mode selector should be visible", findText(activity.window.decorView, "حظر"))
            assertNotNull("Commitment mode selector should be visible", findText(activity.window.decorView, "التزام"))

            val commitmentButton = findText(activity.window.decorView, "التزام")
            val modeStrip = commitmentButton?.parent as? android.widget.LinearLayout
                ?: throw AssertionError("The three focus modes must share a persistent bottom strip")
            assertEquals(android.widget.LinearLayout.HORIZONTAL, modeStrip.orientation)
            assertEquals("The bottom strip must contain all three modes", 3, modeStrip.childCount)
            val screenShell = modeStrip.parent as? android.widget.LinearLayout
                ?: throw AssertionError("The bottom strip must belong to the fixed screen shell")
            assertTrue("The mode strip must be the final fixed child, outside the scroll view",
                screenShell.indexOfChild(modeStrip) == screenShell.childCount - 1)
            assertTrue("Scrollable content must remain above the fixed mode strip",
                screenShell.getChildAt(0) is android.widget.ScrollView)

            assertEquals(null, findText(activity.window.decorView, "التطبيقات المسموح بها أثناء الجلسة"))
            instrumentation.runOnMainSync {
                modeStrip.getChildAt(1).performClick()
            }
            instrumentation.waitForIdleSync()
            assertEquals("determined", prefs.getString("focus_mode", "study"))
            assertNotNull(findText(activity.window.decorView, "التطبيقات المسموح بها أثناء الجلسة"))
            assertEquals(null, findText(activity.window.decorView, "🍅 تقنية بومودورو"))

            instrumentation.runOnMainSync {
                modeStrip.getChildAt(2).performClick()
            }
            instrumentation.waitForIdleSync()
            assertEquals("strict", prefs.getString("focus_mode", "study"))
            assertEquals(
                "Commitment mode opens its own dedicated screen, not the selectable app-list panel",
                null,
                findText(activity.window.decorView, "التطبيقات المسموح بها أثناء الجلسة")
            )

            instrumentation.runOnMainSync {
                modeStrip.getChildAt(0).performClick()
            }
            instrumentation.waitForIdleSync()
            assertEquals("study", prefs.getString("focus_mode", "study"))
            assertEquals(
                "Returning to study should collapse setup again",
                null,
                findText(activity.window.decorView, "🍅 تقنية بومودورو")
            )
            val studyConfigurationToggle = findText(activity.window.decorView, "إعدادات الوضع والتطبيقات")
            assertNotNull("Study configuration should remain reachable after switching modes", studyConfigurationToggle)
            instrumentation.runOnMainSync { studyConfigurationToggle!!.performClick() }
            instrumentation.waitForIdleSync()
            assertNotNull("Pomodoro settings should be visible after opening study setup", findText(activity.window.decorView, "🍅 تقنية بومودورو"))
        } finally {
            activity.finish()
            prefs.edit().putString("focus_mode", oldMode)
                .putBoolean("pomodoro_enabled", oldPomodoro)
                .putLong("session_end_at", oldEnd).commit()
            instrumentation.waitForIdleSync()
        }
    }

    @Test
    fun durationUnitControlsPreserveExactSeconds() {
        assertEquals(45, SessionDuration.parse("45", "seconds"))
        assertEquals(45, SessionDuration.parse("0.75", "minutes"))
        assertEquals(45, SessionDuration.parse("0.0125", "hours"))
        assertEquals("0.75", SessionDuration.convertInput(45, "minutes"))
        assertEquals("0.0125", SessionDuration.convertInput(45, "hours"))
    }

    @Test
    fun pomodoroPreviewUsesCurrentFocusValueAndHidesRegularDuration() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldMode = prefs.getString("focus_mode", "study")
        val oldEnabled = prefs.getBoolean("pomodoro_enabled", false)
        val oldEnd = prefs.getLong("session_end_at", 0L)
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        prefs.edit().putString("focus_mode", "study").putBoolean("pomodoro_enabled", false).remove("session_end_at").commit()
        val activity = instrumentation.startActivitySync(intent) as MainActivity
        try {
            instrumentation.waitForIdleSync()
            val configurationToggle = findText(activity.window.decorView, "إعدادات الوضع والتطبيقات")
            assertNotNull("Configuration controls should remain reachable", configurationToggle)
            instrumentation.runOnMainSync { configurationToggle!!.performClick() }
            instrumentation.waitForIdleSync()
            val toggle = findText(activity.window.decorView, "تفعيل مؤقت بومودورو")
            val regularDuration = findEditText(activity.window.decorView, "اكتب العدد هنا")
            val focusDuration = findEditText(activity.window.decorView, "تركيز")
            assertEquals("Pomodoro is the dedicated study mode", null, toggle)
            assertNotNull("Regular duration field should exist in the hierarchy", regularDuration)
            assertNotNull("Pomodoro focus duration should be available", focusDuration)
            assertEquals("Regular duration must be hidden in Pomodoro mode", View.GONE, regularDuration!!.visibility)

            instrumentation.runOnMainSync {
                focusDuration!!.setText("40")
                findEditText(activity.window.decorView, "راحة")!!.setText("8")
                findEditText(activity.window.decorView, "جولات")!!.setText("3")
            }
            instrumentation.waitForIdleSync()

            assertEquals("Regular duration must be hidden while Pomodoro is active", View.GONE, regularDuration!!.visibility)
            assertNotNull("Start button must preview the edited focus value", findText(activity.window.decorView, "ابدأ بومودورو · تركيز 40 دقيقة"))
            assertNotNull("Pomodoro summary should show the planned total", findText(activity.window.decorView, "الإجمالي المخطط: 136 دقيقة"))
        } finally {
            activity.finish()
            prefs.edit().putString("focus_mode", oldMode).putBoolean("pomodoro_enabled", oldEnabled).putLong("session_end_at", oldEnd).commit()
            instrumentation.waitForIdleSync()
        }
    }

    @Test
    fun validUnsavedPomodoroDraftIsSavedBeforeOpeningProfiles() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val keys = listOf(
            "focus_mode",
            "session_end_at",
            "pomodoro_enabled",
            "session_duration_minutes",
            "session_duration_seconds",
            "session_duration_unit",
            "pomodoro_focus_minutes",
            "pomodoro_break_minutes",
            "pomodoro_rounds"
        )
        val old = keys.associateWith { key ->
            when (key) {
                "session_end_at" -> prefs.getLong(key, Long.MIN_VALUE)
                "pomodoro_enabled" -> prefs.getBoolean(key, false)
                "session_duration_minutes", "session_duration_seconds",
                "pomodoro_focus_minutes", "pomodoro_break_minutes", "pomodoro_rounds" ->
                    prefs.getInt(key, Int.MIN_VALUE)
                else -> prefs.getString(key, null) ?: "__NULL__"
            }
        }
        prefs.edit()
            .putString("focus_mode", "study")
            .remove("session_end_at")
            .putBoolean("pomodoro_enabled", false)
            .commit()

        val main = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        var profiles: FocusProfilesActivity? = null
        try {
            instrumentation.waitForIdleSync()
            val configurationToggle = findText(main.window.decorView, "إعدادات الوضع والتطبيقات")
            assertNotNull("Configuration controls should remain reachable", configurationToggle)
            instrumentation.runOnMainSync { configurationToggle!!.performClick() }
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                assertEquals(null, findText(main.window.decorView, "تفعيل مؤقت بومودورو"))
                findEditText(main.window.decorView, "تركيز")!!.setText("40")
                findEditText(main.window.decorView, "راحة")!!.setText("8")
                findEditText(main.window.decorView, "جولات")!!.setText("3")
            }
            instrumentation.waitForIdleSync()

            profiles = instrumentation.startActivitySync(
                Intent(context, FocusProfilesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ) as FocusProfilesActivity
            instrumentation.waitForIdleSync()

            assertTrue(prefs.getBoolean("pomodoro_enabled", false))
            assertEquals(40, prefs.getInt("pomodoro_focus_minutes", 0))
            assertEquals(8, prefs.getInt("pomodoro_break_minutes", 0))
            assertEquals(3, prefs.getInt("pomodoro_rounds", 0))
            assertEquals(136, 40 * 3 + 8 * 2)
        } finally {
            profiles?.finish()
            main.finish()
            prefs.edit().apply {
                keys.forEach { key ->
                    when (val value = old[key]) {
                        Long.MIN_VALUE -> remove(key)
                        Int.MIN_VALUE -> remove(key)
                        "__NULL__" -> remove(key)
                        is Long -> putLong(key, value)
                        is Int -> putInt(key, value)
                        is Boolean -> putBoolean(key, value)
                        is String -> putString(key, value)
                    }
                }
            }.commit()
            instrumentation.waitForIdleSync()
        }
    }

    @Test
    fun settingsScreenOffersSystemLightAndDarkAppearanceChoices() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldAppearance = ThemeMode.selectedMode(context)
        prefs.edit().putString(ThemeMode.KEY_APPEARANCE_MODE, ThemeMode.SYSTEM).commit()

        val intent = Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as SettingsActivity
        try {
            instrumentation.waitForIdleSync()
            var screen = activity.window.decorView
            assertNotNull(findText(screen, "الإعدادات"))
            assertNotNull(findText(screen, "مظهر التطبيق"))
            assertNotNull(findText(screen, "غيّر مظهر FocusGate وحده دون التأثير في إعدادات مظهر Android."))
            assertNotNull(findText(screen, "النظام"))
            assertNotNull(findText(screen, "فاتح"))
            assertNotNull(findText(screen, "داكن"))
            assertNotNull(findText(screen, "خدمة حظر التطبيقات"))
            assertNotNull(findText(screen, "إدارة المواقع"))
            assertNotNull(findText(screen, "إعدادات الإشعارات"))
            assertNotNull(findText(screen, "تفعيل جميع أصوات FocusGate"))
            assertNotNull(findText(screen, "إعدادات مستقلة لكل حدث، مع أصوات محلية اختيارية."))
            assertNotNull(findButton(screen, "إعداد أصوات كل حدث"))
            assertNull(findText(screen, "تجربة الأصوات المفعّلة"))
            instrumentation.runOnMainSync {
                findButton(activity.window.decorView, "إعداد أصوات كل حدث")!!.performClick()
            }
            instrumentation.waitForIdleSync()
            screen = activity.window.decorView
            assertNotNull(findText(screen, "تجربة الأصوات المفعّلة"))

            instrumentation.runOnMainSync {
                findText(activity.window.decorView, "داكن")!!.performClick()
            }
            instrumentation.waitForIdleSync()
            assertEquals(ThemeMode.DARK, ThemeMode.selectedMode(context))
            assertTrue(ThemeMode.isDark(context))

            instrumentation.runOnMainSync {
                findText(activity.window.decorView, "فاتح")!!.performClick()
            }
            instrumentation.waitForIdleSync()
            assertEquals(ThemeMode.LIGHT, ThemeMode.selectedMode(context))
            assertFalse(ThemeMode.isDark(context))

            instrumentation.runOnMainSync {
                findText(activity.window.decorView, "النظام")!!.performClick()
            }
            instrumentation.waitForIdleSync()
            assertEquals(ThemeMode.SYSTEM, ThemeMode.selectedMode(context))
        } finally {
            activity.finish()
            prefs.edit().putString(ThemeMode.KEY_APPEARANCE_MODE, oldAppearance).commit()
            instrumentation.waitForIdleSync()
        }
    }

    @Test
    fun websiteBlockerIgnoresStalePersistedVpnActiveFlag() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldActive = prefs.getBoolean("site_vpn_active", false)
        val oldDomains = prefs.getStringSet("blocked_sites", emptySet())?.toSet() ?: emptySet()
        // Simulate an old process that died without clearing its persisted marker.
        // No live TUN or worker heartbeat exists in this instrumentation test.
        FocusServiceReadiness.markVpnStopped(context)
        prefs.edit().putBoolean("site_vpn_active", true).putStringSet("blocked_sites", emptySet()).commit()

        val intent = Intent(context, WebsiteBlockerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as WebsiteBlockerActivity
        try {
            instrumentation.waitForIdleSync()
            assertNotNull(findText(activity.window.decorView, "حظر المواقع"))
            assertNotNull(findText(activity.window.decorView, "إضافة موقع"))
            assertNotNull(findText(activity.window.decorView, "إضافة إلى قائمة الحظر"))
            assertNotNull(findText(activity.window.decorView, "حظر المواقع متوقف"))
            assertNotNull(findText(activity.window.decorView, "تفعيل حظر المواقع"))
            assertNotNull(findText(activity.window.decorView, "قائمتك فارغة"))
            assertNotNull(findText(activity.window.decorView, "بعد التفعيل"))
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
        // A stale persisted "active" marker must not be treated as a live tunnel.
        // The domain is still stored, but the user must confirm/start the VPN separately.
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

    @Test
    fun removingLastBlockedDomainStopsStaleVpnState() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldDomains = prefs.getStringSet("blocked_sites", emptySet())?.toSet() ?: emptySet()
        context.stopService(Intent(context, VpnDnsBlockService::class.java))
        FocusServiceReadiness.markVpnStopped(context)
        prefs.edit()
            .putBoolean("site_vpn_active", true)
            .putStringSet("blocked_sites", setOf("example.com"))
            .commit()

        val intent = Intent(context, WebsiteBlockerActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as WebsiteBlockerActivity
        try {
            instrumentation.waitForIdleSync()
            val delete = findButton(activity.window.decorView, "حذف")
            assertNotNull("The stored blocked domain should expose a delete button", delete)
            instrumentation.runOnMainSync { delete!!.performClick() }
            instrumentation.waitForIdleSync()

            assertTrue(
                "Removing the final domain should empty the block list",
                (prefs.getStringSet("blocked_sites", emptySet()) ?: emptySet()).isEmpty()
            )
            assertFalse(
                "A stale persisted marker must not survive removal of the final domain",
                prefs.getBoolean("site_vpn_active", false)
            )
            assertFalse(FocusServiceReadiness.isVpnReady(context))
        } finally {
            activity.finish()
            context.stopService(Intent(context, VpnDnsBlockService::class.java))
            FocusServiceReadiness.markVpnStopped(context)
            prefs.edit()
                .putBoolean("site_vpn_active", false)
                .putStringSet("blocked_sites", oldDomains)
                .commit()
            instrumentation.waitForIdleSync()
        }
    }

    @Test
    fun profileStorePersistsPomodoroAndWeeklySchedule() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldProfiles = prefs.getString("focus_profiles", null)
        try {
            val profile = FocusProfileStore.createFromCurrent(context, "اختبار بومودورو")
                .copy(
                    appListMode = "block",
                    durationSeconds = 47,
                    pomodoroEnabled = true,
                    focusMinutes = 40,
                    breakMinutes = 8,
                    rounds = 3,
                    scheduleEnabled = true,
                    scheduleTimeMinutes = 8 * 60 + 30,
                    scheduleDaysMask = 0b0011111
                )
            FocusProfileStore.update(context, profile)
            val saved = FocusProfileStore.all(context).firstOrNull { it.id == profile.id }
            assertNotNull(saved)
            assertEquals("block", saved!!.appListMode)
            assertEquals(47, saved.durationSeconds)
            assertEquals(40, saved.focusMinutes)
            assertEquals(8, saved.breakMinutes)
            assertEquals(3, saved.rounds)
            assertEquals(510, saved.scheduleTimeMinutes)
            assertEquals(0b0011111, saved.scheduleDaysMask)
        } finally {
            prefs.edit().apply {
                if (oldProfiles == null) remove("focus_profiles") else putString("focus_profiles", oldProfiles)
            }.commit()
        }
    }

    @Test
    fun launchLimitAllowsConfiguredNumberThenBlocksNextOpen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldEnabled = prefs.getBoolean("usage_limits_enabled", false)
        val oldLimits = prefs.getString("app_usage_limits", null)
        val oldCounts = prefs.getString("app_launch_counts", null)
        val oldDay = prefs.getString("app_launch_counts_day", null)
        val pkg = "com.example.limit.test"
        try {
            UsageLimitManager.setEnabled(context, true)
            UsageLimitManager.save(context, AppUsageLimit(pkg, minutesPerDay = 0, launchesPerDay = 1))
            UsageLimitManager.recordLaunch(context, pkg)
            assertFalse(UsageLimitManager.isLimitReached(context, pkg))
            UsageLimitManager.recordLaunch(context, pkg)
            assertTrue(UsageLimitManager.isLimitReached(context, pkg))
        } finally {
            prefs.edit().apply {
                putBoolean("usage_limits_enabled", oldEnabled)
                if (oldLimits == null) remove("app_usage_limits") else putString("app_usage_limits", oldLimits)
                if (oldCounts == null) remove("app_launch_counts") else putString("app_launch_counts", oldCounts)
                if (oldDay == null) remove("app_launch_counts_day") else putString("app_launch_counts_day", oldDay)
            }.commit()
        }
    }

    @Test
    fun scheduledProfilesCannotOverlap() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldProfiles = prefs.getString("focus_profiles", null)
        try {
            val now = Calendar.getInstance()
            val currentMinute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            val firstTime = (currentMinute + 120) % 1440
            val secondTime = (firstTime + 30) % 1440
            val existing = FocusProfile(
                id = "existing-schedule",
                name = "جلسة قائمة",
                mode = "determined",
                durationMinutes = 60,
                allowedPackages = emptySet(),
                blockedDomains = emptySet(),
                pomodoroEnabled = false,
                focusMinutes = 25,
                breakMinutes = 5,
                rounds = 4,
                scheduleEnabled = true,
                scheduleTimeMinutes = secondTime,
                scheduleDaysMask = 0x7F
            )
            val candidate = existing.copy(
                id = "candidate-schedule",
                name = "جلسة متعارضة",
                scheduleTimeMinutes = firstTime
            )
            FocusProfileStore.save(context, existing)
            assertEquals(existing.id, FocusScheduleManager.findOverlappingProfile(context, candidate)?.id)
        } finally {
            prefs.edit().apply {
                if (oldProfiles == null) remove("focus_profiles") else putString("focus_profiles", oldProfiles)
            }.commit()
            FocusScheduleManager.scheduleNext(context)
        }
    }

    @Test
    fun sessionStatisticsRecordCompletionAndAreIdempotent() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val keys = listOf(
            "session_start_at",
            "stats_sessions_started",
            "stats_sessions_completed",
            "stats_sessions_stopped",
            "stats_total_elapsed_seconds",
            "stats_today_key",
            "stats_today_sessions",
            "stats_today_elapsed_seconds"
        )
        val old = keys.associateWith { key ->
            when (key) {
                "session_start_at", "stats_total_elapsed_seconds", "stats_today_elapsed_seconds" ->
                    prefs.getLong(key, Long.MIN_VALUE)
                "stats_sessions_started", "stats_sessions_completed", "stats_sessions_stopped", "stats_today_sessions" ->
                    prefs.getInt(key, Int.MIN_VALUE)
                else -> prefs.getString(key, null) ?: "__NULL__"
            }
        }
        try {
            val start = System.currentTimeMillis()
            FocusStatsManager.start(context, start)
            FocusStatsManager.finish(context, completed = true, finishedAt = start + 125_000L)
            FocusStatsManager.finish(context, completed = false, finishedAt = start + 130_000L)

            val stats = FocusStatsManager.read(context)
            assertEquals(1, stats.sessionsStarted)
            assertEquals(1, stats.sessionsCompleted)
            assertEquals(0, stats.sessionsStoppedEarly)
            assertEquals(125L, stats.totalElapsedSeconds)
        } finally {
            prefs.edit().apply {
                keys.forEach { key ->
                    when (val value = old[key]) {
                        Long.MIN_VALUE -> remove(key)
                        Int.MIN_VALUE -> remove(key)
                        "__NULL__" -> remove(key)
                        is Long -> putLong(key, value)
                        is Int -> putInt(key, value)
                        is String -> putString(key, value)
                    }
                }
            }.commit()
        }
    }

    @Test
    fun sessionStatisticsNeverCountBeyondPlannedSessionEnd() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val keys = listOf(
            "session_start_at",
            "session_end_at",
            "stats_sessions_started",
            "stats_sessions_completed",
            "stats_sessions_stopped",
            "stats_total_elapsed_seconds",
            "stats_today_key",
            "stats_today_sessions",
            "stats_today_elapsed_seconds"
        )
        val old = keys.associateWith { key ->
            when (key) {
                "session_start_at", "session_end_at",
                "stats_total_elapsed_seconds", "stats_today_elapsed_seconds" ->
                    prefs.getLong(key, Long.MIN_VALUE)
                "stats_sessions_started", "stats_sessions_completed",
                "stats_sessions_stopped", "stats_today_sessions" ->
                    prefs.getInt(key, Int.MIN_VALUE)
                else -> prefs.getString(key, null) ?: "__NULL__"
            }
        }
        try {
            val start = System.currentTimeMillis()
            FocusStatsManager.start(context, start)
            prefs.edit().putLong("session_end_at", start + 60_000L).commit()
            FocusStatsManager.finish(context, completed = false, finishedAt = start + 3_600_000L)
            assertEquals(60L, FocusStatsManager.read(context).totalElapsedSeconds)
        } finally {
            prefs.edit().apply {
                keys.forEach { key ->
                    when (val value = old[key]) {
                        Long.MIN_VALUE -> remove(key)
                        Int.MIN_VALUE -> remove(key)
                        "__NULL__" -> remove(key)
                        is Long -> putLong(key, value)
                        is Int -> putInt(key, value)
                        is String -> putString(key, value)
                    }
                }
            }.commit()
        }
    }

    @Test
    fun focusStatisticsScreenShowsOneEmptyStateWhenNoActivityExists() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldStats = prefs.all.filterKeys { it.startsWith("stats_") }
        prefs.edit().apply {
            oldStats.keys.forEach { remove(it) }
        }.commit()
        val intent = Intent(context, FocusStatsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as FocusStatsActivity
        try {
            instrumentation.waitForIdleSync()
            assertNotNull(findText(activity.window.decorView, "إحصائيات التركيز"))
            assertNotNull(findText(activity.window.decorView, "لا توجد إحصائيات بعد"))
            assertNotNull(findText(activity.window.decorView, "وليس بسجل تفصيلي لكل جلسة"))
            assertNull(findText(activity.window.decorView, "إجمالي الجلسات التي بدأت"))
            assertNull(findText(activity.window.decorView, "نشاط آخر 7 أيام"))
        } finally {
            activity.finish()
            prefs.edit().apply {
                prefs.all.keys.filter { it.startsWith("stats_") }.forEach { remove(it) }
                oldStats.forEach { (key, value) ->
                    when (value) {
                        is String -> putString(key, value)
                        is Int -> putInt(key, value)
                        is Long -> putLong(key, value)
                        else -> error("Unexpected statistics preference type for $key")
                    }
                }
            }.commit()
            instrumentation.waitForIdleSync()
        }
    }

    @Test
    fun scheduledStartScreenShowsProfileSummaryBeforeConfirmation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)
        val oldProfiles = prefs.getString("focus_profiles", null)
        try {
            val profile = FocusProfileStore.createFromCurrent(context, "اختبار موعد")
                .copy(
                    mode = "study",
                    pomodoroEnabled = true,
                    focusMinutes = 40,
                    breakMinutes = 8,
                    rounds = 3,
                    scheduleEnabled = true
                )
            FocusProfileStore.update(context, profile)
            val intent = Intent(context, ScheduledStartActivity::class.java)
                .putExtra(FocusScheduleManager.EXTRA_PROFILE_ID, profile.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val activity = instrumentation.startActivitySync(intent) as ScheduledStartActivity
            try {
                instrumentation.waitForIdleSync()
                assertNotNull(findText(activity.window.decorView, "حان وقت التركيز"))
                assertNotNull(findText(activity.window.decorView, "اختبار موعد"))
                assertNotNull(findText(activity.window.decorView, "2 ساعة و 16 دقيقة"))
                assertNotNull(findText(activity.window.decorView, "40 تركيز"))
                assertNotNull(findText(activity.window.decorView, "تأكيد وبدء الجلسة"))
                assertNotNull(findText(activity.window.decorView, "تجاهل هذا الموعد"))
            } finally {
                activity.finish()
                instrumentation.waitForIdleSync()
            }
        } finally {
            prefs.edit().apply {
                if (oldProfiles == null) remove("focus_profiles") else putString("focus_profiles", oldProfiles)
            }.commit()
            FocusScheduleManager.scheduleNext(context)
        }
    }

    @Test
    fun profilesScreenIsRegisteredAndRenders() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val profileIntent = Intent(context, FocusProfilesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val profileActivity = instrumentation.startActivitySync(profileIntent) as FocusProfilesActivity
        try {
            instrumentation.waitForIdleSync()
            assertNotNull(findText(profileActivity.window.decorView, "الملفات الشخصية"))
            assertNotNull(findText(profileActivity.window.decorView, "حفظ الإعدادات الحالية كملف"))
        } finally {
            profileActivity.finish()
            instrumentation.waitForIdleSync()
        }

        context.packageManager.getActivityInfo(
            ComponentName(context, ScheduledStartActivity::class.java),
            PackageManager.MATCH_ALL
        )

    }

    @Test
    fun usageLimitsScreenRequestsPermissionsOnlyWhenFeatureIsEnabled() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", android.content.Context.MODE_PRIVATE)

        val oldUsageEnabled = prefs.contains("usage_limits_enabled") to
            prefs.getBoolean("usage_limits_enabled", false)
        val oldRuntimeEnabled = prefs.contains(FocusRuntimeManager.KEY_ENABLED) to
            prefs.getBoolean(FocusRuntimeManager.KEY_ENABLED, true)

        fun restoreBoolean(key: String, oldValue: Pair<Boolean, Boolean>, editor: android.content.SharedPreferences.Editor) {
            if (oldValue.first) editor.putBoolean(key, oldValue.second) else editor.remove(key)
        }

        try {
            // Keep the global runtime available so this test isolates the Usage Limits
            // setting rather than the app-wide pause state.
            prefs.edit()
                .putBoolean(FocusRuntimeManager.KEY_ENABLED, true)
                .putBoolean("usage_limits_enabled", false)
                .commit()

            val disabledIntent = Intent(context, UsageLimitsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val disabledActivity = instrumentation.startActivitySync(disabledIntent) as UsageLimitsActivity
            try {
                instrumentation.waitForIdleSync()
                assertNotNull(findText(disabledActivity.window.decorView, "حدود الاستخدام اليومية"))
                assertNotNull(findText(disabledActivity.window.decorView, "تفعيل حدود الاستخدام"))
                assertNotNull(
                    findText(
                        disabledActivity.window.decorView,
                        "لن يتم طلب صلاحية إحصائيات الاستخدام قبل تفعيل حدود الاستخدام."
                    )
                )
                assertNull(
                    "Usage Access must not be requested while Usage Limits is disabled",
                    findText(disabledActivity.window.decorView, "فتح صلاحية إحصائيات الاستخدام")
                )
                assertNull(
                    "Accessibility must not be requested while Usage Limits is disabled",
                    findText(disabledActivity.window.decorView, "فتح إعدادات إمكانية الوصول")
                )
            } finally {
                disabledActivity.finish()
                instrumentation.waitForIdleSync()
            }

            prefs.edit().putBoolean("usage_limits_enabled", true).commit()
            val enabledIntent = Intent(context, UsageLimitsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val enabledActivity = instrumentation.startActivitySync(enabledIntent) as UsageLimitsActivity
            try {
                instrumentation.waitForIdleSync()
                assertNotNull(findText(enabledActivity.window.decorView, "حدود الاستخدام اليومية"))
                assertNotNull(findText(enabledActivity.window.decorView, "تفعيل حدود الاستخدام"))

                val usageAccessGranted = UsageLimitManager.isUsageAccessGranted(context)
                val usageAccessButton = findText(
                    enabledActivity.window.decorView,
                    "فتح صلاحية إحصائيات الاستخدام"
                )
                if (usageAccessGranted) {
                    assertNull("Usage Access action must be hidden when permission is already granted", usageAccessButton)
                } else {
                    assertNotNull("Usage Access action must be shown when time limits need its permission", usageAccessButton)
                }

                val accessibilityReady = FocusServiceReadiness.isAccessibilityReady(context)
                val accessibilityButton = findText(
                    enabledActivity.window.decorView,
                    "فتح إعدادات إمكانية الوصول"
                )
                if (accessibilityReady) {
                    assertNull("Accessibility action must be hidden when the service is ready", accessibilityButton)
                } else {
                    assertNotNull("Accessibility action must be shown when limits are enabled but service is not ready", accessibilityButton)
                }
            } finally {
                enabledActivity.finish()
                instrumentation.waitForIdleSync()
            }
        } finally {
            val restore = prefs.edit()
            restoreBoolean("usage_limits_enabled", oldUsageEnabled, restore)
            restoreBoolean(FocusRuntimeManager.KEY_ENABLED, oldRuntimeEnabled, restore)
            restore.commit()
            instrumentation.waitForIdleSync()
        }
    }

    private fun findSpinnerWithOptions(view: View, first: String, second: String): Spinner? {
        if (view is Spinner) {
            val adapter = view.adapter
            if (adapter != null && adapter.count >= 2 &&
                adapter.getItem(0).toString() == first &&
                adapter.getItem(1).toString() == second
            ) return view
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findSpinnerWithOptions(view.getChildAt(index), first, second)?.let { return it }
            }
        }
        return null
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

    private fun findButton(view: View, expected: String): Button? {
        if (view !is ViewGroup && view is Button && view.text?.toString() == expected) return view
        if (view is Button && view.text?.toString() == expected) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findButton(view.getChildAt(index), expected)?.let { return it }
            }
        }
        return null
    }

    private fun findText(view: View, expected: String): TextView? {
        if (view.visibility != View.VISIBLE) return null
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
