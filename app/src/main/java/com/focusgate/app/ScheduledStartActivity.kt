package com.focusgate.app

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.net.VpnService
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class ScheduledStartActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private var profile: FocusProfile? = null
    private var checkingAccessibilitySettings = false
    private var checkingNotificationSettings = false
    private var continuingWithoutNotifications = false
    private var waitingForVpnConsent = false
    private var continuingWithoutVpn = false
    private var vpnStartAccepted = false
    private var startHandled = false
    private val vpnStartupHandler = Handler(Looper.getMainLooper())
    private var accessibilityStartupCheck: Runnable? = null
    private var notificationStartupCheck: Runnable? = null
    private var vpnStartupCheck: Runnable? = null
    private var dark = true
    private val bg get() = FocusPalette.background(dark)
    private val surface get() = FocusPalette.surface(dark)
    private val primaryText get() = FocusPalette.primaryText(dark)
    private val secondaryText get() = FocusPalette.secondaryText(dark)
    private val accent get() = FocusPalette.accent(dark)
    private val border get() = FocusPalette.border(dark)

    override fun onCreate(savedInstanceState: Bundle?) {
        dark = ThemeMode.isDark(this)
        setTheme(ThemeMode.themeResourceId(dark))
        super.onCreate(savedInstanceState)
        ThemeMode.applyWindow(this, dark)
        val profileId = intent.getStringExtra(FocusScheduleManager.EXTRA_PROFILE_ID)
        profile = FocusProfileStore.all(this).firstOrNull { it.id == profileId }
        if (profile == null) {
            Toast.makeText(this, "لم يعد ملف التركيز موجودًا.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        dark = ThemeMode.isDark(this)
        prefs.edit().putBoolean("dark_theme", dark).apply()
        buildScheduleScreen(profile!!)

    }

    override fun onDestroy() {
        accessibilityStartupCheck?.let(vpnStartupHandler::removeCallbacks)
        accessibilityStartupCheck = null
        notificationStartupCheck?.let(vpnStartupHandler::removeCallbacks)
        notificationStartupCheck = null
        vpnStartupCheck?.let(vpnStartupHandler::removeCallbacks)
        vpnStartupCheck = null
        super.onDestroy()
    }

    private fun buildScheduleScreen(item: FocusProfile) {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(22))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                FocusPalette.backgroundGradient(dark)
            )
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        scroll.addView(content, android.view.ViewGroup.LayoutParams(-1, -2))

        content.addView(TextView(this).apply {
            text = "FOCUSGATE"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(FocusPalette.accentText(dark))
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
        })
        content.addView(TextView(this).apply {
            text = "حان وقت التركيز"
            textSize = 25f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            gravity = Gravity.CENTER
        })
        content.addView(TextView(this).apply {
            text = "موعد جلسة مجدولة"
            textSize = 12f
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(17))
        })

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                FocusPalette.chartGradient(dark)
            ).apply { cornerRadius = dp(22).toFloat() }
        }
        hero.addView(TextView(this).apply {
            text = item.name
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        val modeName = when (item.mode) {
            "determined" -> "وضع الحظر"
            "strict" -> "وضع الالتزام"
            else -> "وضع بومودورو"
        }
        hero.addView(TextView(this).apply {
            text = modeName
            textSize = 12f
            setTextColor(FocusPalette.accentText(dark))
            setPadding(0, dp(5), 0, dp(12))
        })
        val usesPomodoro = usesPomodoro(item)
        val plannedSeconds = if (usesPomodoro) {
            (item.focusMinutes * item.rounds + item.breakMinutes * (item.rounds - 1)) * 60
        } else item.durationSeconds
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        details.addView(detailTile("المدة الكاملة", SessionDuration.formatLabel(plannedSeconds)), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        details.addView(detailTile("التطبيقات", if (item.mode == MODE_STUDY) "غير محظورة" else item.allowedPackages.size.toString() + " محدد"), LinearLayout.LayoutParams(0, -2, 1f))
        hero.addView(details)
        if (usesPomodoro) {
            hero.addView(TextView(this).apply {
                text = item.focusMinutes.toString() + " تركيز · " + item.breakMinutes + " راحة · " + item.rounds + " جولات"
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(10), 0, 0)
            })
        }
        val heroLp = LinearLayout.LayoutParams(-1, -2)
        heroLp.bottomMargin = dp(14)
        content.addView(hero, heroLp)

        val permissions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = rounded(surface, border)
        }
        permissions.addView(TextView(this).apply {
            text = "قبل البدء"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        val accessibilityOk = !requiresAppBlocking(item) || FocusServiceReadiness.isAccessibilityReady(this)
        permissions.addView(TextView(this).apply {
            text = if (accessibilityOk) "صلاحية حظر التطبيقات: جاهزة أو غير مطلوبة لهذا الوضع."
            else "تحتاج إلى تفعيل خدمة إمكانية الوصول قبل بدء الحظر."
            textSize = 12f
            setTextColor(if (accessibilityOk) secondaryText else FocusPalette.warning(dark))
            setPadding(0, dp(5), 0, 0)
        })
        if (requiresWebsiteBlocking(item)) {
            permissions.addView(TextView(this).apply {
                text = "حظر المواقع مفعّل لهذا الملف: " + item.blockedDomains.size + " نطاقًا. يحتاج إذن VPN."
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(5), 0, 0)
            })
        }
        if (item.mode == MODE_STRICT) {
            val adminReady = FocusServiceReadiness.isDeviceAdminActive(this)
            permissions.addView(TextView(this).apply {
                text = if (adminReady) "حماية مسؤول الجهاز: مفعّلة."
                else "حماية مسؤول الجهاز: تحتاج تفعيلًا قبل وضع الالتزام."
                textSize = 12f
                setTextColor(if (adminReady) secondaryText else FocusPalette.warning(dark))
                setPadding(0, dp(5), 0, 0)
            })
        }
        if (item.mode == MODE_BLOCKING && item.blockAppsEnabled && item.blockNotificationsEnabled) {
            val ready = FocusServiceReadiness.isNotificationListenerReady(this)
            val hasAccess = hasNotificationListenerAccess()
            val supported = FocusServiceReadiness.isNotificationListenerSupported(this)
            permissions.addView(TextView(this).apply {
                text = when {
                    !supported -> "تأجيل الإشعارات: غير مدعوم على جهاز منخفض الذاكرة بهذا الإصدار."
                    ready -> "تأجيل الإشعارات: الخدمة متصلة."
                    !hasAccess -> "تأجيل الإشعارات: يحتاج إذن الوصول."
                    else -> "تأجيل الإشعارات: الإذن ممنوح لكن الخدمة غير متصلة."
                }
                textSize = 12f
                setTextColor(if (ready) secondaryText else FocusPalette.warning(dark))
                setPadding(0, dp(5), 0, 0)
            })
        }
        if (item.mode == MODE_BLOCKING) {
            val features = buildList {
                if (item.blockAppsEnabled) add("التطبيقات")
                if (item.blockWebsitesEnabled) add("المواقع")
                if (item.blockAppsEnabled && item.blockNotificationsEnabled) add("الإشعارات")
                if (item.blockPomodoroEnabled) add("بومودورو")
            }
            permissions.addView(TextView(this).apply {
                text = if (features.isEmpty()) "لا توجد قيود مفعّلة في هذا الملف."
                else "مكوّنات الحظر: " + features.joinToString(" · ")
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(5), 0, 0)
            })
        }
        val permissionLp = LinearLayout.LayoutParams(-1, -2)
        permissionLp.bottomMargin = dp(14)
        content.addView(permissions, permissionLp)

        val start = Button(this).apply {
            styleButton(this, true)
            text = "تأكيد وبدء الجلسة"
            setOnClickListener { showStartPrompt() }
        }
        content.addView(start, LinearLayout.LayoutParams(-1, dp(52)))
        val cancel = Button(this).apply {
            styleButton(this, false)
            text = "تجاهل هذا الموعد"
            setOnClickListener { finish() }
        }
        val cancelLp = LinearLayout.LayoutParams(-1, dp(48))
        cancelLp.topMargin = dp(8)
        content.addView(cancel, cancelLp)

        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        ThemeMode.applySystemBarInsets(page)
        setContentView(page)
    }

    private fun detailTile(label: String, value: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(10), dp(9), dp(10), dp(9))
        background = rounded(bg, border)
        addView(TextView(this@ScheduledStartActivity).apply {
            text = label
            textSize = 11f
            setTextColor(secondaryText)
        })
        addView(TextView(this@ScheduledStartActivity).apply {
            text = value
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            setPadding(0, dp(3), 0, 0)
        })
    }

    private fun rounded(color: Int, stroke: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(15).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun styleButton(button: Button, primary: Boolean) {
        FocusUiComponents.styleButton(
            this,
            button,
            dark,
            primary,
            horizontalPaddingDp = 12,
            verticalPaddingDp = 7,
            cornerRadiusDp = 15
        )
        button.textSize = 13f
    }

    private fun showStartPrompt() {
        val item = profile ?: return finish()
        // The persisted wall-clock mirror can be stale after a cleared or expired session.
        // Only a valid SessionClock deadline represents a currently active session.
        if (SessionClock.isActive(this)) {
            AlertDialog.Builder(this)
                .setTitle("هناك جلسة نشطة بالفعل")
                .setMessage("لن يستبدل FocusGate الجلسة الحالية بالملف المجدول «" + item.name + "».")
                .setPositiveButton("حسنًا") { _, _ -> finish() }
                .show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("حان موعد " + item.name)
            .setMessage(
                "المدة: " + SessionDuration.formatLabel(scheduledDurationSeconds(item)) + ". " +
                    "هل تريد بدء جلسة التركيز الآن؟"
            )
            .setPositiveButton("بدء الجلسة") { _, _ -> ensureRequiredPermissions() }
            .setNegativeButton("لاحقًا") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun ensureRequiredPermissions() {
        val item = profile ?: return finish()
        if (item.mode == MODE_STRICT && !FocusServiceReadiness.isDeviceAdminActive(this)) {
            showDeviceAdminRequiredDialog()
            return
        }
        if (requiresAppBlocking(item) && !FocusServiceReadiness.isAccessibilityReady(this)) {
            if (FocusServiceReadiness.isAccessibilityEnabled(this)) {
                // The OS has enabled the service but may still be reconnecting it.
                // Give onServiceConnected a short bounded window before refusing.
                waitForAccessibilityStartup()
            } else {
                showAccessibilitySettingsDialog()
            }
            return
        }
        requestNotificationAccessIfNeeded(item)
    }

    private fun requestNotificationAccessIfNeeded(item: FocusProfile) {
        if (item.mode != MODE_BLOCKING || !item.blockAppsEnabled || !item.blockNotificationsEnabled ||
            continuingWithoutNotifications
        ) {
            requestVpnIfNeeded()
            return
        }
        if (!FocusServiceReadiness.isNotificationListenerSupported(this)) {
            showNotificationFallbackDialog()
            return
        }
        if (FocusServiceReadiness.isNotificationListenerReady(this)) {
            requestVpnIfNeeded()
            return
        }
        if (hasNotificationListenerAccess()) {
            waitForNotificationListenerStartup()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("إذن الإشعارات مطلوب")
            .setMessage("هذا الملف يتضمن تأجيل إشعارات التطبيقات المحظورة. امنح إذن الوصول إلى الإشعارات، أو تابع دون هذه الميزة.")
            .setPositiveButton("فتح إعدادات الإشعارات") { _, _ ->
                checkingNotificationSettings = true
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (_: Exception) {
                    checkingNotificationSettings = false
                    showNotificationFallbackDialog()
                }
            }
            .setNeutralButton("المتابعة دون الإشعارات") { _, _ ->
                continuingWithoutNotifications = true
                requestVpnIfNeeded()
            }
            .setNegativeButton("إلغاء") { _, _ -> finish() }
            .show()
    }

    override fun onResume() {
        super.onResume()
        val item = profile ?: return
        if (checkingAccessibilitySettings) {
            checkingAccessibilitySettings = false
            waitForAccessibilityStartup()
        } else if (checkingNotificationSettings) {
            checkingNotificationSettings = false
            if (!hasNotificationListenerAccess()) {
                showNotificationFallbackDialog()
            } else {
                waitForNotificationListenerStartup()
            }
        }
    }

    private fun waitForNotificationListenerStartup() {
        if (!ensureRuntimeEnabled()) return
        notificationStartupCheck?.let(vpnStartupHandler::removeCallbacks)
        var attempts = 0
        val check = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) {
                    notificationStartupCheck = null
                    return
                }
                if (!ensureRuntimeEnabled()) {
                    notificationStartupCheck = null
                    return
                }
                if (FocusServiceReadiness.isNotificationListenerReady(this@ScheduledStartActivity)) {
                    notificationStartupCheck = null
                    requestVpnIfNeeded()
                    return
                }
                attempts += 1
                if (attempts >= 20) {
                    notificationStartupCheck = null
                    showNotificationFallbackDialog()
                } else {
                    vpnStartupHandler.postDelayed(this, 250L)
                }
            }
        }
        notificationStartupCheck = check
        vpnStartupHandler.post(check)
    }

    private fun showNotificationFallbackDialog() {
        val message = when {
            !FocusServiceReadiness.isNotificationListenerSupported(this) ->
                "يصنّف Android هذا الجهاز منخفض الذاكرة، ولا يتيح ربط Notification Listener على Android 10. يمكنك متابعة الجلسة دون تأجيل الإشعارات أو إلغاء الموعد."
            !hasNotificationListenerAccess() ->
                "لم يتم منح إذن الوصول إلى الإشعارات. يمكنك متابعة الجلسة دون تأجيل الإشعارات أو إلغاء الموعد."
            else ->
                "الإذن ممنوح، لكن خدمة تأجيل الإشعارات لم تتصل خلال المهلة. يمكنك إعادة تفعيلها من إعدادات Android، أو متابعة الجلسة دون هذه الميزة."
        }
        AlertDialog.Builder(this)
            .setTitle("تأجيل الإشعارات غير متاح")
            .setMessage(message)
            .setPositiveButton("المتابعة دون الإشعارات") { _, _ ->
                continuingWithoutNotifications = true
                requestVpnIfNeeded()
            }
            .apply {
                if (FocusServiceReadiness.isNotificationListenerSupported(this@ScheduledStartActivity)) {
                    setNeutralButton("فتح إعدادات الإشعارات") { _, _ ->
                        checkingNotificationSettings = true
                        try {
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        } catch (_: Exception) {
                            checkingNotificationSettings = false
                            finish()
                        }
                    }
                }
            }
            .setNegativeButton("إلغاء") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun showDeviceAdminRequiredDialog() {
        AlertDialog.Builder(this)
            .setTitle("تفعيل حماية إزالة التطبيق")
            .setMessage(
                "وضع الالتزام يتطلب تفعيل طبقة مسؤول الجهاز، مثل بدء وضع الالتزام يدويًا. " +
                    "تضيف هذه الطبقة خطوة تعطيل صريحة قبل إزالة التطبيق، لكنها لا تمنع مالك الهاتف من استعادة التحكم من إعدادات Android."
            )
            .setPositiveButton("تفعيل الحماية") { _, _ ->
                val component = ComponentName(this, FocusGateAdminReceiver::class.java)
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
                    .putExtra(
                        DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        "يستخدم FocusGate مسؤول الجهاز لإظهار تحذير صريح عند طلب تعطيل حماية إزالة التطبيق."
                    )
                try {
                    startActivityForResult(intent, REQUEST_DEVICE_ADMIN)
                } catch (_: Exception) {
                    Toast.makeText(this, "تعذر فتح شاشة حماية مسؤول الجهاز.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("إلغاء") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun showAccessibilitySettingsDialog() {
        AlertDialog.Builder(this)
            .setTitle("حظر التطبيقات غير مفعّل")
            .setMessage(
                "يحتاج هذا الملف إلى تفعيل خدمة إمكانية الوصول في Android. " +
                    "لن تبدأ الجلسة قبل التأكد من اتصال الخدمة فعليًا."
            )
            .setPositiveButton("فتح إعدادات الحظر") { _, _ ->
                checkingAccessibilitySettings = true
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (_: Exception) {
                    checkingAccessibilitySettings = false
                    showCannotBlockDialog()
                }
            }
            .setNegativeButton("إلغاء") { _, _ -> finish() }
            .show()
    }

    private fun waitForAccessibilityStartup() {
        if (!ensureRuntimeEnabled()) return
        val item = profile ?: return finish()
        accessibilityStartupCheck?.let(vpnStartupHandler::removeCallbacks)
        var attempts = 0
        val check = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) {
                    accessibilityStartupCheck = null
                    return
                }
                if (!ensureRuntimeEnabled()) {
                    accessibilityStartupCheck = null
                    return
                }
                if (!requiresAppBlocking(item) || FocusServiceReadiness.isAccessibilityReady(this@ScheduledStartActivity)) {
                    accessibilityStartupCheck = null
                    requestNotificationAccessIfNeeded(item)
                    return
                }
                attempts += 1
                if (attempts >= 20) {
                    accessibilityStartupCheck = null
                    showCannotBlockDialog()
                } else {
                    vpnStartupHandler.postDelayed(this, 250L)
                }
            }
        }
        accessibilityStartupCheck = check
        vpnStartupHandler.post(check)
    }

    private fun showCannotBlockDialog() {
        val message = if (!FocusServiceReadiness.isAccessibilityEnabled(this)) {
            "لم يتم تفعيل خدمة إمكانية الوصول. لم تبدأ الجلسة حتى لا يظهر لك أن التطبيقات محظورة وهي ليست كذلك."
        } else {
            "خدمة إمكانية الوصول مفعّلة، لكن اتصالها لم يتأكد خلال المهلة. لم تبدأ الجلسة حتى لا يظهر لك أن التطبيقات محظورة وهي ليست كذلك."
        }
        AlertDialog.Builder(this)
            .setTitle("خدمة حظر التطبيقات غير جاهزة")
            .setMessage(message)
            .setPositiveButton("إعادة المحاولة") { _, _ -> ensureRequiredPermissions() }
            .setNegativeButton("فتح الإعدادات") { _, _ ->
                checkingAccessibilitySettings = true
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (_: Exception) {
                    checkingAccessibilitySettings = false
                    finish()
                }
            }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun ensureRuntimeEnabled(): Boolean {
        if (FocusRuntimeManager.isEnabled(this)) return true
        AlertDialog.Builder(this)
            .setTitle("خدمات FocusGate متوقفة")
            .setMessage("تم إيقاف خدمات FocusGate. أعد تشغيلها من الإعدادات قبل بدء ملف مجدول.")
            .setPositiveButton("فتح الإعدادات") { _, _ ->
                startActivity(Intent(this, SettingsActivity::class.java))
            }
            .setNegativeButton("إغلاق") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
        return false
    }

    private fun requestVpnIfNeeded() {
        if (!ensureRuntimeEnabled()) return
        val item = profile ?: return finish()
        if (!requiresWebsiteBlocking(item)) {
            startScheduledSession()
            return
        }
        if (item.blockedDomains.isEmpty()) {
            showNoWebsiteDomainsDialog()
            return
        }

        val consent = VpnService.prepare(this)
        if (consent != null) {
            waitingForVpnConsent = true
            try {
                startActivityForResult(consent, REQUEST_VPN_CONSENT)
            } catch (_: Exception) {
                waitingForVpnConsent = false
                showVpnFallbackDialog()
            }
        } else {
            val started = FocusProfileVpnController.startIfAlreadyAuthorized(this)
            if (started) {
                waitForVpnStartup()
            } else {
                showVpnFallbackDialog()
            }
        }
    }

    @Deprecated("Handled for Android consent activities")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_DEVICE_ADMIN) {
            if (FocusServiceReadiness.isDeviceAdminActive(this)) {
                ensureRequiredPermissions()
            } else {
                showDeviceAdminRequiredDialog()
            }
            return
        }
        if (requestCode != REQUEST_VPN_CONSENT || !waitingForVpnConsent) return
        waitingForVpnConsent = false
        if (!ensureRuntimeEnabled()) return
        if (resultCode == RESULT_OK) {
            if (FocusProfileVpnController.startIfAlreadyAuthorized(this)) {
                waitForVpnStartup()
            } else {
                showVpnFallbackDialog()
            }
        } else {
            showVpnFallbackDialog()
        }
    }

    private fun waitForVpnStartup() {
        if (!ensureRuntimeEnabled()) return
        vpnStartupCheck?.let(vpnStartupHandler::removeCallbacks)
        vpnStartAccepted = false
        var attempts = 0
        val check = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) {
                    vpnStartupCheck = null
                    return
                }
                if (!ensureRuntimeEnabled()) {
                    vpnStartupCheck = null
                    return
                }
                if (FocusServiceReadiness.isVpnReady(this@ScheduledStartActivity)) {
                    vpnStartupCheck = null
                    vpnStartAccepted = true
                    startScheduledSession()
                    return
                }
                attempts += 1
                if (attempts >= 10) {
                    vpnStartupCheck = null
                    showVpnFallbackDialog()
                } else {
                    vpnStartupHandler.postDelayed(this, 500L)
                }
            }
        }
        vpnStartupCheck = check
        vpnStartupHandler.postDelayed(check, 250L)
    }

    private fun showNoWebsiteDomainsDialog() {
        AlertDialog.Builder(this)
            .setTitle("قائمة المواقع فارغة")
            .setMessage("هذا الملف يطلب حظر المواقع، لكنه لا يحتوي نطاقات محفوظة. يمكنك تعديل الملف وإضافة المواقع، أو بدء الجلسة دون حظر المواقع.")
            .setPositiveButton("البدء دون حظر المواقع") { _, _ ->
                continuingWithoutVpn = true
                startScheduledSession()
            }
            .setNegativeButton("إلغاء", null)
            .setOnCancelListener { finish() }
            .show()
    }

    private fun showVpnFallbackDialog() {
        AlertDialog.Builder(this)
            .setTitle("حظر المواقع لم يبدأ")
            .setMessage("لم يتم منح إذن VPN. يمكنك بدء الجلسة دون حظر المواقع، أو إلغاء البدء والرجوع إلى إعدادات الملف.")
            .setPositiveButton("البدء دون حظر المواقع") { _, _ ->
                continuingWithoutVpn = true
                startScheduledSession()
            }
            .setNegativeButton("إلغاء") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun startScheduledSession() {
        if (startHandled) return
        if (!ensureRuntimeEnabled()) return
        val item = profile ?: return finish()

        if (item.mode == MODE_STRICT && !FocusServiceReadiness.isDeviceAdminActive(this)) {
            showDeviceAdminRequiredDialog()
            return
        }
        if (requiresAppBlocking(item) && !FocusServiceReadiness.isAccessibilityReady(this)) {
            showCannotBlockDialog()
            return
        }
        if (item.mode == MODE_BLOCKING && item.blockAppsEnabled && item.blockNotificationsEnabled &&
            !continuingWithoutNotifications && !FocusServiceReadiness.isNotificationListenerReady(this)
        ) {
            showNotificationFallbackDialog()
            return
        }

        // Do not let a stale wall-clock mirror block a scheduled start.
        if (SessionClock.isActive(this)) {
            Toast.makeText(this, "هناك جلسة أخرى نشطة بالفعل.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        startHandled = true
        FocusProfileStore.apply(this, item)

        if (requiresWebsiteBlocking(item) &&
            !continuingWithoutVpn &&
            (!vpnStartAccepted || !FocusServiceReadiness.isVpnReady(this))
        ) {
            // Consent was granted, but VPN startup can still fail on a device.
            startHandled = false
            showVpnFallbackDialog()
            return
        }
        val durationSeconds = scheduledDurationSeconds(item)
        val usePomodoro = usesPomodoro(item)
        if (item.mode == MODE_STRICT) CommitmentUsageStore.reset(this)
        val sessionStartedAt = System.currentTimeMillis()
        // Finish any prior stats record before writing the new session_start_at.
        FocusStatsManager.start(this, sessionStartedAt)
        prefs.edit()
            .putString(KEY_ACTIVE_SESSION_MODE, item.mode)
            .putBoolean(KEY_BLOCK_APPS_ENABLED, requiresAppBlocking(item))
            .putBoolean(KEY_BLOCK_WEBSITES_ENABLED, requiresWebsiteBlocking(item) && !continuingWithoutVpn)
            .putBoolean(KEY_BLOCK_POMODORO_ENABLED, item.mode == MODE_BLOCKING && item.blockPomodoroEnabled)
            .putBoolean(KEY_SESSION_FILTER_NOTIFICATIONS,
                item.mode == MODE_BLOCKING && item.blockAppsEnabled && item.blockNotificationsEnabled &&
                    !continuingWithoutNotifications &&
                    FocusServiceReadiness.isNotificationListenerReady(this))
            .putBoolean(KEY_POMODORO_ENABLED, usePomodoro)
            .putInt(KEY_POMODORO_FOCUS, item.focusMinutes.coerceIn(1, 180))
            .putInt(KEY_POMODORO_BREAK, item.breakMinutes.coerceIn(1, 60))
            .putInt(KEY_POMODORO_ROUNDS, item.rounds.coerceIn(1, 12))
            .putInt(KEY_POMODORO_CURRENT_ROUND, 1)
            .putBoolean(KEY_POMODORO_IS_BREAK, false)
            .putInt(KEY_DURATION, (durationSeconds + 59) / 60)
            .putInt(KEY_DURATION_SECONDS, durationSeconds)
            .putLong(KEY_SESSION_STARTED_AT, sessionStartedAt)
            .apply()
        SessionClock.start(this, durationSeconds * 1_000L, sessionStartedAt)

        val service = Intent(this, FocusSessionService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(service)
            } else {
                startService(service)
            }
            FocusSoundController.play(this, FocusSoundController.Cue.START)
            Toast.makeText(this, "بدأت جلسة " + item.name, Toast.LENGTH_LONG).show()
            finish()
        } catch (_: Exception) {
            FocusStatsManager.finish(this, completed = false)
            prefs.edit()
                .remove(KEY_SESSION_STARTED_AT)
                .remove(KEY_ACTIVE_SESSION_MODE)
                .remove("strict_exit_unlock_at")
                .putBoolean(KEY_SESSION_FILTER_NOTIFICATIONS, false)
                .putBoolean(KEY_POMODORO_ENABLED, false)
                .apply()
            SessionClock.clear(this)
            if (item.mode == MODE_STRICT) CommitmentUsageStore.reset(this)
            startHandled = false
            AlertDialog.Builder(this)
                .setTitle("تعذر بدء الجلسة")
                .setMessage("لم يسمح Android بتشغيل خدمة المؤقت في الخلفية. افتح FocusGate وابدأ الملف من داخله.")
                .setPositiveButton("إغلاق") { _, _ -> finish() }
                .show()
        }
    }

    private fun requiresAppBlocking(item: FocusProfile): Boolean =
        item.mode == MODE_STRICT ||
            (item.mode == MODE_BLOCKING && item.blockAppsEnabled)

    private fun requiresWebsiteBlocking(item: FocusProfile): Boolean =
        item.mode == MODE_BLOCKING && item.blockWebsitesEnabled

    private fun usesPomodoro(item: FocusProfile): Boolean = when (item.mode) {
        MODE_STUDY -> item.pomodoroEnabled
        MODE_BLOCKING -> item.blockPomodoroEnabled
        else -> false
    }

    private fun hasNotificationListenerAccess(): Boolean =
        FocusServiceReadiness.isNotificationListenerAccessGranted(this)

    private fun scheduledDurationSeconds(item: FocusProfile): Int = if (usesPomodoro(item)) {
        item.focusMinutes.coerceIn(1, 180) * 60
    } else {
        item.durationSeconds.coerceIn(1, SessionDuration.MAX_SECONDS)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_VPN_CONSENT = 7501
        private const val REQUEST_DEVICE_ADMIN = 7502
        private const val MODE_STUDY = "study"
        private const val MODE_BLOCKING = "determined"
        private const val MODE_STRICT = "strict"
        private const val KEY_SESSION_STARTED_AT = "session_start_at"
        private const val KEY_ACTIVE_SESSION_MODE = "active_session_mode"
        private const val KEY_BLOCK_APPS_ENABLED = "block_apps_enabled"
        private const val KEY_BLOCK_WEBSITES_ENABLED = "block_websites_in_session"
        private const val KEY_BLOCK_POMODORO_ENABLED = "block_pomodoro_enabled"
        private const val KEY_FILTER_NOTIFICATIONS = "mute_blocked_app_notifications"
        private const val KEY_SESSION_FILTER_NOTIFICATIONS = "session_mute_blocked_notifications"
        private const val KEY_DURATION = "session_duration_minutes"
        private const val KEY_DURATION_SECONDS = "session_duration_seconds"
        private const val KEY_POMODORO_ENABLED = "pomodoro_enabled"
        private const val KEY_POMODORO_FOCUS = "pomodoro_focus_minutes"
        private const val KEY_POMODORO_BREAK = "pomodoro_break_minutes"
        private const val KEY_POMODORO_ROUNDS = "pomodoro_rounds"
        private const val KEY_POMODORO_CURRENT_ROUND = "pomodoro_current_round"
        private const val KEY_POMODORO_IS_BREAK = "pomodoro_is_break"
    }
}
