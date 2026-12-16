package com.focusgate.app

import android.app.Activity
import android.content.Intent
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
    private val bg get() = if (dark) 0xFF101827.toInt() else 0xFFF3F6FC.toInt()
    private val surface get() = if (dark) 0xFF1D293B.toInt() else 0xFFFFFFFF.toInt()
    private val primaryText get() = if (dark) 0xFFF2F5FA.toInt() else 0xFF17213A.toInt()
    private val secondaryText get() = if (dark) 0xFFB2BED0.toInt() else 0xFF596579.toInt()
    private val accent get() = if (dark) 0xFF91ACFF.toInt() else 0xFF355CDE.toInt()
    private val border get() = if (dark) 0xFF344258.toInt() else 0xFFE3E9F2.toInt()

    private var hasResumedOnce = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dark = prefs.getBoolean("dark_theme", true)
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        if (hasResumedOnce) {
            dark = prefs.getBoolean("dark_theme", true)
            buildScreen()
        }
        hasResumedOnce = true
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(20))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(bg) }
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
            text = "المظهر"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        val appearanceRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        appearanceRow.addView(TextView(this@SettingsActivity).apply {
            text = if (dark) "الوضع الحالي: داكن" else "الوضع الحالي: فاتح"
            textSize = 12f
            setTextColor(secondaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        appearanceRow.addView(Button(this).apply {
            styleButton(this, true)
            text = if (dark) "التبديل إلى الفاتح" else "التبديل إلى الداكن"
            textSize = 11f
            setOnClickListener {
                dark = !dark
                prefs.edit().putBoolean("dark_theme", dark).apply()
                buildScreen()
            }
        })
        appearance.addView(appearanceRow)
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
        val soundSwitch = Switch(this).apply {
            text = "أصوات الجلسة"
            textSize = 14f
            setTextColor(primaryText)
            isChecked = prefs.getBoolean("focus_sounds_enabled", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("focus_sounds_enabled", checked).apply()
                if (checked) FocusSoundController.play(this@SettingsActivity, FocusSoundController.Cue.PREVIEW)
            }
        }
        soundCard.addView(soundSwitch)
        soundCard.addView(TextView(this).apply {
            text = "تنبيه قصير عند بدء الجلسة، والانتقال بين التركيز والراحة، وعند اكتمال الجلسة. لا يحتاج إلى ملفات صوتية أو اتصال بالإنترنت."
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(8))
        })
        soundCard.addView(Button(this).apply {
            styleButton(this, false)
            text = "تجربة الصوت"
            setOnClickListener {
                if (soundSwitch.isChecked) {
                    FocusSoundController.play(this@SettingsActivity, FocusSoundController.Cue.PREVIEW)
                } else {
                    Toast.makeText(this@SettingsActivity, "فعّل أصوات الجلسة أولًا.", Toast.LENGTH_SHORT).show()
                }
            }
        })
        content.addView(soundCard)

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
        background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(18).toFloat(); setStroke(dp(1), border) }
        val params = LinearLayout.LayoutParams(-1, -2)
        params.bottomMargin = dp(10)
        layoutParams = params
    }

    private fun styleButton(button: Button, primary: Boolean) {
        button.apply {
            isAllCaps = false
            setTextColor(if (primary) 0xFFFFFFFF.toInt() else accent)
            background = GradientDrawable().apply {
                setColor(if (primary) accent else surface)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (primary) accent else border)
            }
            stateListAnimator = null
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
