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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dark = prefs.getBoolean("dark_theme", true)
        buildScreen()
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(20))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(bg) }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content, android.view.ViewGroup.LayoutParams(-1, -2))

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "إعدادات التطبيق"
            textSize = 25f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(Button(this).apply {
            styleButton(this, false)
            text = "رجوع"
            setOnClickListener { finish() }
        })
        content.addView(header)

        content.addView(section("المظهر"))
        content.addView(card().apply {
            addView(TextView(this@SettingsActivity).apply {
                text = if (dark) "المظهر الحالي: داكن" else "المظهر الحالي: فاتح"
                textSize = 14f
                setTextColor(primaryText)
            })
            addView(Button(this@SettingsActivity).apply {
                styleButton(this, true)
                text = "تبديل المظهر"
                setOnClickListener {
                    dark = !dark
                    prefs.edit().putBoolean("dark_theme", dark).apply()
                    buildScreen()
                }
            })
        })

        content.addView(section("التركيز والأتمتة"))
        content.addView(card().apply {
            addView(TextView(this@SettingsActivity).apply {
                text = "ملفات التركيز والجداول"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            })
            addView(TextView(this@SettingsActivity).apply {
                text = "احفظ إعدادات مختلفة للمذاكرة والحظر، وجدول تفعيلها في أيام وأوقات تختارها."
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(4), 0, dp(8))
            })
            addView(Button(this@SettingsActivity).apply {
                styleButton(this, false)
                text = "إدارة الملفات الشخصية"
                setOnClickListener { startActivity(Intent(this@SettingsActivity, FocusProfilesActivity::class.java)) }
            })
            addView(TextView(this@SettingsActivity).apply {
                text = "حدود الاستخدام اليومية"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
                setPadding(0, dp(10), 0, 0)
            })
            addView(TextView(this@SettingsActivity).apply {
                text = "حدد وقتًا يوميًا أو عدد مرات فتح لكل تطبيق، مع صلاحية إحصائيات الاستخدام."
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(4), 0, dp(8))
            })
            addView(Button(this@SettingsActivity).apply {
                styleButton(this, false)
                text = "إدارة حدود الاستخدام"
                setOnClickListener { startActivity(Intent(this@SettingsActivity, UsageLimitsActivity::class.java)) }
            })
            addView(TextView(this@SettingsActivity).apply {
                text = "إحصائيات جلسات التركيز"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
                setPadding(0, dp(10), 0, 0)
            })
            addView(TextView(this@SettingsActivity).apply {
                text = "راجع عدد الجلسات المكتملة والمتوقفة والمدة الإجمالية المسجلة محليًا."
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(4), 0, dp(8))
            })
            addView(Button(this@SettingsActivity).apply {
                styleButton(this, false)
                text = "عرض الإحصائيات"
                setOnClickListener { startActivity(Intent(this@SettingsActivity, FocusStatsActivity::class.java)) }
            })
        })

        content.addView(section("الأذونات والخدمات"))
        content.addView(card().apply {
            addView(TextView(this@SettingsActivity).apply {
                text = "خدمة حظر التطبيقات"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            })
            addView(TextView(this@SettingsActivity).apply {
                text = "تحتاج إلى تفعيل يدوي من إعدادات إمكانية الوصول. تعمل أثناء جلسات الحظر، وكذلك عند بلوغ حدود الاستخدام اليومية إذا فُعّلت."
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(4), 0, dp(8))
            })
            addView(Button(this@SettingsActivity).apply {
                styleButton(this, false)
                text = "إعدادات إمكانية الوصول"
                setOnClickListener { openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
            })
            addView(TextView(this@SettingsActivity).apply {
                text = "حظر المواقع"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
                setPadding(0, dp(10), 0, 0)
            })
            addView(TextView(this@SettingsActivity).apply {
                text = "يحتاج موافقتك على اتصال VPN محلي. يعمل على طلبات DNS ولا يقرأ محتوى الصفحات."
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(4), 0, dp(8))
            })
            addView(Button(this@SettingsActivity).apply {
                styleButton(this, false)
                text = "إدارة المواقع المحظورة"
                setOnClickListener { startActivity(Intent(this@SettingsActivity, WebsiteBlockerActivity::class.java)) }
            })
        })

        content.addView(section("الإشعارات"))
        content.addView(card().apply {
            addView(TextView(this@SettingsActivity).apply {
                text = "إشعارات الجلسة والحظر"
                textSize = 14f
                setTextColor(primaryText)
            })
            addView(Button(this@SettingsActivity).apply {
                styleButton(this, false)
                text = "إعدادات إشعارات FocusGate"
                setOnClickListener {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    openIntent(intent)
                }
            })
        })

        content.addView(TextView(this).apply {
            text = "FocusGate · الإصدار 0.1.0\nيمكنك إيقاف خدمات الحظر من داخل التطبيق أو من إعدادات Android في أي وقت."
            textSize = 11f
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
        })
        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        setContentView(page)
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
