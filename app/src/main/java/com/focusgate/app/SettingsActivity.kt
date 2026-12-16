package com.focusgate.app

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.content.ComponentName
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.graphics.Typeface
import android.net.Uri
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Switch
import android.widget.Toast

class SettingsActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private var dark = true
    private val bg get() = FocusPalette.background(dark)
    private val surface get() = FocusPalette.surface(dark)
    private val primaryText get() = FocusPalette.primaryText(dark)
    private val secondaryText get() = FocusPalette.secondaryText(dark)
    private val accent get() = FocusPalette.accent(dark)
    private val border get() = FocusPalette.border(dark)

    private var hasResumedOnce = false

    override fun onCreate(savedInstanceState: Bundle?) {
        dark = ThemeMode.isDark(this)
        setTheme(ThemeMode.themeResourceId(dark))
        super.onCreate(savedInstanceState)
        ThemeMode.applyWindow(this, dark)
        prefs.edit().putBoolean("dark_theme", dark).apply()
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        if (hasResumedOnce) {
            dark = ThemeMode.isDark(this)
            ThemeMode.applyWindow(this, dark)
            prefs.edit().putBoolean("dark_theme", dark).apply()
            buildScreen()
        }
        hasResumedOnce = true
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(20))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.backgroundGradient(dark))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.backgroundGradient(dark))
        }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content, android.view.ViewGroup.LayoutParams(-1, -2))

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "الإعدادات"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(Button(this).apply {
            styleButton(this, false)
            text = "رجوع"
            setOnClickListener { finish() }
        })
        content.addView(header)
        content.addView(TextView(this).apply {
            text = "تحكم في طريقة عمل FocusGate وصلاحياته."
            textSize = 13f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, dp(16))
        })

        val appearance = card()
        appearance.addView(TextView(this).apply {
            text = "مظهر التطبيق"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        appearance.addView(TextView(this).apply {
            text = "غيّر مظهر FocusGate وحده دون التأثير في إعدادات مظهر Android."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(9))
        })
        val appearanceOptions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val selectedAppearance = ThemeMode.selectedMode(this)
        listOf(
            "النظام" to ThemeMode.SYSTEM,
            "فاتح" to ThemeMode.LIGHT,
            "داكن" to ThemeMode.DARK
        ).forEachIndexed { index, (label, mode) ->
            appearanceOptions.addView(Button(this).apply {
                styleButton(this, selectedAppearance == mode)
                text = label
                textSize = 12f
                minWidth = 0
                setOnClickListener {
                    prefs.edit().putString(ThemeMode.KEY_APPEARANCE_MODE, mode).apply()
                    dark = ThemeMode.isDark(this@SettingsActivity)
                    ThemeMode.applyWindow(this@SettingsActivity, dark)
                    prefs.edit().putBoolean("dark_theme", dark).apply()
                    buildScreen()
                }
            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                if (index < 2) marginEnd = dp(6)
            })
        }
        appearance.addView(appearanceOptions)
        content.addView(appearance)

        content.addView(section("إدارة التركيز"))
        val focusCard = card()
        focusCard.addView(settingRow(
            "الملفات والجداول",
            "أنشئ أوضاعًا مستقلة للمذاكرة والحظر، وحدد الأيام والمواعيد.",
            "فتح الملفات"
        ) { startActivity(Intent(this, FocusProfilesActivity::class.java)) })
        focusCard.addView(separator())
        focusCard.addView(settingRow(
            "حدود الاستخدام اليومية",
            "ضع حدًا للوقت أو عدد مرات فتح التطبيق في اليوم.",
            "إدارة الحدود"
        ) { startActivity(Intent(this, UsageLimitsActivity::class.java)) })
        focusCard.addView(separator())
        focusCard.addView(settingRow(
            "إحصائيات التركيز",
            "راجع الجلسات التي بدأت أو اكتملت والوقت المسجل.",
            "عرض الإحصائيات"
        ) { startActivity(Intent(this, FocusStatsActivity::class.java)) })
        content.addView(focusCard)

        content.addView(section("الصوت والتنبيهات"))
        val soundCard = card()
        val soundStatus = TextView(this).apply {
            text = "لم يتم اختبار صوت FocusGate بعد."
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(8))
        }
        val soundSwitch = Switch(this).apply {
            text = "أصوات الجلسة"
            textSize = 14f
            setTextColor(primaryText)
            isChecked = prefs.getBoolean("focus_sounds_enabled", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("focus_sounds_enabled", checked).apply()
                if (checked) {
                    soundStatus.text = "جارٍ اختبار الصوت..."
                    FocusSoundController.play(this@SettingsActivity, FocusSoundController.Cue.PREVIEW) { success, message ->
                        soundStatus.text = message
                        soundStatus.setTextColor(if (success) FocusPalette.success(dark) else FocusPalette.danger(dark))
                    }
                } else {
                    FocusSoundController.stopAll()
                    soundStatus.text = "أصوات الجلسة متوقفة."
                    soundStatus.setTextColor(secondaryText)
                }
            }
        }
        soundCard.addView(soundSwitch)
        soundCard.addView(TextView(this).apply {
            text = "تنبيه مختلف عند البداية والراحة والعودة للتركيز واكتمال الجلسة. زر التجربة يشغّل النغمات الأربع بالتتابع، ولا يعلن اكتمالها إلا بعد انتهاء مسار التشغيل برمجيًا. الصوت محلي ولا يحتاج إلى إنترنت."
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(8))
        })
        val soundTestButton = Button(this)
        soundTestButton.apply {
            styleButton(this, false)
            text = "تجربة الصوت"
            setOnClickListener {
                if (soundSwitch.isChecked) {
                    isEnabled = false
                    soundStatus.text = "جارٍ اختبار نغمات الجلسة الأربع..."
                    FocusSoundController.playSessionSoundDemo(this@SettingsActivity) { success, message ->
                        soundTestButton.isEnabled = true
                        soundStatus.text = message
                        soundStatus.setTextColor(if (success) FocusPalette.success(dark) else FocusPalette.danger(dark))
                    }
                } else {
                    soundStatus.text = "فعّل أصوات الجلسة أولًا."
                    soundStatus.setTextColor(FocusPalette.danger(dark))
                }
            }
        }
        soundCard.addView(soundTestButton)
        soundCard.addView(soundStatus)
        content.addView(soundCard)

        content.addView(section("إشعارات التطبيقات أثناء الجلسة"))
        val notificationAccessGranted = getSystemService(android.app.NotificationManager::class.java)
            .isNotificationListenerAccessGranted(
                ComponentName(this, FocusGateNotificationListenerService::class.java)
            )
        if (!notificationAccessGranted) {
            // Revoked access must also turn off the feature, rather than leave
            // the UI claiming notifications are being filtered.
            prefs.edit().putBoolean("mute_blocked_app_notifications", false).apply()
        }
        val notificationCard = card()
        val notificationSwitch = Switch(this).apply {
            text = "تأجيل إشعارات التطبيقات المحظورة"
            textSize = 14f
            setTextColor(primaryText)
            isChecked = prefs.getBoolean("mute_blocked_app_notifications", false) && notificationAccessGranted
        }
        notificationSwitch.setOnCheckedChangeListener { _, checked ->
            if (checked && !getSystemService(android.app.NotificationManager::class.java)
                    .isNotificationListenerAccessGranted(
                        ComponentName(this, FocusGateNotificationListenerService::class.java)
                    )
            ) {
                notificationSwitch.isChecked = false
                Toast.makeText(
                    this,
                    "امنح FocusGate إذن الوصول إلى الإشعارات، ثم فعّل الخيار مرة أخرى.",
                    Toast.LENGTH_LONG
                ).show()
                openSystemSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            } else {
                prefs.edit().putBoolean("mute_blocked_app_notifications", checked).apply()
            }
        }
        notificationCard.addView(notificationSwitch)
        notificationCard.addView(TextView(this).apply {
            text = if (notificationAccessGranted) {
                "عند تفعيل الخيار، يؤجل FocusGate إشعارات التطبيقات التي تحظرها سياسة الجلسة حتى انتهاء الجلسة، ثم يعيد Android إظهارها. لا يستخدم إذن عدم الإزعاج، ولا يمس إشعارات الهاتف والطوارئ والتطبيقات الأساسية."
            } else {
                "ميزة اختيارية تحتاج إذن «الوصول إلى الإشعارات» من Android. لا تحتاج إذن عدم الإزعاج. بعد منح الإذن، ارجع وفعّل المفتاح."
            }
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, dp(8))
        })
        notificationCard.addView(settingRow(
            "إذن الوصول إلى الإشعارات",
            if (notificationAccessGranted) "الإذن ممنوح. سيُستخدم فقط لتأجيل إشعارات التطبيقات المحظورة حتى نهاية الجلسة عند تفعيل الخيار."
            else "الإذن غير ممنوح. لا يستطيع FocusGate تصفية إشعارات التطبيقات قبل موافقتك.",
            if (notificationAccessGranted) "مراجعة الإذن" else "منح الإذن"
        ) { openSystemSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) })
        content.addView(notificationCard)

        content.addView(section("الصلاحيات والخدمات"))
        val permissions = card()
        val accessibilityEnabled = isAccessibilityBlockingEnabled()
        val accessibilityConnected = prefs.getBoolean("accessibility_service_connected", false)
        permissions.addView(settingRow(
            "خدمة حظر التطبيقات",
            when {
                accessibilityEnabled && accessibilityConnected -> "الإذن ممنوح والخدمة متصلة حاليًا."
                accessibilityEnabled -> "الإذن ظاهر كمفعّل، لكن الخدمة لم تؤكد اتصالها بعد. راجع قيود البطارية."
                else -> "الخدمة غير مفعّلة. يلزم تشغيلها يدويًا من إعدادات إمكانية الوصول."
            },
            if (accessibilityEnabled) "مراجعة الإذن" else "تفعيل الخدمة"
        ) { openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS) })
        permissions.addView(separator())
        val vpnActive = prefs.getBoolean("site_vpn_active", false)
        permissions.addView(settingRow(
            "حظر المواقع",
            if (vpnActive) "اتصال VPN المحلي ظاهر كمفعّل."
            else "أدر قائمة المواقع وامنح موافقة VPN المحلية عند الحاجة.",
            "إدارة المواقع"
        ) { startActivity(Intent(this, WebsiteBlockerActivity::class.java)) })
        permissions.addView(separator())
        permissions.addView(settingRow(
            "إشعارات FocusGate",
            "تحكم في تنبيهات الجلسات ومواعيد الملفات.",
            "إعدادات الإشعارات"
        ) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            openIntent(intent)
        })
        content.addView(permissions)

        content.addView(section("حماية التطبيق"))
        val removalProtection = card()
        val deviceAdminActive = isRemovalProtectionActive()
        removalProtection.addView(settingRow(
            "حماية من الإزالة السريعة",
            if (deviceAdminActive) {
                "طبقة مسؤول الجهاز مفعّلة. يلزم تعطيلها من إعدادات Android قبل إزالة FocusGate. لا تمنع هذه الطبقة مالك الهاتف من استعادة التحكم."
            } else {
                "تضيف خطوة تأكيد من Android قبل إزالة التطبيق. لا تمنع المالك من تعطيلها، ولا تمنح التطبيق صلاحية قفل الهاتف أو مسح بياناته."
            },
            if (deviceAdminActive) "مراجعة إعدادات الأمان" else "تفعيل حماية الإزالة"
        ) {
            if (deviceAdminActive) {
                openSystemSettings(Settings.ACTION_SECURITY_SETTINGS)
            } else {
                requestRemovalProtection()
            }
        })
        content.addView(removalProtection)

        val privacy = card()
        privacy.addView(TextView(this).apply {
            text = "الخصوصية والتحكم"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        privacy.addView(TextView(this).apply {
            text = "الإحصائيات وملفات التركيز محفوظة محليًا. يمكنك إيقاف جلسة الحظر أو تعطيل صلاحيات FocusGate من إعدادات Android في أي وقت. التطبيق لا يمنع إزالة تثبيته."
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, 0)
        })
        content.addView(privacy)

        content.addView(TextView(this).apply {
            text = "FocusGate · الإصدار 0.1.0"
            textSize = 11f
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(10))
        })
        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        setContentView(page)
    }

    private fun isRemovalProtectionActive(): Boolean {
        val manager = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return manager.isAdminActive(ComponentName(this, FocusGateAdminReceiver::class.java))
    }

    private fun requestRemovalProtection() {
        val component = ComponentName(this, FocusGateAdminReceiver::class.java)
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
            .putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "تضيف هذه الحماية خطوة تعطيل صريحة من إعدادات Android قبل إزالة FocusGate. لا يطلب التطبيق صلاحية قفل الشاشة أو مسح البيانات."
            )
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "تعذر فتح شاشة حماية مسؤول الجهاز.", Toast.LENGTH_LONG).show()
        }
    }

    private fun settingRow(title: String, description: String, actionLabel: String, action: () -> Unit) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            addView(TextView(this@SettingsActivity).apply {
                text = title
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            })
            addView(TextView(this@SettingsActivity).apply {
                text = description
                textSize = 11f
                setTextColor(secondaryText)
                setPadding(0, dp(3), 0, dp(7))
            })
            addView(Button(this@SettingsActivity).apply {
                styleButton(this, false)
                text = actionLabel
                textSize = 11f
                setOnClickListener { action() }
            })
        }

    private fun separator() = android.view.View(this).apply {
        setBackgroundColor(border)
        layoutParams = LinearLayout.LayoutParams(-1, dp(1))
    }

    private fun isAccessibilityBlockingEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val target = android.content.ComponentName(this, FocusBlockAccessibilityService::class.java)
        return enabledServices.split(':').any {
            android.content.ComponentName.unflattenFromString(it) == target
        }
    }

    private fun openSystemSettings(action: String) {
        try { startActivity(Intent(action)) }
        catch (_: Exception) { Toast.makeText(this, "تعذر فتح الإعدادات.", Toast.LENGTH_SHORT).show() }
    }

    private fun openIntent(intent: Intent) {
        try { startActivity(intent) }
        catch (_: Exception) {
            val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", packageName, null))
            try { startActivity(details) }
            catch (_: Exception) { Toast.makeText(this, "تعذر فتح إعدادات الإشعارات.", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun section(text: String) = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setTextColor(accent)
        setPadding(0, dp(16), 0, dp(8))
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(14), dp(15), dp(14))
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.cardGradient(dark)).apply {
            cornerRadius = dp(20).toFloat()
            setStroke(dp(1), border)
        }
        elevation = dp(3).toFloat()
        val params = LinearLayout.LayoutParams(-1, -2)
        params.bottomMargin = dp(10)
        layoutParams = params
    }

    private fun styleButton(button: Button, primary: Boolean) {
        button.apply {
            isAllCaps = false
            setTextColor(if (primary) 0xFFFFFFFF.toInt() else accent)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (primary) FocusPalette.primaryButtonGradient(dark) else FocusPalette.secondaryButtonGradient(dark)
            ).apply {
                cornerRadius = dp(15).toFloat()
                setStroke(dp(1), if (primary) FocusPalette.primaryButton(dark) else border)
            }
            stateListAnimator = null
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
