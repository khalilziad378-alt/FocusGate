package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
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
    private val surface get() = FocusPalette.surface(dark)
    private val primaryText get() = FocusPalette.primaryText(dark)
    private val secondaryText get() = FocusPalette.secondaryText(dark)
    private val accent get() = FocusPalette.accent(dark)
    private val border get() = FocusPalette.border(dark)
    private lateinit var status: TextView
    private lateinit var enabledCheck: CheckBox
    private lateinit var list: LinearLayout
    private lateinit var summaryLabel: TextView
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
        val changed = systemDark != dark
        dark = systemDark
        ThemeMode.applyWindow(this, dark)
        prefs.edit().putBoolean("dark_theme", dark).apply()
        if (changed) {
            buildScreen()
            renderApps()
        } else if (::status.isInitialized) {
            refreshStatus()
            renderApps()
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
            text = "اختر التطبيقات التي تريد وضع حدود يومية لها فقط."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, dp(12))
        })

        val accessCard = card()
        status = TextView(this).apply {
            textSize = 12f
            setPadding(dp(11), dp(10), dp(11), dp(10))
            background = rounded(FocusPalette.accentSurface(dark), border)
        }
        accessCard.addView(status)
        accessCard.addView(button("فتح صلاحية إحصائيات الاستخدام", false) {
            try { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            catch (_: Exception) {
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
        val listHeader = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        listHeader.addView(TextView(this@UsageLimitsActivity).apply {
            text = "التطبيقات المحددة"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        listHeader.addView(button("+ إضافة تطبيق", true) { showAppPicker() })
        listCard.addView(listHeader)
        summaryLabel = TextView(this).apply {
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, dp(8))
        }
        listCard.addView(summaryLabel)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listCard.addView(list)
        content.addView(listCard)
        content.addView(TextView(this).apply {
            text = "حد الوقت يحتاج صلاحية إحصائيات الاستخدام؛ وحد مرات الفتح يحتاج خدمة إمكانية الوصول."
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(dp(3), dp(2), dp(3), dp(12))
        })
        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        setContentView(page)
        refreshStatus()
    }

    private fun showAppPicker() {
        if (allApps.isEmpty()) allApps = loadApps()
        val selected = selectedPackageSet()
        val candidates = allApps.filterNot { selected.contains(it.packageName) }
        if (candidates.isEmpty()) {
            Toast.makeText(this, "كل التطبيقات المتاحة أُضيفت بالفعل.", Toast.LENGTH_SHORT).show()
            return
        }
        val checked = BooleanArray(candidates.size)
        AlertDialog.Builder(this)
            .setTitle("اختر التطبيقات")
            .setMultiChoiceItems(candidates.map { it.label }.toTypedArray(), checked) { _, which, value ->
                checked[which] = value
            }
            .setPositiveButton("إضافة المحدد") { _, _ ->
                candidates.forEachIndexed { index, app ->
                    if (checked[index]) selected.add(app.packageName)
                }
                prefs.edit().putStringSet(KEY_SELECTED_APPS, selected).apply()
                renderApps()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun selectedPackageSet(): MutableSet<String> {
        val selected = prefs.getStringSet(KEY_SELECTED_APPS, emptySet())?.toMutableSet()
            ?: mutableSetOf()
        // Keep configurations saved by older versions visible after the upgrade.
        UsageLimitManager.all(this).forEach { selected.add(it.packageName) }
        return selected
    }

    private fun renderApps() {
        if (!::list.isInitialized) return
        list.removeAllViews()
        val selected = selectedPackageSet().sortedBy { appLabel(it).lowercase(Locale.getDefault()) }
        val limits = UsageLimitManager.all(this).associateBy { it.packageName }
        summaryLabel.text = "${selected.size} تطبيقات مختارة"
        if (selected.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "لم تضف تطبيقات بعد. اضغط «إضافة تطبيق» للبدء."
                textSize = 12f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(22), dp(12), dp(22))
            })
            return
        }
        selected.forEach { packageName ->
            val label = appLabel(packageName)
            val current = limits[packageName] ?: AppUsageLimit(packageName)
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
            row.addView(TextView(this).apply {
                text = label
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            })
            row.addView(TextView(this).apply {
                text = if (current.minutesPerDay > 0 || current.launchesPerDay > 0)
                    "مرات الفتح اليوم: ${UsageLimitManager.launchesToday(this@UsageLimitsActivity, packageName)}"
                else "لا يوجد حد محفوظ بعد."
                textSize = 10f
                setTextColor(secondaryText)
                setPadding(0, dp(3), 0, 0)
            })
            val fields = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(8), 0, dp(7))
            }
            val minutes = numberField("دقائق يوميًا", current.minutesPerDay)
            val launches = numberField("مرات الفتح يوميًا", current.launchesPerDay)
            fields.addView(minutes, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) })
            fields.addView(launches, LinearLayout.LayoutParams(0, dp(46), 1f))
            row.addView(fields)
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(button("حفظ", true) {
                val minuteValue = minutes.text.toString().toIntOrNull() ?: 0
                val launchValue = launches.text.toString().toIntOrNull() ?: 0
                if (minuteValue !in 0..1440 || launchValue !in 0..500) {
                    Toast.makeText(this@UsageLimitsActivity, "الوقت 0–1440 دقيقة، والفتح 0–500.", Toast.LENGTH_LONG).show()
                    return@button
                }
                UsageLimitManager.save(this@UsageLimitsActivity, AppUsageLimit(packageName, minuteValue, launchValue))
                Toast.makeText(
                    this@UsageLimitsActivity,
                    if (minuteValue == 0 && launchValue == 0) "تم إلغاء الحدود لهذا التطبيق."
                    else "تم حفظ حدود $label.",
                    Toast.LENGTH_SHORT
                ).show()
                renderApps()
            }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(6) })
            actions.addView(button("إزالة", false) {
                AlertDialog.Builder(this@UsageLimitsActivity)
                    .setMessage("إزالة $label من القائمة؟")
                    .setPositiveButton("إزالة") { _, _ ->
                        val next = selectedPackageSet()
                        next.remove(packageName)
                        prefs.edit().putStringSet(KEY_SELECTED_APPS, next).apply()
                        UsageLimitManager.save(this@UsageLimitsActivity, AppUsageLimit(packageName))
                        renderApps()
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }, LinearLayout.LayoutParams(0, dp(42), 0.72f))
            row.addView(actions)
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }

    @Suppress("DEPRECATION")
    private fun loadApps(): List<AppItem> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val essential = EssentialAppPackages.resolve(this)
        return packageManager.queryIntentActivities(query, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != packageName }
            .filter { !FocusBlockPolicy.isEssentialPackage(it.activityInfo.packageName, packageName, essential) }
            .distinctBy { it.activityInfo.packageName }
            .map { AppItem(it.activityInfo.packageName, it.loadLabel(packageManager).toString()) }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    private fun appLabel(packageName: String): String = try {
        val info = packageManager.getApplicationInfo(packageName, 0)
        packageManager.getApplicationLabel(info).toString()
    } catch (_: Exception) { packageName }

    private fun refreshStatus() {
        if (!::status.isInitialized) return
        val granted = UsageLimitManager.isUsageAccessGranted(this)
        status.text = when {
            granted -> "إحصائيات الاستخدام متاحة."
            else -> "صلاحية الاستخدام غير ممنوحة؛ حد مرات الفتح فقط يمكنه العمل."
        }
        status.setTextColor(if (granted) FocusPalette.success(dark) else FocusPalette.warning(dark))
        enabledCheck.isChecked = prefs.getBoolean("usage_limits_enabled", false)
    }

    private fun numberField(hintText: String, value: Int) = EditText(this).apply {
        hint = hintText
        setText(if (value > 0) value.toString() else "")
        inputType = InputType.TYPE_CLASS_NUMBER
        textSize = 12f
        setTextColor(primaryText)
        setHintTextColor(secondaryText)
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = rounded(surface, border)
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(14))
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.cardGradient(dark)).apply {
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), border)
        }
        elevation = dp(2).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
    }

    private fun button(label: String, primary: Boolean, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 11f
        setTextColor(if (primary) 0xFFFFFFFF.toInt() else primaryText)
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (primary) FocusPalette.primaryButtonGradient(dark) else FocusPalette.secondaryButtonGradient(dark)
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

    private companion object { const val KEY_SELECTED_APPS = "usage_limit_selected_apps" }
}
