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
    private val bg get() = FocusPalette.background(dark)
    private val surface get() = FocusPalette.surface(dark)
    private val primaryText get() = FocusPalette.primaryText(dark)
    private val secondaryText get() = FocusPalette.secondaryText(dark)
    private val accent get() = FocusPalette.accent(dark)
    private val border get() = FocusPalette.border(dark)
    private lateinit var status: TextView
    private lateinit var enabledCheck: CheckBox
    private lateinit var list: LinearLayout
    private lateinit var summaryLabel: TextView
    private lateinit var searchInput: EditText
    private var allApps: List<AppItem> = emptyList()

    private data class AppItem(val packageName: String, val label: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        dark = ThemeMode.isDark(this)
        setTheme(ThemeMode.themeResourceId(dark))
        super.onCreate(savedInstanceState)
        ThemeMode.applyWindow(this, dark)
        prefs.edit().putBoolean("dark_theme", dark).apply()
        buildScreen()
        renderApps()
    }

    override fun onResume() {
        super.onResume()
        val systemDark = ThemeMode.isDark(this)
        val themeChanged = systemDark != dark
        dark = systemDark
        ThemeMode.applyWindow(this, dark)
        prefs.edit().putBoolean("dark_theme", dark).apply()
        if (themeChanged) {
            buildScreen()
            renderApps()
        } else if (::status.isInitialized) {
            refreshStatus()
        }
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                FocusPalette.backgroundGradient(dark)
            )
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content, ViewGroup.LayoutParams(-1, -2))

        content.addView(TextView(this).apply {
            text = "FOCUSGATE  /  DAILY LIMITS"
            textSize = 10f
            letterSpacing = 0.12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accent)
            setPadding(dp(2), dp(2), 0, dp(5))
        })

        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(2))
        }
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
        status = TextView(this).apply {
            textSize = 12f
            setPadding(dp(11), dp(10), dp(11), dp(10))
            background = rounded(FocusPalette.accentSurface(dark), border)
        }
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

        summaryLabel = TextView(this).apply {
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(dp(2), dp(2), dp(2), dp(8))
        }
        content.addView(summaryLabel)

        val searchCard = card()
        searchCard.addView(TextView(this).apply {
            text = "ابحث عن تطبيق"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            setPadding(0, 0, 0, dp(7))
        })
        searchInput = EditText(this).apply {
            hint = "اكتب اسم التطبيق..."
            textSize = 13f
            isSingleLine = true
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            background = rounded(surface, border)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderApps() }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        searchCard.addView(searchInput, LinearLayout.LayoutParams(-1, dp(46)))
        content.addView(searchCard)

        val listCard = card()
        listCard.addView(TextView(this).apply {
            text = "التطبيقات وحدودها"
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
        if (!::list.isInitialized) return
        if (allApps.isEmpty()) allApps = loadApps()
        list.removeAllViews()
        val query = if (::searchInput.isInitialized) searchInput.text.toString().trim() else ""
        val apps = allApps.filter { it.label.contains(query, ignoreCase = true) }
        val currentLimits = UsageLimitManager.all(this).associateBy { it.packageName }
        summaryLabel.text = currentLimits.size.toString() + " تطبيق عليه حدود محفوظة · " +
            apps.size.toString() + " نتيجة"
        if (apps.isEmpty()) {
            val empty = TextView(this).apply {
                text = if (query.isBlank()) "لم يتم العثور على تطبيقات قابلة للتشغيل."
                else "لا توجد نتائج مطابقة لبحثك."
                textSize = 12f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(18), dp(12), dp(18))
            }
            list.addView(empty)
            return
        }
        apps.forEach { app ->
            val existing = currentLimits[app.packageName] ?: AppUsageLimit(app.packageName)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), dp(12), dp(13), dp(12))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    FocusPalette.secondaryButtonGradient(dark)
                ).apply {
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), border)
                }
            }
            val titleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(TextView(this).apply {
                text = app.label
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            titleRow.addView(TextView(this).apply {
                text = if (existing.minutesPerDay > 0 || existing.launchesPerDay > 0) "مخصص" else "بلا حد"
                textSize = 10f
                setTextColor(if (existing.minutesPerDay > 0 || existing.launchesPerDay > 0) accent else secondaryText)
            })
            row.addView(titleRow)
            row.addView(TextView(this).apply {
                text = "مرات الفتح اليوم: " + UsageLimitManager.launchesToday(this@UsageLimitsActivity, app.packageName)
                textSize = 10f
                setTextColor(secondaryText)
                setPadding(0, dp(3), 0, 0)
            })
            val fields = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(8), 0, dp(7))
            }
            val minutesInput = numberField("دقائق في اليوم", existing.minutesPerDay)
            val launchesInput = numberField("مرات فتح في اليوم", existing.launchesPerDay)
            fields.addView(minutesInput, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) })
            fields.addView(launchesInput, LinearLayout.LayoutParams(0, dp(46), 1f))
            row.addView(fields)
            row.addView(button("حفظ حدود التطبيق", false) {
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
                renderApps()
            })
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.bottomMargin = dp(8)
            list.addView(row, lp)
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
            "إحصائيات الاستخدام متاحة — يمكن تطبيق حد الوقت وعدد مرات الفتح."
        } else {
            "الصلاحية غير ممنوحة — سيعمل حد مرات الفتح فقط حتى تمنحها."
        }
        status.setTextColor(if (granted) FocusPalette.success(dark) else FocusPalette.warning(dark))
        status.background = rounded(
            if (granted) FocusPalette.accentSurface(dark) else surface,
            if (granted) FocusPalette.success(dark) else border
        )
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
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            FocusPalette.cardGradient(dark)
        ).apply {
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), border)
        }
        elevation = dp(2).toFloat()
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.bottomMargin = dp(12)
        layoutParams = lp
    }

    private fun button(label: String, primary: Boolean, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            setTextColor(if (primary) 0xFFFFFFFF.toInt() else primaryText)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (primary) FocusPalette.primaryButtonGradient(dark)
                else FocusPalette.secondaryButtonGradient(dark)
            ).apply {
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (primary) FocusPalette.primaryButton(dark) else border)
            }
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
