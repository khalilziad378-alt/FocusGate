package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.content.ComponentName
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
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


    private fun appVersionLabel(): String {
        val versionName = try {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (_: Exception) {
            null
        }
        return versionName?.let { "FocusGate · الإصدار $it" } ?: "FocusGate"
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(20))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.backgroundGradient(dark))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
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
            setPadding(0, dp(5), 0, dp(10))
        })

        content.addView(section("المظهر"))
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
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                if (index < 2) marginEnd = dp(6)
            })
        }
        appearance.addView(appearanceOptions)
        content.addView(appearance)

        content.addView(section("خدمات التركيز"))
        val runtimeCard = card()
        val runtimeSwitch = Switch(this).apply {
            text = "تشغيل خدمات FocusGate"
            textSize = 14f
            setTextColor(primaryText)
            minHeight = dp(48)
            isChecked = FocusRuntimeManager.isEnabled(this@SettingsActivity)
        }
        var changingRuntimeSwitch = false
        val runtimeHelp = TextView(this).apply {
            text = "عند الإيقاف تنتهي الجلسة ويتوقف VPN والأصوات والمواعيد، ولا تبدأ جلسات جديدة حتى تعيد تشغيل الخدمات. إعداداتك تبقى محفوظة."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, dp(4))
        }
        fun persistRuntimeState(enabled: Boolean) {
            runtimeSwitch.isEnabled = false
            runtimeHelp.text = if (enabled) {
                "جارٍ تشغيل خدمات FocusGate..."
            } else {
                "جارٍ إيقاف الجلسة وحفظ حالتها..."
            }
            Thread({
                val saved = try {
                    FocusRuntimeManager.setEnabled(this@SettingsActivity, enabled)
                } catch (_: Exception) {
                    false
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    changingRuntimeSwitch = true
                    runtimeSwitch.isChecked = enabled
                    changingRuntimeSwitch = false
                    runtimeSwitch.isEnabled = true
                    runtimeHelp.text = when {
                        !saved -> "تغيّرت حالة التشغيل داخل التطبيق، لكن Android لم يؤكد حفظها على القرص. أعد المحاولة قبل إغلاق التطبيق."
                        enabled -> "الخدمات مفعّلة. لا يبدأ الحظر إلا عند تشغيله."
                        else -> "الخدمات متوقفة، وتم حفظ الإيقاف. يمكنك تشغيلها من هنا."
                    }
                    runtimeHelp.setTextColor(
                        if (saved) secondaryText else FocusPalette.warning(dark)
                    )
                    if (!saved) {
                        Toast.makeText(
                            this@SettingsActivity,
                            "تعذر تأكيد حفظ حالة الإيقاف. أعد المحاولة.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }, "FocusGate-RuntimeToggle").start()
        }

        runtimeSwitch.setOnCheckedChangeListener { _, checked ->
            if (changingRuntimeSwitch) return@setOnCheckedChangeListener
            if (checked) {
                persistRuntimeState(true)
            } else {
                changingRuntimeSwitch = true
                runtimeSwitch.isChecked = true
                changingRuntimeSwitch = false
                AlertDialog.Builder(this@SettingsActivity)
                    .setTitle("إيقاف خدمات FocusGate؟")
                    .setMessage("سيتم إنهاء الجلسة الحالية وإيقاف VPN والمواعيد. لن تُحذف إعداداتك.")
                    .setPositiveButton("إيقاف") { _, _ ->
                        persistRuntimeState(false)
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
        }
        runtimeCard.addView(runtimeSwitch)
        runtimeCard.addView(runtimeHelp)
        content.addView(runtimeCard)

        content.addView(section("الملفات والجداول"))
        val profilesCard = card()
        profilesCard.addView(settingRow(
            "الملفات والجداول",
            "أنشئ ملفات للأوضاع الثلاثة وحدد مواعيدها.",
            "فتح الملفات"
        ) { startActivity(Intent(this, FocusProfilesActivity::class.java)) })
        content.addView(profilesCard)

        content.addView(section("حدود الاستخدام"))
        val limitsCard = card()
        limitsCard.addView(settingRow(
            "حدود الاستخدام اليومية",
            "ضع حدًا للوقت أو عدد مرات فتح التطبيق في اليوم.",
            "إدارة الحدود"
        ) { startActivity(Intent(this, UsageLimitsActivity::class.java)) })
        content.addView(limitsCard)

        content.addView(section("الإحصائيات"))
        val statsCard = card()
        statsCard.addView(settingRow(
            "إحصائيات التركيز",
            "راجع الجلسات التي بدأت أو اكتملت والوقت المسجل.",
            "عرض الإحصائيات"
        ) { startActivity(Intent(this, FocusStatsActivity::class.java)) })
        content.addView(statsCard)

        content.addView(section("الأصوات"))
        val soundCard = card()
        val soundStatus = TextView(this).apply {
            text = "يمكنك تشغيل كل صوت أو إيقافه واختيار ملف صوتي من الهاتف."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(8))
        }
        val soundSwitch = Switch(this).apply {
            text = "تفعيل جميع أصوات FocusGate"
            textSize = 14f
            setTextColor(primaryText)
            minHeight = dp(48)
            isChecked = prefs.getBoolean("focus_sounds_enabled", true)
        }
        soundCard.addView(soundSwitch)
        soundCard.addView(TextView(this).apply {
            text = "إعدادات مستقلة لكل حدث، مع أصوات محلية اختيارية."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(7))
        })
        val soundDetails = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        soundCard.addView(Button(this).apply {
            styleButton(this, false)
            text = "إعداد أصوات كل حدث"
            setOnClickListener {
                val expanded = soundDetails.visibility != android.view.View.VISIBLE
                soundDetails.visibility = if (expanded) android.view.View.VISIBLE else android.view.View.GONE
                text = if (expanded) "إخفاء إعدادات الأحداث" else "إعداد أصوات كل حدث"
            }
        }, LinearLayout.LayoutParams(-1, dp(48)))

        val cueOptions = listOf(
            FocusSoundController.Cue.START,
            FocusSoundController.Cue.BREAK,
            FocusSoundController.Cue.FOCUS,
            FocusSoundController.Cue.WARNING,
            FocusSoundController.Cue.COMPLETE,
            FocusSoundController.Cue.SCHEDULE_REMINDER
        )
        val cueStateRefreshers = mutableListOf<() -> Unit>()
        cueOptions.forEachIndexed { index, cue ->
            val cuePanel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            val cueHeader = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val cueSwitch = Switch(this).apply {
                text = cue.label
                textSize = 13f
                setTextColor(primaryText)
                minHeight = dp(48)
                isChecked = FocusSoundController.isCueEnabled(this@SettingsActivity, cue)
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit()
                        .putBoolean(FocusSoundController.cueEnabledPreferenceKey(cue), checked)
                        .apply()
                    if (!checked) FocusSoundController.stopAll()
                    soundStatus.text = if (checked) {
                        "تم تشغيل صوت ${cue.label}."
                    } else {
                        "تم إيقاف صوت ${cue.label}."
                    }
                    soundStatus.setTextColor(if (checked) FocusPalette.success(dark) else secondaryText)
                    cueStateRefreshers.forEach { it() }
                }
            }
            cueHeader.addView(cueSwitch, LinearLayout.LayoutParams(0, -2, 1f))
            cuePanel.addView(cueHeader)

            val selectedName = FocusSoundController.customSoundName(this, cue)
                ?: "الصوت الافتراضي المرفق"
            val fileLabel = TextView(this).apply {
                val isCustom = FocusSoundController.customSoundUri(this@SettingsActivity, cue) != null
                text = if (isCustom) "صوت مخصص: $selectedName" else "الصوت الافتراضي: $selectedName"
                textSize = 11f
                setTextColor(if (isCustom) FocusPalette.accentText(dark) else secondaryText)
                setPadding(0, dp(2), 0, dp(6))
            }
            cuePanel.addView(fileLabel)
            var refreshCueState: (() -> Unit)? = null
            cueStateRefreshers += { refreshCueState?.invoke() }

            val presets = FocusSoundController.presetOptions()
            val presetSpinner = android.widget.Spinner(this).apply {
                adapter = android.widget.ArrayAdapter(
                    this@SettingsActivity,
                    android.R.layout.simple_spinner_dropdown_item,
                    presets.map { it.label }
                ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
                val savedIndex = presets.indexOfFirst {
                    it.id == FocusSoundController.selectedPresetId(this@SettingsActivity, cue)
                }.coerceAtLeast(0)
                setSelection(savedIndex, false)
            }
            cuePanel.addView(TextView(this).apply {
                text = "النغمة المدمجة"
                textSize = 11f
                setTextColor(secondaryText)
                setPadding(0, dp(2), 0, dp(3))
            })
            cuePanel.addView(presetSpinner, LinearLayout.LayoutParams(-1, dp(48)))
            presetSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                    val chosen = presets.getOrNull(position) ?: return
                    prefs.edit().putString(FocusSoundController.presetPreferenceKey(cue), chosen.id).apply()
                    soundStatus.text = "تم اختيار نغمة «${chosen.label}» لصوت ${cue.label}."
                    soundStatus.setTextColor(secondaryText)
                }
            }

            val cueActions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val chooseButton = Button(this).apply {
                styleButton(this, false)
                text = if (FocusSoundController.customSoundUri(this@SettingsActivity, cue) == null) {
                    "إضافة صوت"
                } else {
                    "تغيير الصوت"
                }
                textSize = 11f
                minWidth = 0
                setOnClickListener { openSoundPicker(cue) }
            }
            val previewButton = Button(this).apply {
                styleButton(this, false)
                text = "تجربة"
                textSize = 11f
                minWidth = 0
                setOnClickListener { clickedView ->
                    if (!soundSwitch.isChecked || !cueSwitch.isChecked) {
                        soundStatus.text = "فعّل الصوت العام وصوت هذا الحدث أولًا."
                        soundStatus.setTextColor(FocusPalette.warning(dark))
                    } else {
                        clickedView.isEnabled = false
                        soundStatus.text = "جارٍ تشغيل ${cue.label}..."
                        FocusSoundController.play(this@SettingsActivity, cue) { success, message ->
                            clickedView.isEnabled = true
                            soundStatus.text = message
                            soundStatus.setTextColor(
                                if (success) FocusPalette.success(dark) else FocusPalette.danger(dark)
                            )
                        }
                    }
                }
            }
            val resetButton = Button(this).apply {
                styleButton(this, false)
                text = "الافتراضي"
                textSize = 11f
                minWidth = 0
                setOnClickListener {
                    val uriText = FocusSoundController.customSoundUri(this@SettingsActivity, cue)
                    if (uriText != null) {
                        try {
                            contentResolver.releasePersistableUriPermission(
                                Uri.parse(uriText),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        } catch (_: Exception) {}
                    }
                    prefs.edit()
                        .remove(FocusSoundController.cueUriPreferenceKey(cue))
                        .remove(FocusSoundController.cueNamePreferenceKey(cue))
                        .putString(FocusSoundController.presetPreferenceKey(cue), FocusSoundController.Preset.CLASSIC.id)
                        .apply()
                    presetSpinner.setSelection(0)
                    fileLabel.text = "الصوت الافتراضي: الصوت الافتراضي المرفق"
                    fileLabel.setTextColor(secondaryText)
                    refreshCueState?.invoke()
                    chooseButton.text = "إضافة صوت"
                    soundStatus.text = "عاد صوت ${cue.label} إلى الصوت الافتراضي."
                    soundStatus.setTextColor(FocusPalette.success(dark))
                }
            }
            cueActions.addView(chooseButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginEnd = dp(5)
            })
            cueActions.addView(previewButton, LinearLayout.LayoutParams(0, dp(48), 0.72f).apply {
                marginEnd = dp(5)
            })
            cueActions.addView(resetButton, LinearLayout.LayoutParams(0, dp(48), 0.9f))
            cueActions.minimumHeight = dp(48)
            cuePanel.addView(cueActions)
            refreshCueState = {
                val customSound = FocusSoundController.customSoundUri(this, cue) != null
                val enabled = soundSwitch.isChecked && cueSwitch.isChecked
                val currentName = FocusSoundController.customSoundName(this, cue)
                    ?: "الصوت الافتراضي المرفق"
                val source = if (customSound) "صوت مخصص" else "الصوت الافتراضي"
                val state = if (enabled) "مفعّل" else "موقوف"
                fileLabel.text = "$source: $currentName · $state"
                fileLabel.setTextColor(
                    if (enabled) FocusPalette.accentText(dark) else secondaryText
                )
            }
            refreshCueState?.invoke()

            soundDetails.addView(cuePanel)
            if (index < cueOptions.lastIndex) soundDetails.addView(separator())
        }

        soundSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("focus_sounds_enabled", checked).apply()
            if (!checked) {
                FocusSoundController.stopAll()
                soundStatus.text = "تم إيقاف جميع أصوات FocusGate."
                soundStatus.setTextColor(secondaryText)
            } else {
                soundStatus.text = "تم تفعيل الأصوات العامة. تحكم الآن في كل حدث على حدة."
                soundStatus.setTextColor(FocusPalette.success(dark))
            }
        }

        val soundTestButton = Button(this).apply {
            styleButton(this, false)
            text = "تجربة الأصوات المفعّلة"
            setOnClickListener {
                if (soundSwitch.isChecked) {
                    isEnabled = false
                    soundStatus.text = "جارٍ اختبار الأصوات المفعّلة بالتتابع..."
                    FocusSoundController.playSessionSoundDemo(this@SettingsActivity) { success, message ->
                        isEnabled = true
                        soundStatus.text = message
                        soundStatus.setTextColor(
                            if (success) FocusPalette.success(dark) else FocusPalette.danger(dark)
                        )
                    }
                } else {
                    soundStatus.text = "فعّل جميع أصوات FocusGate أولًا."
                    soundStatus.setTextColor(FocusPalette.warning(dark))
                }
            }
        }
        soundDetails.addView(soundTestButton)
        soundCard.addView(soundStatus)
        soundCard.addView(soundDetails)
        content.addView(soundCard)

        content.addView(section("الإشعارات"))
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
            minHeight = dp(48)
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
            textSize = 12f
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

        content.addView(section("الصلاحيات والخصوصية"))
        val permissions = card()
        val accessibilityEnabled = FocusServiceReadiness.isAccessibilityEnabled(this)
        val accessibilityReady = FocusServiceReadiness.isAccessibilityReady(this)
        permissions.addView(settingRow(
            "خدمة حظر التطبيقات",
            when {
                accessibilityReady -> "الإذن ممنوح والخدمة متصلة وجاهزة حاليًا."
                !accessibilityEnabled -> "الخدمة غير مفعّلة. يلزم تشغيلها يدويًا من إعدادات إمكانية الوصول."
                !FocusRuntimeManager.isEnabled(this) -> "الخدمة مفعّلة في Android، لكن خدمات FocusGate متوقفة."
                else -> "الإذن مفعّل، لكن اتصال الخدمة غير مؤكد حاليًا. راجع قيود البطارية."
            },
            if (accessibilityEnabled) "مراجعة الإذن" else "تفعيل الخدمة"
        ) { openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS) })
        permissions.addView(separator())
        val vpnActive = FocusServiceReadiness.isVpnReady(this)
        permissions.addView(settingRow(
            "حظر المواقع",
            if (vpnActive) "اتصال VPN المحلي نشط وجاهز حاليًا."
            else "اتصال VPN المحلي غير نشط. سيعمل عند تفعيل حظر المواقع ومنح موافقة VPN.",
            "إدارة المواقع"
        ) { startActivity(Intent(this, WebsiteBlockerActivity::class.java)) })
        permissions.addView(separator())
        val appOps = getSystemService(APP_OPS_SERVICE) as android.app.AppOpsManager
        val usageAccessGranted = appOps.checkOpNoThrow(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            packageName
        ) == android.app.AppOpsManager.MODE_ALLOWED
        permissions.addView(settingRow(
            "إحصائيات الاستخدام",
            if (usageAccessGranted) "إذن الاستخدام ممنوح. تُستخدم البيانات لحدود التطبيقات التي تختارها."
            else "الإذن غير ممنوح. لن تُعرض أوقات الاستخدام أو تُطبّق حدودها حتى تسمح به من Android.",
            "إدارة الحدود"
        ) { startActivity(Intent(this, UsageLimitsActivity::class.java)) })
        permissions.addView(separator())
        val exactAlarmsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()
        permissions.addView(settingRow(
            "المنبّهات الدقيقة",
            when {
                Build.VERSION.SDK_INT < Build.VERSION_CODES.S ->
                    "لا يحتاج هذا الإصدار إذن المنبّهات الدقيقة لمواعيد الجلسات أو الجداول."
                exactAlarmsGranted ->
                    "الإذن متاح لمواعيد الجداول وتنبيهات مراحل جلسات التركيز."
                else ->
                    "الإذن غير متاح؛ قد تتأخر تنبيهات مراحل الجلسة أثناء نوم الهاتف، وقد تتحول الجداول إلى تذكيرات."
            },
            "إدارة الجداول"
        ) { startActivity(Intent(this, FocusProfilesActivity::class.java)) })
        permissions.addView(separator())
        val notificationPermissionGranted = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        permissions.addView(settingRow(
            "إذن إشعارات Android",
            if (notificationPermissionGranted) "الإذن متاح. تُعرض تذكيرات الجداول وتنبيهات الجلسات وفق إعداداتك."
            else "الإذن غير ممنوح؛ قد لا تظهر تذكيرات الجداول وتنبيهات الجلسات.",
            "إعدادات الإشعارات"
        ) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            openIntent(intent)
        })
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
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, 0)
        })
        content.addView(privacy)

        content.addView(TextView(this).apply {
            text = appVersionLabel()
            textSize = 12f
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(10))
        })
        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        ThemeMode.applySystemBarInsets(page)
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

    private fun openSoundPicker(cue: FocusSoundController.Cue) {
        val requestCode = REQUEST_SOUND_PICKER_BASE + cue.ordinal
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            startActivityForResult(picker, requestCode)
        } catch (_: Exception) {
            Toast.makeText(this, "تعذر فتح منتقي الملفات الصوتية على هذا الجهاز.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Handled for Android document picker compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val cueIndex = requestCode - REQUEST_SOUND_PICKER_BASE
        val cues = listOf(
            FocusSoundController.Cue.START,
            FocusSoundController.Cue.BREAK,
            FocusSoundController.Cue.FOCUS,
            FocusSoundController.Cue.WARNING,
            FocusSoundController.Cue.COMPLETE,
            FocusSoundController.Cue.SCHEDULE_REMINDER
        )
        if (cueIndex !in cues.indices || resultCode != Activity.RESULT_OK) return
        val resultIntent = data ?: return
        val uri = resultIntent.data ?: return
        val cue = cues[cueIndex]

        // Only persist a read grant returned by Android's document picker.
        // Reject unexpected schemes and results without both required grant flags.
        if (!SoundFileSelectionPolicy.isAllowedUri(uri.scheme, uri.authority)) {
            Toast.makeText(this, "مصدر الملف غير صالح. اختر ملفًا من منتقي ملفات Android.", Toast.LENGTH_LONG).show()
            return
        }
        if (!SoundFileSelectionPolicy.hasRequiredGrantFlags(
                resultIntent.flags,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        ) {
            Toast.makeText(this, "لم يمنح منتقي الملفات صلاحية قراءة مستمرة لهذا الملف.", Toast.LENGTH_LONG).show()
            return
        }

        var fileSizeBytes: Long? = null
        val rawDisplayName = try {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        fileSizeBytes = cursor.getLong(sizeIndex)
                    }
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) cursor.getString(nameIndex) else null
                } else null
            }
        } catch (_: Exception) {
            null
        }

        if (!SoundFileSelectionPolicy.isAllowedFileSize(fileSizeBytes)) {
            Toast.makeText(this, "حجم ملف الصوت كبير جدًا. الحد الأقصى 25 ميجابايت.", Toast.LENGTH_LONG).show()
            return
        }
        val mimeType = try { contentResolver.getType(uri) } catch (_: Exception) { null }
        if (!SoundFileSelectionPolicy.isAllowedMimeType(mimeType)) {
            Toast.makeText(this, "الملف المختار ليس ملفًا صوتيًا.", Toast.LENGTH_LONG).show()
            return
        }

        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
            Toast.makeText(
                this,
                "لم يسمح مدير الملفات بحفظ صلاحية الوصول للملف. اختر ملفًا من منتقي ملفات Android.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        // Provider-supplied names are untrusted display data. Remove control
        // characters and cap the length before showing or persisting the label.
        val displayName = SoundFileSelectionPolicy.sanitizeDisplayName(
            rawDisplayName,
            uri.lastPathSegment
        )

        val previousUri = FocusSoundController.customSoundUri(this, cue)
        if (previousUri != null && previousUri != uri.toString()) {
            try {
                contentResolver.releasePersistableUriPermission(
                    Uri.parse(previousUri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
        }

        prefs.edit()
            .putString(FocusSoundController.cueUriPreferenceKey(cue), uri.toString())
            .putString(FocusSoundController.cueNamePreferenceKey(cue), displayName)
            .apply()
        Toast.makeText(this, "تم تعيين «$displayName» لصوت ${cue.label}.", Toast.LENGTH_LONG).show()
        buildScreen()
    }

    private companion object {
        const val REQUEST_SOUND_PICKER_BASE = 7200
    }

    private fun settingRow(title: String, description: String, actionLabel: String, action: () -> Unit) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
            addView(TextView(this@SettingsActivity).apply {
                text = title
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            })
            addView(TextView(this@SettingsActivity).apply {
                text = description
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(3), 0, dp(7))
            })
            addView(Button(this@SettingsActivity).apply {
                styleButton(this, false)
                text = actionLabel
                textSize = 12f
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
        textSize = 13f
        setTypeface(null, Typeface.BOLD)
        setTextColor(FocusPalette.accentText(dark))
        setPadding(0, dp(11), 0, dp(6))
    }

    private fun card() = FocusUiComponents.card(this, dark, cornerRadiusDp = 20, bottomMarginDp = 10, elevationDp = 3)

    private fun styleButton(button: Button, primary: Boolean) {
        FocusUiComponents.styleButton(this, button, dark, primary)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
