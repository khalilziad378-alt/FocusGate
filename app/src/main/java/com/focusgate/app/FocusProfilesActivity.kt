package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.app.AlarmManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.net.VpnService
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.Manifest
import android.content.pm.PackageManager
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class FocusProfilesActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private var dark = true
    private val bg get() = FocusPalette.background(dark)
    private val surface get() = FocusPalette.surface(dark)
    private val primaryText get() = FocusPalette.primaryText(dark)
    private val secondaryText get() = FocusPalette.secondaryText(dark)
    private val accent get() = FocusPalette.accent(dark)
    private val border get() = FocusPalette.border(dark)
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        dark = ThemeMode.isDark(this)
        setTheme(ThemeMode.themeResourceId(dark))
        super.onCreate(savedInstanceState)
        ThemeMode.applyWindow(this, dark)
        prefs.edit().putBoolean("dark_theme", dark).apply()
        buildScreen()
        renderProfiles()
    }

    override fun onResume() {
        super.onResume()
        dark = ThemeMode.isDark(this)
        ThemeMode.applyWindow(this, dark)
        prefs.edit().putBoolean("dark_theme", dark).apply()
        FocusScheduleManager.scheduleNext(this)
        if (::list.isInitialized) {
            buildScreen()
            renderProfiles()
        }
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(18))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.backgroundGradient(dark))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.backgroundGradient(dark))
        }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content, LinearLayout.LayoutParams(-1, -2))

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "الملفات الشخصية"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(button("رجوع", false) { finish() })
        content.addView(header)

        val alarmManager = getSystemService(AlarmManager::class.java)
        val exactGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        val notificationPermissionGranted = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        val introCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(FocusPalette.accentSurface(dark), FocusPalette.surface(dark))).apply {
                cornerRadius = dp(17).toFloat()
                setStroke(dp(1), accent)
            }
        }
        introCard.addView(TextView(this).apply {
            text = "ملفات لكل وقت"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        introCard.addView(TextView(this).apply {
            text = "احفظ إعدادًا لكل مادة أو نشاط، ثم فعّله بنقرة أو اربطه بأيام الأسبوع."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(12))
        })
        introCard.addView(button("حفظ الإعدادات الحالية كملف", true) { promptCreateProfile() })
        content.addView(introCard)

        val scheduleCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.cardGradient(dark)).apply {
                cornerRadius = dp(17).toFloat()
                setStroke(dp(1), border)
            }
        }
        scheduleCard.addView(TextView(this).apply {
            text = "حالة الجدولة"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        scheduleCard.addView(TextView(this).apply {
            text = when {
                exactGranted && Build.VERSION.SDK_INT < Build.VERSION_CODES.S ->
                    "الجداول وتنبيهات مراحل جلسات التركيز الدقيقة متاحة دون إذن إضافي على هذا الإصدار."
                exactGranted && notificationPermissionGranted ->
                    "المنبّهات الدقيقة متاحة للجداول ومراحل التركيز. يظل التوقيت خاضعًا لقيود الجهاز والبطارية."
                exactGranted ->
                    "المنبّهات الدقيقة متاحة، لكن إشعارات الجلسات تحتاج إذن الإشعارات."
                notificationPermissionGranted ->
                    "المنبّهات الدقيقة غير مسموحة؛ قد تتأخر تنبيهات مراحل التركيز أثناء نوم الهاتف، وستعمل الجداول كتذكيرات."
                else ->
                    "المنبّهات الدقيقة والإشعارات غير مفعّلة؛ قد تتأخر تنبيهات المراحل ولن تعمل الجداول إلا بعد منح الإذن المناسب."
            }
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(8))
        })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !exactGranted) {
            scheduleCard.addView(button("السماح بالمنبّهات الدقيقة", false) {
                try {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                            .setData(Uri.parse("package:" + packageName))
                    )
                } catch (_: Exception) {
                    Toast.makeText(this, "تعذر فتح إعدادات المنبهات الدقيقة على هذا الجهاز.", Toast.LENGTH_LONG).show()
                }
            })
        }
        if (Build.VERSION.SDK_INT >= 33 && !notificationPermissionGranted) {
            scheduleCard.addView(button("السماح بإشعارات التذكير", false) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_SCHEDULE_NOTIFICATIONS)
            })
        }
        val scheduleLp = LinearLayout.LayoutParams(-1, -2)
        scheduleLp.topMargin = dp(12)
        scheduleLp.bottomMargin = dp(8)
        content.addView(scheduleCard, scheduleLp)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list)
        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        ThemeMode.applySystemBarInsets(page)
        setContentView(page)
    }

    private fun activateProfile(profile: FocusProfile) {
        val websiteBlockingRequired = profile.mode == "determined" && profile.blockWebsitesEnabled
        if (websiteBlockingRequired && profile.blockedDomains.isEmpty()) {
            Toast.makeText(
                this,
                "لم يُفعّل الملف: قائمة المواقع فارغة. أضف النطاقات ثم احفظ الملف مرة أخرى.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        FocusProfileStore.apply(this, profile)
        if (!websiteBlockingRequired) {
            Toast.makeText(this, "تم تفعيل الملف الشخصي. حظر المواقع غير مطلوب في هذا الملف.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val consent = FocusProfileVpnController.consentIntent(this)
        if (consent != null) {
            pendingProfileVpnStart = true
            startActivityForResult(consent, REQUEST_PROFILE_VPN)
        } else {
            val started = FocusProfileVpnController.startIfAlreadyAuthorized(this)
            Toast.makeText(
                this,
                if (started) "تم تفعيل الملف وأُرسل طلب تشغيل VPN. لم تُثبت جاهزية النفق بعد؛ تحقق من شاشة حظر المواقع."
                else "تم تفعيل الملف، لكن تعذر إرسال طلب تشغيل VPN. راجع شاشة حظر المواقع.",
                Toast.LENGTH_LONG
            ).show()
            finish()
        }
    }

    private var pendingProfileVpnStart = false

    @Deprecated("Handled for Android VPN consent activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PROFILE_VPN) return
        if (pendingProfileVpnStart && resultCode == RESULT_OK) {
            val started = FocusProfileVpnController.startIfAlreadyAuthorized(this)
            Toast.makeText(
                this,
                if (started) "تم منح إذن VPN وأُرسل طلب تشغيل النفق. تحقق من جاهزيته في شاشة حظر المواقع."
                else "تعذر إرسال طلب تشغيل حظر المواقع؛ راجع إعداداته.",
                Toast.LENGTH_LONG
            ).show()
        } else {
            Toast.makeText(
                this,
                "تم تفعيل الملف، لكن حظر المواقع لم يبدأ لأن إذن VPN لم يُمنح.",
                Toast.LENGTH_LONG
            ).show()
        }
        pendingProfileVpnStart = false
        finish()
    }

    private fun promptCreateProfile() {
        val input = EditText(this).apply {
            hint = "مثال: مذاكرة الكيمياء"
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(surface, border)
        }
        AlertDialog.Builder(this)
            .setTitle("اسم الملف")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isBlank()) {
                    Toast.makeText(this, "اكتب اسمًا للملف أولًا.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                FocusProfileStore.createFromCurrent(this, name)
                renderProfiles()
                Toast.makeText(this, "تم حفظ الملف الشخصي.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showEditProfileDialog(profile: FocusProfile) {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(6), dp(18), dp(4))
        }
        fun fieldLabel(text: String) = TextView(this).apply {
            this.text = text
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(dp(2), dp(8), dp(2), dp(4))
        }
        val nameInput = EditText(this).apply {
            setText(profile.name)
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            maxLines = 1
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(surface, border)
        }
        form.addView(fieldLabel("اسم الملف"))
        form.addView(nameInput, LinearLayout.LayoutParams(-1, dp(48)))

        val modes = listOf("بومودورو", "الحظر", "الالتزام")
        val modeValues = listOf("study", "determined", "strict")
        val modePicker = Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(
                this@FocusProfilesActivity,
                android.R.layout.simple_spinner_dropdown_item,
                modes
            )
            setSelection(modeValues.indexOf(profile.mode).coerceAtLeast(0))
        }
        form.addView(fieldLabel("الوضع"))
        form.addView(modePicker, LinearLayout.LayoutParams(-1, dp(48)))

        val initialMinutes = ((profile.durationSeconds + 59) / 60).coerceAtLeast(1)
        val durationInput = EditText(this).apply {
            setText(initialMinutes.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(surface, border)
        }
        form.addView(fieldLabel("مدة الجلسة بالدقائق"))
        form.addView(durationInput, LinearLayout.LayoutParams(-1, dp(48)))
        val durationHelp = TextView(this).apply {
            text = "تبقى إعدادات التطبيقات والمواقع والجولات والجدول كما هي."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(dp(2), dp(8), dp(2), dp(2))
        }
        form.addView(durationHelp)
        fun refreshDurationEditability() {
            val mode = modeValues.getOrNull(modePicker.selectedItemPosition) ?: profile.mode
            val usesPomodoro = when (mode) {
                "study" -> profile.pomodoroEnabled
                "determined" -> profile.blockPomodoroEnabled
                else -> false
            }
            durationInput.isEnabled = !usesPomodoro
            durationInput.alpha = if (usesPomodoro) 0.55f else 1f
            durationHelp.text = if (usesPomodoro) {
                "مدة بومودورو تُحسب من الجولات والتركيز والاستراحة. بقية إعدادات الملف محفوظة."
            } else {
                "تبقى إعدادات التطبيقات والمواقع والجولات والجدول كما هي."
            }
        }
        modePicker.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?,
                view: android.view.View?,
                position: Int,
                id: Long
            ) {
                refreshDurationEditability()
            }
        }
        refreshDurationEditability()
        val dialogScroll = ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = false
            addView(form)
        }

        AlertDialog.Builder(this)
            .setTitle("تعديل الملف")
            .setView(dialogScroll)
            .setPositiveButton("حفظ") { _, _ ->
                val name = nameInput.text.toString().trim()
                val minutes = durationInput.text.toString().toIntOrNull()
                if (name.isBlank() || minutes == null || minutes !in 1..720) {
                    Toast.makeText(this, "أدخل اسمًا ومدة بين دقيقة و12 ساعة.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val durationSeconds = if (minutes == initialMinutes) {
                    profile.durationSeconds
                } else {
                    minutes * 60
                }
                val candidate = profile.copy(
                    name = name.take(32),
                    mode = modeValues[modePicker.selectedItemPosition],
                    durationMinutes = (durationSeconds + 59) / 60,
                    durationSeconds = durationSeconds
                )
                val conflict = if (candidate.scheduleEnabled) {
                    FocusScheduleManager.findOverlappingProfile(this, candidate)
                } else null
                if (conflict != null) {
                    Toast.makeText(
                        this,
                        "يتعارض التعديل مع موعد الملف «${conflict.name}». راجع الجدول قبل الحفظ.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setPositiveButton
                }
                FocusProfileStore.update(this, candidate)
                FocusScheduleManager.scheduleNext(this)
                renderProfiles()
                Toast.makeText(this, "تم تحديث الملف.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun renderProfiles() {
        list.removeAllViews()
        val profiles = FocusProfileStore.all(this).sortedBy { it.name }
        val scheduledCount = profiles.count { it.scheduleEnabled }

        val overview = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
            background = rounded(FocusPalette.accentSurface(dark), accent)
        }
        overview.addView(TextView(this).apply {
            text = "مساحات تركيز جاهزة"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        overview.addView(TextView(this).apply {
            text = "أنشئ إعدادًا لكل مادة أو نشاط، ثم فعّله أو اربطه بجدول أسبوعي."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(12))
        })
        val summaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        summaryRow.addView(summaryMetric(profiles.size.toString(), "ملف محفوظ"), LinearLayout.LayoutParams(0, -2, 1f))
        summaryRow.addView(summaryMetric(scheduledCount.toString(), "جدول نشط"), LinearLayout.LayoutParams(0, -2, 1f))
        summaryRow.addView(summaryMetric(profiles.count {
            if (it.mode == "determined") it.blockPomodoroEnabled
            else it.mode == "study" && it.pomodoroEnabled
        }.toString(), "بومودورو"), LinearLayout.LayoutParams(0, -2, 1f))
        overview.addView(summaryRow)
        val overviewParams = LinearLayout.LayoutParams(-1, -2)
        overviewParams.bottomMargin = dp(14)
        list.addView(overview, overviewParams)

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(9))
        }
        heading.addView(TextView(this).apply {
            text = "ملفاتك"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(pill(profiles.size.toString() + " ملف"))
        list.addView(heading)

        if (profiles.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(24), dp(20), dp(24))
                background = rounded(surface, border)
            }
            empty.addView(TextView(this).apply {
                text = "لا توجد ملفات حتى الآن"
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
                gravity = Gravity.CENTER
            })
            empty.addView(TextView(this).apply {
                text = "ابدأ بإنشاء ملف مثل «مذاكرة الكيمياء» أو «وقت الراحة». سيحفظ FocusGate إعدادات الوضع والمؤقت والقوائم."
                textSize = 12f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
                setPadding(0, dp(7), 0, dp(14))
            })
            empty.addView(button("إنشاء أول ملف", true) { promptCreateProfile() })
            list.addView(empty)
            return
        }

        if (scheduledCount == 0) {
            val noSchedules = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = rounded(surface, border)
            }
            noSchedules.addView(TextView(this).apply {
                text = "لا توجد جداول محفوظة"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            })
            noSchedules.addView(TextView(this).apply {
                text = "اختر «الجدول» في أي ملف لتحديد الأيام والوقت. حالة الإذن والبدء التلقائي موضحة أعلاه."
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(4), 0, 0)
            })
            list.addView(noSchedules, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(10)
            })
        }

        profiles.forEach { profile ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(15), dp(14), dp(15), dp(14))
                background = rounded(surface, border)
                elevation = dp(1).toFloat()
            }
            val titleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(TextView(this).apply {
                text = profile.name
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            titleRow.addView(pill(if (profile.scheduleEnabled) "مجدول" else "يدوي", if (profile.scheduleEnabled) FocusPalette.success(dark) else accent))
            card.addView(titleRow)

            val modeName = when (profile.mode) {
                "determined" -> "وضع الحظر"
                "strict" -> "وضع الالتزام"
                else -> "وضع بومودورو"
            }
            card.addView(TextView(this).apply {
                text = modeName
                textSize = 12f
                setTextColor(FocusPalette.accentText(dark))
                setPadding(0, dp(5), 0, dp(10))
            })

            val details = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val usesPomodoro = when (profile.mode) {
                "determined" -> profile.blockPomodoroEnabled
                "study" -> profile.pomodoroEnabled
                else -> false
            }
            val durationText = if (usesPomodoro) {
                profile.focusMinutes.toString() + " تركيز / " + profile.breakMinutes + " راحة"
            } else {
                SessionDuration.formatLabel(profile.durationSeconds)
            }
            details.addView(detailTile("المدة", durationText), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
            val listText = if (profile.appListMode == "block") {
                profile.allowedPackages.size.toString() + " محظور"
            } else {
                profile.allowedPackages.size.toString() + " مسموح"
            }
            val appsSummary = when {
                profile.mode == "study" -> "غير محظورة"
                profile.mode == "strict" -> "التطبيقات الأساسية"
                !profile.blockAppsEnabled -> "غير مفعّل"
                else -> listText
            }
            details.addView(detailTile("التطبيقات", appsSummary), LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(details)

            if (profile.mode == "determined") {
                val enabledFeatures = buildList {
                    if (profile.blockAppsEnabled) add("التطبيقات")
                    if (profile.blockWebsitesEnabled) add("المواقع")
                    if (profile.blockAppsEnabled && profile.blockNotificationsEnabled) add("الإشعارات")
                    if (profile.blockPomodoroEnabled) add("بومودورو")
                }
                card.addView(TextView(this).apply {
                    text = if (enabledFeatures.isEmpty()) {
                        "لا توجد قيود مفعّلة في هذا الملف."
                    } else {
                        "مكوّنات الحظر: " + enabledFeatures.joinToString(" · ")
                    }
                    textSize = 12f
                    setTextColor(secondaryText)
                    setPadding(0, dp(8), 0, dp(2))
                })
            }

            if (usesPomodoro) {
                card.addView(TextView(this).apply {
                    text = profile.rounds.toString() + " جولات · الإجمالي " +
                        (profile.focusMinutes * profile.rounds + profile.breakMinutes * (profile.rounds - 1)) + " دقيقة"
                    textSize = 12f
                    setTextColor(secondaryText)
                    setPadding(0, dp(7), 0, 0)
                })
            }
            val scheduleText = if (profile.scheduleEnabled) {
                "كل " + daysSummary(profile.scheduleDaysMask) + " · " + formatTime(profile.scheduleTimeMinutes)
            } else {
                "لا يوجد موعد متكرر لهذا الملف"
            }
            card.addView(TextView(this).apply {
                text = scheduleText
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(9), 0, dp(11))
            })

            val primaryActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            primaryActions.addView(button("تفعيل الملف", true) {
                activateProfile(profile)
            }, LinearLayout.LayoutParams(-1, dp(48)))
            card.addView(primaryActions)

            val secondaryActions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(6), 0, 0)
            }
            secondaryActions.addView(button("تعديل", false) {
                showEditProfileDialog(profile)
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) })
            secondaryActions.addView(button("الجدول", false) {
                showScheduleDialog(profile)
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) })
            secondaryActions.addView(button("حذف", false) {
                AlertDialog.Builder(this@FocusProfilesActivity)
                    .setTitle("حذف الملف")
                    .setMessage("هل تريد حذف ملف «" + profile.name + "»؟")
                    .setPositiveButton("حذف") { _, _ ->
                        FocusProfileStore.delete(this@FocusProfilesActivity, profile.id)
                        renderProfiles()
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
            card.addView(secondaryActions)
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.bottomMargin = dp(10)
            list.addView(card, lp)
        }
    }

    private fun summaryMetric(number: String, label: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(this@FocusProfilesActivity).apply {
            text = number
            textSize = 23f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        addView(TextView(this@FocusProfilesActivity).apply {
            text = label
            textSize = 11f
            setTextColor(secondaryText)
        })
    }

    private fun detailTile(label: String, value: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(10), dp(8), dp(10), dp(8))
        background = rounded(bg, border)
        addView(TextView(this@FocusProfilesActivity).apply {
            text = label
            textSize = 11f
            setTextColor(secondaryText)
        })
        addView(TextView(this@FocusProfilesActivity).apply {
            text = value
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            setPadding(0, dp(3), 0, 0)
        })
    }

    private fun pill(label: String, tint: Int = accent) = TextView(this).apply {
        text = label
        textSize = 11f
        setTypeface(null, Typeface.BOLD)
        setTextColor(if (tint == accent) FocusPalette.accentText(dark) else tint)
        setPadding(dp(9), dp(5), dp(9), dp(5))
        background = rounded(FocusPalette.accentSurface(dark), tint)
    }

    private fun showScheduleDialog(profile: FocusProfile) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(4))
        }
        val enabled = CheckBox(this).apply {
            text = "تفعيل الجدولة الأسبوعية"
            textSize = 14f
            setTextColor(primaryText)
            minHeight = dp(48)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            isChecked = profile.scheduleEnabled
        }
        container.addView(enabled)
        val timePicker = android.widget.TimePicker(this).apply {
            setIs24HourView(true)
            hour = profile.scheduleTimeMinutes / 60
            minute = profile.scheduleTimeMinutes % 60
        }
        container.addView(TextView(this).apply {
            text = "وقت بدء الجلسة"
            textSize = 13f
            setTextColor(primaryText)
        })
        container.addView(timePicker)

        val dayNames = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
        val checks = dayNames.mapIndexed { index, name ->
            CheckBox(this).apply {
                text = name
                textSize = 13f
                setTextColor(primaryText)
                buttonTintList = android.content.res.ColorStateList.valueOf(accent)
                isChecked = profile.scheduleDaysMask and (1 shl index) != 0
            }
        }
        val days = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        checks.forEach { check ->
            check.minHeight = dp(48)
            days.addView(check, LinearLayout.LayoutParams(-1, -2))
        }
        container.addView(TextView(this).apply {
            text = "أيام التكرار"
            textSize = 13f
            setTextColor(primaryText)
        })
        container.addView(days)

        val dialogScroll = ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = false
            addView(container)
        }
        AlertDialog.Builder(this)
            .setTitle("جدولة " + profile.name)
            .setView(dialogScroll)
            .setPositiveButton("حفظ الجدول") { _, _ ->
                val mask = checks.mapIndexedNotNull { index, check ->
                    if (check.isChecked) 1 shl index else null
                }.fold(0) { acc, value -> acc or value }
                if (enabled.isChecked && mask == 0) {
                    Toast.makeText(this, "اختر يومًا واحدًا على الأقل.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val candidate = profile.copy(
                    scheduleEnabled = enabled.isChecked,
                    scheduleTimeMinutes = timePicker.hour * 60 + timePicker.minute,
                    scheduleDaysMask = mask
                )
                val totalSeconds = if (candidate.pomodoroEnabled) {
                    (candidate.focusMinutes * candidate.rounds +
                        candidate.breakMinutes * (candidate.rounds - 1)) * 60
                } else {
                    candidate.durationSeconds
                }
                if (enabled.isChecked && totalSeconds > SessionDuration.MAX_SECONDS) {
                    Toast.makeText(this, "مدة الجلسة المجدولة لا يمكن أن تتجاوز 12 ساعة. قلّل الجولات أو المدد.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val conflicting = if (enabled.isChecked) {
                    FocusScheduleManager.findOverlappingProfile(this, candidate)
                } else null
                if (conflicting != null) {
                    Toast.makeText(
                        this,
                        "يتعارض هذا الموعد مع ملف «" + conflicting.name + "». غيّر الوقت أو الأيام أو مدة إحدى الجلستين.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setPositiveButton
                }
                FocusProfileStore.update(this, candidate)
                FocusScheduleManager.scheduleNext(this)
                if (enabled.isChecked && Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_SCHEDULE_NOTIFICATIONS)
                }
                renderProfiles()
                Toast.makeText(this, if (enabled.isChecked) "تم حفظ الجدول الأسبوعي." else "تم إيقاف الجدولة.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun daysSummary(mask: Int): String {
        val names = listOf("أح", "إث", "ثل", "أر", "خم", "جم", "سب")
        return names.filterIndexed { index, _ -> mask and (1 shl index) != 0 }
            .joinToString("، ").ifEmpty { "لا توجد أيام" }
    }

    private fun formatTime(minutes: Int) =
        "%02d:%02d".format(minutes / 60, minutes % 60)

    private fun button(label: String, primary: Boolean, action: () -> Unit) =
        Button(this).apply {
            text = label
            textSize = 12f
            FocusUiComponents.styleButton(this@FocusProfilesActivity, this, dark, primary, 9, 5)
            setOnClickListener { action() }
        }

    private fun rounded(color: Int, stroke: Int) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        when (color) {
            surface -> FocusPalette.cardGradient(dark)
            bg -> FocusPalette.backgroundGradient(dark)
            FocusPalette.accentSurface(dark) -> intArrayOf(color, surface)
            else -> intArrayOf(color, color)
        }
    ).apply {
        cornerRadius = dp(14).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_PROFILE_VPN = 7401
        private const val REQUEST_SCHEDULE_NOTIFICATIONS = 7402
    }
}
