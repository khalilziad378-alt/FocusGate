package com.focusgate.app

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class UsageLimitsActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private var dark = true
    private val bg get() = if (dark) 0xFF101827.toInt() else 0xFFF3F6FC.toInt()
    private val surface get() = if (dark) 0xFF1D293B.toInt() else 0xFFFFFFFF.toInt()
    private val primaryText get() = if (dark) 0xFFF2F5FA.toInt() else 0xFF17213A.toInt()
    private val secondaryText get() = if (dark) 0xFFB2BED0.toInt() else 0xFF596579.toInt()
    private val accent get() = if (dark) 0xFF91ACFF.toInt() else 0xFF355CDE.toInt()
    private val border get() = if (dark) 0xFF344258.toInt() else 0xFFE3E9F2.toInt()
    private lateinit var status: TextView
    private lateinit var enabledCheck: CheckBox
    private lateinit var list: LinearLayout

    private data class AppItem(val packageName: String, val label: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dark = prefs.getBoolean("dark_theme", true)
        buildScreen()
        renderApps()
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) refreshStatus()
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(18))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content, ViewGroup.LayoutParams(-1, -2))

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "حدود الاستخدام اليومية"
            textSize = 23f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(button("رجوع", false) { finish() })
        content.addView(header)

        content.addView(TextView(this).apply {
            text = "حدد لكل تطبيق أقصى وقت يومي أو عدد مرات فتح. تُعاد العدادات عند بداية يوم جديد."
            textSize = 13f
            setTextColor(secondaryText)
            setPadding(0, dp(6), 0, dp(14))
        })

        val accessCard = card()
        status = TextView(this).apply { textSize = 13f; setTextColor(primaryText) }
        accessCard.addView(status)
        accessCard.addView(button("فتح صلاحية إحصائيات الاستخدام", false) {
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "تعذر فتح إعدادات إحصائيات الاستخدام.", Toast.LENGTH_LONG).show()
            }
        })
        enabledCheck = CheckBox(this).apply {
            text = "تفعيل حدود الاستخدام"
            textSize = 14f
            setTextColor(primaryText)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            isChecked = prefs.getBoolean("usage_limits_enabled", false)
            setOnCheckedChangeListener { _, checked ->
                UsageLimitManager.setEnabled(this@UsageLimitsActivity, checked)
                refreshStatus()
            }
        }
        accessCard.addView(enabledCheck)
        content.addView(accessCard)

        val listCard = card()
        listCard.addView(TextView(this).apply {
            text = "التطبيقات"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            setPadding(0, 0, 0, dp(8))
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listCard.addView(list)
        content.addView(listCard)

        content.addView(TextView(this).apply {
            text = "ملاحظة: حد الوقت يحتاج إلى صلاحية إحصائيات الاستخدام. حد مرات الفتح يعتمد على خدمة إمكانية الوصول. لا يضع FocusGate حدودًا على تطبيقات النظام الأساسية أو الاتصال بالطوارئ."
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(dp(3), dp(5), dp(3), dp(12))
        })

        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        setContentView(page)
        refreshStatus()
    }

    private fun renderApps() {
        list.removeAllViews()
        val apps = loadApps()
        if (apps.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "لم يتم العثور على تطبيقات قابلة للتشغيل."
                setTextColor(secondaryText)
            })
            return
        }
        val currentLimits = UsageLimitManager.all(this).associateBy { it.packageName }
        apps.forEach { app ->
            val existing = currentLimits[app.packageName] ?: AppUsageLimit(app.packageName)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(9), dp(4), dp(9))
            }
            row.addView(TextView(this).apply {
                text = app.label
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            })
            val fields = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
            }
            val minutesInput = numberField("دقائق/يوم", existing.minutesPerDay)
            val launchesInput = numberField("مرات فتح/يوم", existing.launchesPerDay)
            fields.addView(minutesInput, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) })
            fields.addView(launchesInput, LinearLayout.LayoutParams(0, dp(46), 1f))
            row.addView(fields)
            row.addView(button("حفظ حد التطبيق", false) {
                val minutes = minutesInput.text.toString().toIntOrNull() ?: 0
                val launches = launchesInput.text.toString().toIntOrNull() ?: 0
                if (minutes !in 0..1440 || launches !in 0..500) {
                    Toast.makeText(this, "الوقت من 0 إلى 1440، وعدد الفتح من 0 إلى 500.", Toast.LENGTH_LONG).show()
                    return@button
                }
                UsageLimitManager.save(
                    this@UsageLimitsActivity,
                    AppUsageLimit(app.packageName, minutes, launches)
                )
                val message = if (minutes > 0 && !UsageLimitManager.isUsageAccessGranted(this@UsageLimitsActivity)) {
                    "تم حفظ الحد، لكن حد الوقت لن يُطبق حتى تمنح صلاحية إحصائيات الاستخدام."
                } else {
                    "تم حفظ الحدود اليومية لـ " + app.label
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                refreshStatus()
            })
            list.addView(row)
            list.addView(View(this).apply { setBackgroundColor(border) }, LinearLayout.LayoutParams(-1, dp(1)))
        }
    }

    private fun loadApps(): List<AppItem> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val essentialPackages = EssentialAppPackages.resolve(this)
        @Suppress("DEPRECATION")
        return packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != packageName }
            .filter {
                !FocusBlockPolicy.isEssentialPackage(
                    it.activityInfo.packageName,
                    packageName,
                    essentialPackages
                )
            }
            .distinctBy { it.activityInfo.packageName }
            .map {
                AppItem(
                    it.activityInfo.packageName,
                    it.loadLabel(packageManager).toString()
                )
            }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    private fun refreshStatus() {
        if (!::status.isInitialized) return
        val granted = UsageLimitManager.isUsageAccessGranted(this)
        status.text = if (granted) {
            "إحصائيات الاستخدام: متاحة. يمكن تطبيق حدود الوقت وعدد مرات الفتح."
        } else {
            "إحصائيات الاستخدام: غير ممنوحة. ستعمل حدود مرات الفتح فقط حتى تمنح الصلاحية."
        }
        enabledCheck.isChecked = prefs.getBoolean("usage_limits_enabled", false)
    }

    private fun numberField(hintText: String, value: Int) = EditText(this).apply {
        hint = hintText
        setText(if (value > 0) value.toString() else "")
        inputType = InputType.TYPE_CLASS_NUMBER
        textSize = 13f
        setTextColor(primaryText)
        setHintTextColor(secondaryText)
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = rounded(surface, border)
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(14))
        background = rounded(surface, border)
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.bottomMargin = dp(12)
        layoutParams = lp
    }

    private fun button(label: String, primary: Boolean, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            setTextColor(if (primary) 0xFFFFFFFF.toInt() else accent)
            background = rounded(if (primary) accent else surface, if (primary) accent else border)
            stateListAnimator = null
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener { action() }
        }

    private fun rounded(color: Int, stroke: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(13).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
