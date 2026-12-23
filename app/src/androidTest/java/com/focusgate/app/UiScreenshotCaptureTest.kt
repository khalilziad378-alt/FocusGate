package com.focusgate.app

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.Switch
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiScreenshotCaptureTest {
    private val sessionStateKeys = listOf(
        "active_session_mode",
        "focus_mode",
        "session_end_at",
        "session_end_elapsed_realtime",
        "session_boot_count",
        "session_started_at",
        "session_duration_seconds"
    )

    private data class ScreenCapture(
        val name: String,
        val activity: Class<out Activity>,
        val mode: String
    )

    @Test
    fun captureCoreScreensInLightAndDarkAndCheckResponsiveRtl() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
        val oldMode = prefs.getString(ThemeMode.KEY_APPEARANCE_MODE, ThemeMode.SYSTEM)
        val oldLegacyDark = prefs.getBoolean("dark_theme", true)
        val oldSessionState = sessionStateKeys.associateWith { prefs.all[it] }
        val oldProfiles = prefs.getString("focus_profiles", null)
        val oldSelectedProfile = prefs.getString("selected_profile_id", null)
        var profileFixtureInstalled = false
        val oldDailyStats = prefs.all.filterKeys { it.startsWith("stats_daily_") }
        prefs.edit().apply {
            oldDailyStats.keys.forEach { remove(it) }
            sessionStateKeys.forEach { remove(it) }
        }.commit()

        val screens = listOf(
            ScreenCapture("main_pomodoro", MainActivity::class.java, "study"),
            ScreenCapture("main_blocking", MainActivity::class.java, "determined"),
            ScreenCapture("main_commitment", MainActivity::class.java, "strict"),
            ScreenCapture("settings", SettingsActivity::class.java, "study"),
            ScreenCapture("profiles", FocusProfilesActivity::class.java, "study"),
            ScreenCapture("websites", WebsiteBlockerActivity::class.java, "study"),
            ScreenCapture("usage-limits", UsageLimitsActivity::class.java, "study"),
            ScreenCapture("statistics", FocusStatsActivity::class.java, "study")
        )
        try {
            for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                prefs.edit().putString(ThemeMode.KEY_APPEARANCE_MODE, mode).commit()
                for (screen in screens) {
                    prefs.edit().putString("focus_mode", screen.mode).commit()
                    if (screen.name == "profiles") {
                        prefs.edit().putString("focus_profiles", "[]").commit()
                        FocusProfileStore.save(
                            context,
                            FocusProfile(
                                id = "ui-screenshot-profile",
                                name = "جلسة تجريبية",
                                mode = "determined",
                                durationMinutes = 30,
                                allowedPackages = emptySet(),
                                blockedDomains = emptySet(),
                                pomodoroEnabled = false,
                                focusMinutes = 25,
                                breakMinutes = 5,
                                rounds = 4
                            )
                        )
                        profileFixtureInstalled = true
                    }
                    val activity = launch(instrumentation, context, screen.activity)
                    try {
                        instrumentation.waitForIdleSync()
                        Thread.sleep(200)
                        val decor = activity.window.decorView
                        if (!screen.name.startsWith("main_")) assertSystemBarInsets(activity)
                        if (screen.name.startsWith("main_")) {
                            val modeButtonLabel = when (screen.mode) {
                                "determined" -> "الحظر"
                                "strict" -> "الالتزام"
                                else -> "بومودورو"
                            }
                            val modeButton = findButton(decor, modeButtonLabel)
                                ?: throw AssertionError("Mode selector $modeButtonLabel should be present")
                            instrumentation.runOnMainSync { modeButton.performClick() }
                            instrumentation.waitForIdleSync()
                        }
                        assertEquals("${screen.name} must inherit the Arabic-first RTL layout", View.LAYOUT_DIRECTION_RTL, decor.layoutDirection)
                        assertEquals("${screen.name} must use first-strong text direction", View.TEXT_DIRECTION_FIRST_STRONG, decor.textDirection)
                        assertNotNull("${screen.name} must keep its content scrollable", findScrollView(decor))
                        assertScrollbarsDisabled(decor, screen.name)
                        if (screen.name.startsWith("main_")) {
                            assertNotNull("Main screen should show a pre-session ready state", findTextContaining(decor, "جاهز للبدء"))
                            assertNotNull("Main screen should show stored sessions for today", findTextContaining(decor, "جلسات اليوم"))
                            assertNotNull("Main screen should show stored session duration for today", findTextContaining(decor, "مدة الجلسات اليوم"))
                            val expectedModeTitle = when (screen.mode) {
                                "determined" -> "مركز الحظر"
                                "strict" -> "وضع الالتزام"
                                else -> "وضع بومودورو"
                            }
                            val expectedSessionTitle = when (screen.mode) {
                                "determined" -> "جلسة الحظر المركبة"
                                "strict" -> "جلسة الالتزام"
                                else -> "جلسة بومودورو"
                            }
                            val actualModeTitles = listOf("وضع بومودورو", "مركز الحظر", "وضع الالتزام")
                                .filter { findTextContaining(decor, it) != null }
                            val selectedModeTitle = findTextContaining(decor, expectedModeTitle)
                            assertNotNull(
                                "${screen.name} should show the selected mode title " +
                                    "(stored=${prefs.getString("focus_mode", "unset")}, visible=$actualModeTitles)",
                                selectedModeTitle
                            )
                            assertNotNull(
                                "${screen.name} should show the selected session title",
                                findTextContaining(decor, expectedSessionTitle)
                            )
                            assertNotNull(
                                "Main screen should summarize the configured session",
                                findTextContaining(
                                    decor,
                                    if (screen.name == "main_pomodoro") "الإجمالي المخطط" else "مدة الجلسة المخططة"
                                )
                            )
                            val timerRing = findView(decor, FocusTimerRingView::class.java)
                                ?: throw AssertionError("Main screen should contain the timer ring")
                            assertTrue("Idle state must not display the timer ring", !timerRing.isShown)
                        }
                        if (screen.name == "settings") {
                            val mixedText = findTextContaining(decor, "تحكم في طريقة عمل FocusGate")
                                ?: throw AssertionError("Settings should cover mixed Arabic/English text")
                            assertTrue(mixedText.text.toString().any { it in '\u0600'..'\u06FF' })
                            assertEquals(View.LAYOUT_DIRECTION_RTL, mixedText.layoutDirection)
                            val light = findButton(decor, "فاتح")
                                ?: throw AssertionError("Light theme option should be present")
                            instrumentation.runOnMainSync { light.performClick() }
                            assertTrue("Selecting light theme should update theme state", !ThemeMode.isDark(activity))
                            val dark = findButton(activity.window.decorView, "داكن")
                                ?: throw AssertionError("Dark theme option should be present")
                            instrumentation.runOnMainSync { dark.performClick() }
                            assertTrue("Selecting dark theme should update theme state", ThemeMode.isDark(activity))
                            val restoreTheme = findButton(
                                activity.window.decorView,
                                if (mode == ThemeMode.LIGHT) "فاتح" else "داكن"
                            ) ?: throw AssertionError("Current theme option should remain available")
                            instrumentation.runOnMainSync { restoreTheme.performClick() }
                            instrumentation.waitForIdleSync()
                        }
                        if (screen.name == "statistics") {
                            assertNotNull(
                                "Empty statistics should be disclosed without chart data",
                                findTextContaining(decor, "لا توجد إحصائيات بعد")
                            )
                            assertNotNull(
                                "Empty statistics should show the storage limitation",
                                findTextContaining(decor, "وليس بسجل تفصيلي لكل جلسة")
                            )
                            assertEquals(
                                "Empty statistics should not render the weekly chart",
                                null,
                                findView(decor, FocusWeeklyChartView::class.java)
                            )
                            assertEquals(
                                "Empty statistics should not render redundant performance metrics",
                                null,
                                findTextContaining(decor, "ملخص الأداء")
                            )
                        }
                        if (screen.name == "profiles") {
                            assertNotNull(
                                "Profile cards should expose the profile editing action",
                                findTextContaining(decor, "تعديل")
                            )
                            assertNotNull(
                                "Profile cards should expose schedule management",
                                findTextContaining(decor, "الجدول")
                            )
                        }
                        assertTouchTargets(activity)

                        val screenshot = instrumentation.uiAutomation.takeScreenshot()
                            ?: throw AssertionError("Emulator screenshot for $mode/${screen.name} was unavailable")
                        saveScreenshot(context, mode, screen.name, screenshot)
                        screenshot.recycle()

                        when (screen.name) {
                            "main_blocking" -> {
                                val appSearch = findEditTextWithHint(decor, "ابحث عن تطبيق...")
                                    ?: throw AssertionError("Blocking screen should expose application search")
                                val appListScroll = (appSearch.parent as? View)?.let(::findScrollView)
                                    ?: throw AssertionError("Application picker should keep results scrollable")
                                instrumentation.runOnMainSync {
                                    findScrollView(decor)?.fullScroll(View.FOCUS_DOWN)
                                }
                                val noMatchQuery = "___focusgate_no_matching_application___"
                                instrumentation.runOnMainSync {
                                    appSearch.setText(noMatchQuery)
                                }
                                waitForTextContaining(
                                    instrumentation,
                                    decor,
                                    "لا توجد تطبيقات تطابق البحث"
                                ) ?: throw AssertionError("Application picker should explain when search returns no results")
                                assertEquals(noMatchQuery, appSearch.text.toString())
                                assertEquals(0, countViews(appListScroll, ImageView::class.java))
                                instrumentation.runOnMainSync { appSearch.setText("") }
                                instrumentation.waitForIdleSync()
                                assertTrue(countViews(appListScroll, ImageView::class.java) > 0)
                                captureScreenshot(context, instrumentation, mode, "app-picker-results")
                                instrumentation.runOnMainSync {
                                    appSearch.setText(noMatchQuery)
                                }
                                waitForTextContaining(
                                    instrumentation,
                                    decor,
                                    "لا توجد تطبيقات تطابق البحث"
                                ) ?: throw AssertionError("Empty app search result should be rendered")
                                assertEquals(noMatchQuery, appSearch.text.toString())
                                assertEquals(0, countViews(appListScroll, ImageView::class.java))
                                captureScreenshot(context, instrumentation, mode, "app-picker-no-results")
                            }
                            "main_commitment" -> {
                                val slotButton = waitForButtonContaining(
                                    instrumentation,
                                    decor,
                                    "الخانة 1:"
                                ) ?: throw AssertionError("Commitment should expose its first additional app slot")
                                instrumentation.runOnMainSync { slotButton.performClick() }
                                instrumentation.waitForIdleSync()
                                captureScreenshot(context, instrumentation, mode, "commitment-app-slot")
                            }
                            "settings" -> {
                                val soundToggle = findButton(decor, "إعداد أصوات كل حدث")
                                    ?: throw AssertionError("Settings should expose the sound details control")
                                instrumentation.runOnMainSync { soundToggle.performClick() }
                                instrumentation.waitForIdleSync()
                                val defaultSound = findTextContaining(decor, "الصوت الافتراضي:")
                                assertNotNull(
                                    "Sound details should show the default sound state",
                                    defaultSound
                                )
                                defaultSound?.let { scrollIntoView(instrumentation, it) }
                                instrumentation.waitForIdleSync()
                                captureScreenshot(context, instrumentation, mode, "settings-sounds-default")
                                val permissions = findTextContaining(decor, "الصلاحيات والخصوصية")
                                    ?: throw AssertionError("Settings should group permission status")
                                scrollIntoView(instrumentation, permissions)
                                instrumentation.waitForIdleSync()
                                captureScreenshot(context, instrumentation, mode, "settings-permissions")
                            }
                            "websites" -> {
                                val privacyToggle = findButton(decor, "عرض تفاصيل الخصوصية وحدود الحظر")
                                    ?: throw AssertionError("Website screen should expose the full privacy disclosure")
                                instrumentation.runOnMainSync { privacyToggle.performClick() }
                                instrumentation.waitForIdleSync()
                                assertNotNull(
                                    "Expanded website disclosure should explain HTTPS limits",
                                    findTextContaining(decor, "لا يقرأ التطبيق محتوى الصفحات")
                                )
                                findTextContaining(decor, "لا يقرأ التطبيق محتوى الصفحات")?.let {
                                    scrollIntoView(instrumentation, it)
                                }
                                instrumentation.waitForIdleSync()
                                captureScreenshot(context, instrumentation, mode, "websites-privacy-details")
                            }
                            "profiles" -> {
                                val scheduleButton = findButton(decor, "الجدول")
                                    ?: throw AssertionError("Profile should expose schedule editing")
                                instrumentation.runOnMainSync { scheduleButton.performClick() }
                                instrumentation.waitForIdleSync()
                                captureScreenshot(context, instrumentation, mode, "profile-schedule-editor")
                            }
                        }
                    } finally {
                        activity.finish()
                        instrumentation.waitForIdleSync()
                    }
                }
                prefs.edit().putString("focus_mode", "study").commit()
                val modeActivity = launch(instrumentation, context, MainActivity::class.java)
                try {
                    instrumentation.waitForIdleSync()
                    val decor = modeActivity.window.decorView
                    val blocking = findButton(decor, "الحظر")
                        ?: throw AssertionError("Blocking mode selector should be present")
                    instrumentation.runOnMainSync { blocking.performClick() }
                    instrumentation.waitForIdleSync()
                    assertNotNull(
                        "Mode selection should update the blocking title",
                        findTextContaining(decor, "مركز الحظر")
                    )
                    assertNotNull(
                        "Mode selection should update the blocking description",
                        findTextContaining(decor, "اختر القيود التي تريد تشغيلها")
                    )
                    val commitment = findButton(decor, "الالتزام")
                        ?: throw AssertionError("Commitment mode selector should be present")
                    instrumentation.runOnMainSync { commitment.performClick() }
                    instrumentation.waitForIdleSync()
                    assertNotNull(
                        "Mode selection should update the Commitment title",
                        findTextContaining(decor, "وضع الالتزام")
                    )
                    assertNotNull(
                        "Mode selection should reveal Commitment app slots",
                        findTextContaining(decor, "التطبيقات الإضافية المسموحة")
                    )
                    val pomodoro = findButton(decor, "بومودورو")
                        ?: throw AssertionError("Pomodoro mode selector should be present")
                    instrumentation.runOnMainSync { pomodoro.performClick() }
                    instrumentation.waitForIdleSync()
                    assertNotNull(
                        "Returning to Pomodoro should update the session title",
                        findTextContaining(decor, "جلسة بومودورو")
                    )
                } finally {
                    modeActivity.finish()
                    instrumentation.waitForIdleSync()
                }
                captureCommitmentSession(instrumentation, context, mode)
            }

            try {
                setFontScale(instrumentation, 1.3f)
                executeShell(instrumentation, "wm size 320x640")
                executeShell(instrumentation, "wm density 160")
                instrumentation.waitForIdleSync()
                val largeTextActivity = launch(instrumentation, context, MainActivity::class.java)
                try {
                    instrumentation.waitForIdleSync()
                    assertTrue(
                        "Main screen should render at a large system font scale",
                        largeTextActivity.resources.configuration.fontScale >= 1.25f
                    )
                    assertNotNull("Large-font main screen must remain scrollable", findScrollView(largeTextActivity.window.decorView))

                    val viewportDp = largeTextActivity.window.decorView.width /
                        largeTextActivity.resources.displayMetrics.density
                    assertTrue("Small viewport should be at most 320dp wide: $viewportDp", viewportDp <= 320.5f)
                    val smallScreenScroll = findScrollView(largeTextActivity.window.decorView)
                        ?: throw AssertionError("Small-screen content must remain scrollable")
                    assertTrue(
                        "Main content should scroll rather than clip at 320x640",
                        smallScreenScroll.canScrollVertically(1)
                    )
                } finally {
                    largeTextActivity.finish()
                }
            } finally {
                executeShell(instrumentation, "wm size reset")
                executeShell(instrumentation, "wm density reset")
                setFontScale(instrumentation, 1f)
                instrumentation.waitForIdleSync()
            }
        } finally {
            prefs.edit().apply {
                putString(ThemeMode.KEY_APPEARANCE_MODE, oldMode ?: ThemeMode.SYSTEM)
                putBoolean("dark_theme", oldLegacyDark)
                sessionStateKeys.forEach { remove(it) }
                oldSessionState.forEach { (key, value) ->
                    when (value) {
                        is String -> putString(key, value)
                        is Long -> putLong(key, value)
                        is Int -> putInt(key, value)
                    }
                }
                if (oldProfiles == null) remove("focus_profiles") else putString("focus_profiles", oldProfiles)
                if (oldSelectedProfile == null) remove("selected_profile_id") else putString("selected_profile_id", oldSelectedProfile)
                oldDailyStats.forEach { (key, value) ->
                    when (value) {
                        is Int -> putInt(key, value)
                        is Long -> putLong(key, value)
                        else -> error("Unexpected stored statistics type for $key")
                    }
                }
            }.commit()
            if (profileFixtureInstalled) FocusScheduleManager.scheduleNext(context)
            instrumentation.waitForIdleSync()
        }
    }

    private fun launch(
        instrumentation: android.app.Instrumentation,
        context: Context,
        activityClass: Class<out Activity>
    ): Activity {
        val intent = Intent(context, activityClass)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return instrumentation.startActivitySync(intent)
    }

    private fun captureCommitmentSession(
        instrumentation: android.app.Instrumentation,
        context: Context,
        theme: String
    ) {
        val prefs = context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
        val oldValues = sessionStateKeys.associateWith { prefs.all[it] }
        try {
            prefs.edit()
                .putString("active_session_mode", "strict")
                .putString("focus_mode", "strict")
                .putInt("session_duration_seconds", 1800)
                .commit()
            SessionClock.start(context, 30 * 60 * 1000L)

            val activity = launch(instrumentation, context, CommitmentHomeActivity::class.java)
            try {
                instrumentation.waitForIdleSync()
                Thread.sleep(200)
                assertSystemBarInsets(activity)
                assertEquals(
                    "Commitment session should preserve Arabic RTL layout",
                    View.LAYOUT_DIRECTION_RTL,
                    activity.window.decorView.layoutDirection
                )
                assertEquals(
                    "Commitment session should use first-strong text direction",
                    View.TEXT_DIRECTION_FIRST_STRONG,
                    activity.window.decorView.textDirection
                )
                assertNotNull(
                    "Commitment session should show an active timer",
                    findView(activity.window.decorView, FocusTimerRingView::class.java)
                )
                assertNotNull(
                    "Commitment session should identify its mode",
                    findTextContaining(activity.window.decorView, "وضع الالتزام")
                )
                assertTouchTargets(activity)

                val screenshot = instrumentation.uiAutomation.takeScreenshot()
                    ?: throw AssertionError("Commitment session screenshot for $theme was unavailable")
                saveScreenshot(context, theme, "commitment-session", screenshot)
                screenshot.recycle()
            } finally {
                activity.finish()
                instrumentation.waitForIdleSync()
            }
        } finally {
            val editor = prefs.edit()
            sessionStateKeys.forEach { editor.remove(it) }
            oldValues.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Long -> editor.putLong(key, value)
                    is Int -> editor.putInt(key, value)
                }
            }
            editor.commit()
        }
    }

    private fun saveScreenshot(context: Context, theme: String, screen: String, bitmap: Bitmap) {
        val resolver = context.contentResolver
        val uri = resolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "${theme}_$screen.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/FocusGate"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        ) ?: throw AssertionError("Could not create screenshot entry for $theme/$screen")

        try {
            val output = resolver.openOutputStream(uri)
                ?: throw AssertionError("Could not open screenshot output for $theme/$screen")
            output.use {
                assertTrue(
                    "Could not encode screenshot for $theme/$screen",
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                )
            }
        } finally {
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null
            )
        }
    }

    private fun captureScreenshot(
        context: Context,
        instrumentation: android.app.Instrumentation,
        theme: String,
        screen: String
    ) {
        instrumentation.waitForIdleSync()
        Thread.sleep(250)
        val screenshot = instrumentation.uiAutomation.takeScreenshot()
            ?: throw AssertionError("Emulator screenshot for $theme/$screen was unavailable")
        saveScreenshot(context, theme, screen, screenshot)
        screenshot.recycle()
    }

    private fun assertScrollbarsDisabled(root: View, screen: String) {
        allScrollViews(root).forEach {
            assertTrue("$screen should not show distracting scrollbars", !it.isVerticalScrollBarEnabled)
        }
    }

    private fun allScrollViews(root: View): List<ScrollView> {
        val result = mutableListOf<ScrollView>()
        fun visit(view: View) {
            if (view is ScrollView) result += view
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) visit(view.getChildAt(index))
            }
        }
        visit(root)
        return result
    }

    private fun <T : View> countViews(root: View, viewClass: Class<T>): Int {
        var count = if (viewClass.isInstance(root)) 1 else 0
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                count += countViews(root.getChildAt(index), viewClass)
            }
        }
        return count
    }

    private fun waitForButtonContaining(
        instrumentation: android.app.Instrumentation,
        root: View,
        label: String
    ): Button? {
        repeat(50) {
            instrumentation.waitForIdleSync()
            findButtonContaining(root, label)?.takeIf { it.isEnabled }?.let { return it }
            Thread.sleep(100)
        }
        return null
    }

    private fun waitForTextContaining(
        instrumentation: android.app.Instrumentation,
        root: View,
        text: String
    ): android.widget.TextView? {
        repeat(50) {
            instrumentation.waitForIdleSync()
            findTextContaining(root, text)?.let { return it }
            Thread.sleep(100)
        }
        return null
    }

    private fun scrollIntoView(instrumentation: android.app.Instrumentation, view: View) {
        instrumentation.runOnMainSync {
            view.requestRectangleOnScreen(android.graphics.Rect(0, 0, view.width, view.height), true)
        }
    }

    private fun assertTouchTargets(activity: Activity) {
        val density = activity.resources.displayMetrics.density
        fun visit(view: View) {
            if (view.isShown && (view is Button || view is CheckBox || view is Switch) &&
                view.width > 0 && view.height > 0
            ) {
                val heightDp = view.height / density
                val label = (view as? android.widget.TextView)?.text ?: view.contentDescription
                assertTrue(
                    "${activity.javaClass.simpleName} has a control below 48dp: $label ($heightDp dp)",
                    heightDp >= 48f
                )
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) visit(view.getChildAt(index))
            }
        }
        visit(activity.window.decorView)
    }

    private fun assertSystemBarInsets(activity: Activity) {
        if (Build.VERSION.SDK_INT < 35) return
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        val root = content.getChildAt(0)
            ?: throw AssertionError("${activity.javaClass.simpleName} should have a content root")
        val insets = activity.window.decorView.rootWindowInsets
            ?: throw AssertionError("${activity.javaClass.simpleName} should receive window insets")
        val bars = insets.getInsets(WindowInsets.Type.systemBars())
        assertTrue(
            "${activity.javaClass.simpleName} content should clear the status bar",
            root.paddingTop >= bars.top
        )
        assertTrue(
            "${activity.javaClass.simpleName} content should clear the navigation bar",
            root.paddingBottom >= bars.bottom
        )
    }

    private fun findScrollView(root: View): ScrollView? {
        if (root is ScrollView) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findScrollView(root.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun <T : View> findView(root: View, viewClass: Class<T>): T? {
        if (viewClass.isInstance(root)) return viewClass.cast(root)
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findView(root.getChildAt(index), viewClass)?.let { return it }
            }
        }
        return null
    }

    private fun findTextContaining(root: View, text: String): android.widget.TextView? {
        if (!root.isShown) return null
        if (root is android.widget.TextView && root.text.contains(text)) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findTextContaining(root.getChildAt(index), text)?.let { return it }
            }
        }
        return null
    }

    private fun findButton(root: View, label: String): Button? {
        if (!root.isShown) return null
        if (root is Button && root.text.toString() == label) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findButton(root.getChildAt(index), label)?.let { return it }
            }
        }
        return null
    }

    private fun findButtonContaining(root: View, label: String): Button? {
        if (!root.isShown) return null
        if (root is Button && root.text.toString().contains(label)) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findButtonContaining(root.getChildAt(index), label)?.let { return it }
            }
        }
        return null
    }

    private fun findEditTextWithHint(root: View, hint: String): EditText? {
        if (root is EditText && root.hint?.toString()?.contains(hint) == true) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findEditTextWithHint(root.getChildAt(index), hint)?.let { return it }
            }
        }
        return null
    }

    private fun setFontScale(instrumentation: android.app.Instrumentation, scale: Float) {
        executeShell(instrumentation, "settings put system font_scale $scale")
        instrumentation.waitForIdleSync()
    }

    private fun executeShell(instrumentation: android.app.Instrumentation, command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).close()
    }
}
