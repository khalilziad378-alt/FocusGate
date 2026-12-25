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
import android.widget.ImageView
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
    private lateinit var accessibilityStatus: TextView
    private lateinit var accessibilityButton: Button
    private lateinit var accessButton: Button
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
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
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
        accessibilityStatus = TextView(this).apply {
            textSize = 12f
            setPadding(dp(11), dp(10), dp(11), dp(10))
            background = rounded(FocusPalette.accentSurface(dark), border)
        }
        accessCard.addView(accessibilityStatus)
        accessibilityButton = button("فتح إعدادات إمكانية الوصول", false) {
            try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            catch (_: Exception) {
                Toast.makeText(this, "تعذر فتح إعدادات إمكانية الوصول.", Toast.LENGTH_LONG).show()
            }
        }
        accessCard.addView(accessibilityButton)

        status = TextView(this).apply {
            textSize = 12f
            setPadding(dp(11), dp(10), dp(11), dp(10))
            background = rounded(FocusPalette.accentSurface(dark), border)
        }
        accessCard.addView(status)
        accessButton = button("فتح صلاحية إحصائيات الاستخدام", false) {
            try { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            catch (_: Exception) {
                Toast.makeText(this, "تعذر فتح إعدادات إحصائيات الاستخدام.", Toast.LENGTH_LONG).show()
            }
        }
        accessCard.addView(accessButton)
        enabledCheck = CheckBox(this).apply {
            text = "تفعيل حدود الاستخدام"
            textSize = 14f
            setTextColor(primaryText)
            minHeight = dp(48)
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
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, dp(8))
        }
        listCard.addView(summaryLabel)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listCard.addView(list)
        content.addView(listCard)
        content.addView(TextView(this).apply {
            text = "خدمة إمكانية الوصول مطلوبة لمراقبة التطبيق وتطبيق كلا النوعين من الحدود. يُحتسب الفتح عند رصد انتقال التطبيق إلى المقدمة، وقد يفوت Android بعض الأحداث عند توقف الخدمة. صلاحية إحصائيات الاستخدام مطلوبة لقياس مدة الاستخدام."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(dp(3), dp(2), dp(3), dp(12))
        })
        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        ThemeMode.applySystemBarInsets(page)
        setContentView(page)
        refreshStatus()
    }

    private fun showAppPicker() {
        if (allApps.isEmpty()) {
            allApps = try {
                loadApps()
            } catch (error: RuntimeException) {
                android.util.Log.e("FocusGate", "تعذر تحميل قائمة التطبيقات لحدود الاستخدام", error)
                Toast.makeText(this, "تعذر تحميل التطبيقات. حاول مرة أخرى.", Toast.LENGTH_LONG).show()
                return
            }
        }
        if (allApps.isEmpty()) {
            Toast.makeText(this, "لا توجد تطبيقات قابلة للاختيار.", Toast.LENGTH_SHORT).show()
            return
        }
        val selected = selectedPackageSet()
        val candidates = allApps.filterNot { selected.contains(it.packageName) }
        if (candidates.isEmpty()) {
            Toast.makeText(this, "كل التطبيقات المتاحة أُضيفت بالفعل.", Toast.LENGTH_SHORT).show()
            return
        }
        val checked = BooleanArray(candidates.size)
        val pickerContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(4), dp(18), dp(4))
        }
        val search = EditText(this).apply {
            hint = "ابحث عن تطبيق..."
            isSingleLine = true
            textSize = 14f
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(FocusPalette.elevatedSurface(dark), border)
        }
        pickerContent.addView(search, LinearLayout.LayoutParams(-1, dp(48)))
        val selectedCount = TextView(this).apply {
            text = "تطبيقات محددة: 0"
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(dp(2), dp(8), dp(2), dp(8))
        }
        pickerContent.addView(selectedCount)
        val choices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val choicesScroll = ScrollView(this).apply {
            isFillViewport = false
            isNestedScrollingEnabled = true
            isVerticalScrollBarEnabled = false
            addView(choices)
        }
        val availableHeightDp = (resources.displayMetrics.heightPixels / resources.displayMetrics.density).toInt()
        pickerContent.addView(
            choicesScroll,
            LinearLayout.LayoutParams(-1, dp((availableHeightDp - 280).coerceIn(180, 420)))
        )

        fun refreshCount() {
            val count = checked.count { it }
            selectedCount.text = "تطبيقات محددة: $count"
        }
        fun renderChoices(query: String) {
            choices.removeAllViews()
            val visible = candidates.indices.filter {
                candidates[it].label.contains(query.trim(), ignoreCase = true)
            }
            if (visible.isEmpty()) {
                choices.addView(TextView(this).apply {
                    text = if (query.isBlank()) "لا توجد تطبيقات متاحة." else "لا توجد تطبيقات تطابق البحث."
                    textSize = 13f
                    setTextColor(secondaryText)
                    gravity = Gravity.CENTER
                    setPadding(dp(12), dp(24), dp(12), dp(24))
                })
                return
            }
            visible.forEach { index ->
                val app = candidates[index]
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(56)
                    setPadding(dp(8), dp(5), dp(8), dp(5))
                    background = rounded(
                        if (checked[index]) FocusPalette.accentSurface(dark) else surface,
                        border
                    )
                }
                val icon = try {
                    packageManager.getApplicationIcon(app.packageName)
                } catch (_: PackageManager.NameNotFoundException) {
                    packageManager.defaultActivityIcon
                }
                row.addView(ImageView(this).apply {
                    setImageDrawable(icon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = null
                }, LinearLayout.LayoutParams(dp(40), dp(40)))
                row.addView(TextView(this).apply {
                    text = app.label
                    textSize = 14f
                    setTextColor(primaryText)
                    setPadding(dp(10), 0, dp(4), 0)
                }, LinearLayout.LayoutParams(0, -2, 1f))
                val check = CheckBox(this).apply {
                    isChecked = checked[index]
                    minHeight = dp(48)
                    buttonTintList = android.content.res.ColorStateList.valueOf(accent)
                    setOnCheckedChangeListener { _, value ->
                        checked[index] = value
                        row.background = rounded(
                            if (value) FocusPalette.accentSurface(dark) else surface,
                            border
                        )
                        refreshCount()
                    }
                }
                row.addView(check)
                row.setOnClickListener { check.isChecked = !check.isChecked }
                choices.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                    bottomMargin = dp(4)
                })
            }
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderChoices(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        renderChoices("")

        val dialog = AlertDialog.Builder(this)
            .setTitle("اختر التطبيقات")
            .setView(pickerContent)
            .setPositiveButton("إضافة المحدد") { _, _ ->
                candidates.forEachIndexed { index, app ->
                    if (checked[index]) selected.add(app.packageName)
                }
                prefs.edit().putStringSet(KEY_SELECTED_APPS, selected).apply()
                renderApps()
            }
            .setNegativeButton("إلغاء", null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).minHeight = dp(48)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).minHeight = dp(48)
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
        summaryLabel.text = "التطبيقات المختارة: ${selected.size}"
        if (selected.isEmpty()) {
            val emptyState = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = rounded(FocusPalette.accentSurface(dark), border)
            }
            emptyState.addView(ImageView(this).apply {
                setImageResource(android.R.drawable.ic_menu_manage)
                imageTintList = android.content.res.ColorStateList.valueOf(FocusPalette.accentText(dark))
                contentDescription = null
            }, LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                gravity = Gravity.CENTER
                bottomMargin = dp(5)
            })
            emptyState.addView(TextView(this).apply {
                text = "لم تختر تطبيقات بعد"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
                gravity = Gravity.CENTER
            })
            emptyState.addView(TextView(this).apply {
                text = "اختر التطبيقات التي تريد متابعة حدودها اليومية."
                textSize = 12f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, dp(7))
            })
            emptyState.addView(button("+ إضافة تطبيق", true) { showAppPicker() })
            list.addView(emptyState)
            return
        }
        selected.forEach { packageName ->
            val label = appLabel(packageName)
            val current = limits[packageName] ?: AppUsageLimit(packageName)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), dp(12), dp(13), dp(12))
                background = GradientDrawable().apply {
                    setColor(FocusPalette.elevatedSurface(dark))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), border)
                }
            }
            val appHeader = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val appIcon = try {
                packageManager.getApplicationIcon(packageName)
            } catch (_: PackageManager.NameNotFoundException) {
                packageManager.defaultActivityIcon
            }
            appHeader.addView(ImageView(this).apply {
                setImageDrawable(appIcon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = null
            }, LinearLayout.LayoutParams(dp(40), dp(40)))
            appHeader.addView(TextView(this).apply {
                text = label
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
                setPadding(dp(10), 0, 0, 0)
            })
            row.addView(appHeader)
            row.addView(TextView(this).apply {
                text = if (current.minutesPerDay > 0 || current.launchesPerDay > 0)
                    "مرات الفتح اليوم: ${UsageLimitManager.launchesToday(this@UsageLimitsActivity, packageName)}"
                else "لا يوجد حد محفوظ بعد."
                textSize = 11f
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
            fun limitField(label: String, field: EditText) = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@UsageLimitsActivity).apply {
                    text = label
                    textSize = 11f
                    setTextColor(secondaryText)
                    setPadding(dp(2), 0, dp(2), dp(4))
                })
                addView(field, LinearLayout.LayoutParams(-1, dp(48)))
            }
            fields.addView(limitField("حد الوقت اليومي", minutes), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
            fields.addView(limitField("حد مرات الفتح", launches), LinearLayout.LayoutParams(0, -2, 1f))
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
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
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
            }, LinearLayout.LayoutParams(0, dp(48), 0.72f))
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
        if (!::status.isInitialized || !::accessibilityStatus.isInitialized) return
        val usageLimitsEnabled = prefs.getBoolean("usage_limits_enabled", false)
        val usageAccessGranted = UsageLimitManager.isUsageAccessGranted(this)
        val runtimeEnabled = FocusRuntimeManager.isEnabled(this)
        val accessibilityEnabled = FocusServiceReadiness.isAccessibilityEnabled(this)
        val accessibilityConnected = FocusServiceReadiness.isAccessibilityConnected(this)
        val accessibilityReady = FocusServiceReadiness.isAccessibilityReady(this)

        accessibilityStatus.text = when {
            !usageLimitsEnabled ->
                "حدود الاستخدام متوقفة؛ لن تُجمع عدادات مرات الفتح ولن تُطبّق أي حدود."
            !runtimeEnabled ->
                "الإيقاف العام لـ FocusGate مفعّل؛ لن تُطبّق حدود الاستخدام حتى تعيد تشغيل التطبيق."
            !accessibilityEnabled ->
                "خدمة إمكانية الوصول غير مفعّلة في Android؛ لا يمكن تطبيق حد الوقت أو مرات الفتح."
            !accessibilityConnected ->
                "إذن إمكانية الوصول مفعّل، لكن الخدمة غير متصلة حاليًا؛ لن تُطبّق الحدود حتى تتصل."
            else ->
                "خدمة إمكانية الوصول متصلة وجاهزة لمراقبة التطبيق وتطبيق حدود الوقت ومرات الفتح."
        }
        val accessibilityStatusReady = !usageLimitsEnabled || accessibilityReady
        accessibilityStatus.setTextColor(
            if (accessibilityStatusReady) FocusPalette.success(dark) else FocusPalette.warning(dark)
        )
        accessibilityStatus.background = rounded(
            if (accessibilityStatusReady) FocusPalette.accentSurface(dark) else FocusPalette.softCoral(dark),
            border
        )
        accessibilityButton.visibility = if (
            usageLimitsEnabled && runtimeEnabled && !accessibilityReady
        ) {
            android.view.View.VISIBLE
        } else {
            android.view.View.GONE
        }

        status.text = when {
            !usageLimitsEnabled ->
                "لن يتم طلب صلاحية إحصائيات الاستخدام قبل تفعيل حدود الاستخدام."
            usageAccessGranted ->
                "صلاحية إحصائيات الاستخدام متاحة؛ يمكن قياس حد الوقت."
            else ->
                "صلاحية إحصائيات الاستخدام غير ممنوحة؛ حد الوقت لن يعمل، حتى مع اتصال Accessibility."
        }
        status.setTextColor(
            if (!usageLimitsEnabled || usageAccessGranted) FocusPalette.success(dark)
            else FocusPalette.warning(dark)
        )
        status.background = rounded(
            if (!usageLimitsEnabled || usageAccessGranted) FocusPalette.accentSurface(dark)
            else FocusPalette.softCoral(dark),
            border
        )
        accessButton.visibility = if (usageLimitsEnabled && !usageAccessGranted) {
            android.view.View.VISIBLE
        } else {
            android.view.View.GONE
        }
        enabledCheck.isChecked = usageLimitsEnabled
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

    private fun card() = FocusUiComponents.card(this, dark, horizontalPaddingDp = 14, cornerRadiusDp = 18, elevationDp = 2)

    private fun button(label: String, primary: Boolean, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 11f
        FocusUiComponents.styleButton(this@UsageLimitsActivity, this, dark, primary, 10, 5, 13)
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
