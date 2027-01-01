package com.focusgate.app

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.Manifest
import android.app.AlertDialog
import android.os.CountDownTimer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.util.Locale

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private val selectedPackages = linkedSetOf<String>()
    private data class LaunchableApp(val packageName: String, val label: String, val resolveInfo: android.content.pm.ResolveInfo)
    private var allLaunchableApps = listOf<LaunchableApp>()
    private var appListLoaded = false
    private var appListLoadInProgress = false
    private var appListLoadError: String? = null
    private val appIconCache = android.util.LruCache<String, android.graphics.drawable.Drawable>(48)
    private lateinit var appSearch: EditText
    private lateinit var root: LinearLayout
    private lateinit var listContainer: LinearLayout
    private lateinit var countLabel: TextView
    private lateinit var appsCountLabel: TextView
    private lateinit var sessionLabel: TextView
    private lateinit var sessionButton: Button
    private lateinit var modeChoiceButtons: List<Button>
    private lateinit var heroCard: FrameLayout
    private lateinit var heroArt: FocusHeroArtworkView
    private lateinit var heroCaption: TextView
    private lateinit var todaySessionsValue: TextView
    private lateinit var todaySessionDurationValue: TextView
    private lateinit var modeTitle: TextView
    private lateinit var modeDescription: TextView
    private lateinit var sessionCardTitle: TextView
    private lateinit var durationUnitButtons: List<Button>
    private lateinit var pomodoroPanel: LinearLayout
    private lateinit var timerSettingsPanel: LinearLayout
    private lateinit var quickActionsPanel: LinearLayout
    private lateinit var configurationPanel: LinearLayout
    private lateinit var configurationToggleButton: Button
    private var configurationExpanded = false
    private lateinit var commitmentSlotsPanel: LinearLayout
    private lateinit var commitmentSlotButtons: List<Button>
    private lateinit var timerRing: FocusTimerRingView
    private lateinit var timerFrame: FrameLayout
    private lateinit var readySummary: LinearLayout
    private lateinit var readySummaryTitle: TextView
    private lateinit var readySummaryDetails: TextView
    private var selectedDurationUnit = "minutes"
    private lateinit var durationInput: EditText
    private lateinit var pomodoroCheck: CheckBox
    private lateinit var pomoFocusInput: EditText
    private lateinit var pomoBreakInput: EditText
    private lateinit var pomoRoundsInput: EditText
    private lateinit var appsCardView: LinearLayout
    private lateinit var blockOptionsPanel: LinearLayout
    private lateinit var blockAppsSwitch: Switch
    private lateinit var blockSitesSwitch: Switch
    private lateinit var blockNotificationsSwitch: Switch
    private lateinit var blockPomodoroSwitch: Switch
    private lateinit var blockOptionsStatus: TextView
    private lateinit var appListModeSpinner: Spinner
    private lateinit var appListTitle: TextView
    private lateinit var appListDescription: TextView
    private lateinit var saveButton: Button
    private lateinit var blockPermissionLabel: TextView
    private lateinit var blockPermissionButton: Button
    private lateinit var modeInfo: TextView
    private var timer: CountDownTimer? = null
    private var remainingMs = 0L
    private var activeMode = MODE_STUDY
    private var dark = false
    private var loadedSettingsSnapshot: String? = null
    // Prevent listeners fired while the screen is being assembled from reading
    // lateinit views that belong to a previous or not-yet-built view hierarchy.
    private var screenReady = false
    private var phaseBoundaryCheck: Runnable? = null
    private var lastRenderedSessionActive: Boolean? = null

    private val bg get() = FocusPalette.background(dark)
    private val surface get() = FocusPalette.surface(dark)
    private val primaryText get() = FocusPalette.primaryText(dark)
    private val secondaryText get() = FocusPalette.secondaryText(dark)
    private val accent get() = FocusPalette.accent(dark)
    private val line get() = FocusPalette.border(dark)

    override fun onCreate(savedInstanceState: Bundle?) {
        dark = ThemeMode.isDark(this)
        setTheme(ThemeMode.themeResourceId(dark))
        super.onCreate(savedInstanceState)
        ThemeMode.applyWindow(this, dark)
        prefs.edit().putBoolean(KEY_DARK, dark).apply()
        selectedPackages.addAll(prefs.getStringSet(KEY_ALLOWED, emptySet()) ?: emptySet())
        activeMode = prefs.getString(KEY_MODE, MODE_STUDY) ?: MODE_STUDY
        configurationExpanded = activeMode != MODE_STUDY && !SessionClock.isActive(this)
        selectedDurationUnit = prefs.getString(KEY_DURATION_UNIT, "minutes")
            ?.takeIf { it in setOf("seconds", "minutes", "hours") } ?: "minutes"
        loadedSettingsSnapshot = settingsSnapshot()
        buildScreen()
        loadLaunchableApps()
        restoreSession()
        if (isStrictSessionActive() && intent?.getBooleanExtra(EXTRA_REQUEST_STRICT_EXIT, false) != true) {
            openCommitmentHome()
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4108)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::sessionLabel.isInitialized) {
            val savedDark = ThemeMode.isDark(this)
            val savedMode = prefs.getString(KEY_MODE, MODE_STUDY) ?: MODE_STUDY
            val savedAllowed = prefs.getStringSet(KEY_ALLOWED, emptySet()) ?: emptySet()
            selectedDurationUnit = prefs.getString(KEY_DURATION_UNIT, "minutes")
                ?.takeIf { it in setOf("seconds", "minutes", "hours") } ?: "minutes"
            val currentSnapshot = settingsSnapshot()
            val mustRebuild = savedDark != dark || savedMode != activeMode ||
                savedAllowed != selectedPackages || currentSnapshot != loadedSettingsSnapshot
            dark = savedDark
            ThemeMode.applyWindow(this, dark)
            if (savedMode != activeMode) {
                configurationExpanded = savedMode != MODE_STUDY && !SessionClock.isActive(this)
            }
            activeMode = savedMode
            if (mustRebuild) {
                selectedPackages.clear()
                selectedPackages.addAll(savedAllowed)
                buildScreen()
                loadLaunchableApps()
                loadedSettingsSnapshot = currentSnapshot
            }
            restoreSession()
            if (::todaySessionsValue.isInitialized) renderTodaySummary()
            updateBlockPermissionUi()
            showMissedScheduleReminders()
            handleStrictExitIntent()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) {
            setIntent(intent)
            handleStrictExitIntent()
        }
    }

    private fun showMissedScheduleReminders() {
        if (isStrictSessionActive()) return
        val missedNames = FocusScheduleManager.consumeMissedReminderNames(this)
        if (missedNames.isEmpty()) return

        AlertDialog.Builder(this)
            .setTitle("فات موعد تركيز دون إشعار")
            .setMessage(
                "لم يتمكن Android من عرض تذكير الموعد لأن إشعارات FocusGate غير متاحة. " +
                    "المواعيد: " + missedNames.joinToString("، ") +
                    ". راجع إعدادات الإشعارات والملفات المجدولة."
            )
            .setPositiveButton("إدارة الملفات") { _, _ ->
                startActivity(Intent(this, FocusProfilesActivity::class.java))
            }
            .setNegativeButton("حسنًا", null)
            .show()
    }

    private fun handleStrictExitIntent() {
        val current = intent ?: return
        if (!current.getBooleanExtra(EXTRA_REQUEST_STRICT_EXIT, false)) return
        current.removeExtra(EXTRA_REQUEST_STRICT_EXIT)
        if (isStrictSessionActive()) showStrictEndDialog()
    }

    override fun onPause() {
        persistCurrentDraftSettings()
        super.onPause()
    }

    /**
     * Profiles are created from SharedPreferences by FocusProfileStore.
     * Persist valid screen edits before another activity (such as Profiles)
     * reads those values. Never rewrite configuration while a session exists.
     */
    private fun persistCurrentDraftSettings() {
        if (!screenReady || !::pomodoroCheck.isInitialized) return
        if (prefs.getLong(KEY_END_AT, 0L) > 0L) return

        val editor = prefs.edit()
            .putString(KEY_MODE, activeMode)
            .putStringSet(KEY_ALLOWED, selectedPackages.toSet())
            .putString(KEY_APP_LIST_MODE, if (isBlockListMode()) MODE_BLOCK_LIST else MODE_ALLOW_LIST)
            .putString(KEY_DURATION_UNIT, selectedDurationUnit)
            .putBoolean(KEY_BLOCK_APPS_ENABLED, ::blockAppsSwitch.isInitialized && blockAppsSwitch.isChecked)
            .putBoolean(KEY_BLOCK_WEBSITES_ENABLED, ::blockSitesSwitch.isInitialized && blockSitesSwitch.isChecked)
            .putBoolean(KEY_BLOCK_POMODORO_ENABLED, ::blockPomodoroSwitch.isInitialized && blockPomodoroSwitch.isChecked)

        if (pomodoroCheck.isChecked) {
            val focus = pomoFocusInput.text.toString().trim().toIntOrNull()
            val rest = pomoBreakInput.text.toString().trim().toIntOrNull()
            val rounds = pomoRoundsInput.text.toString().trim().toIntOrNull()
            if (focus != null && rest != null && rounds != null &&
                focus in 1..180 && rest in 1..60 && rounds in 1..12 &&
                focus * rounds + rest * (rounds - 1) <= 720
            ) {
                editor.putBoolean(KEY_POMODORO_ENABLED, true)
                    .putInt(KEY_DURATION, focus)
                    .putInt(KEY_DURATION_SECONDS, focus * 60)
                    .putInt(KEY_POMODORO_FOCUS, focus)
                    .putInt(KEY_POMODORO_BREAK, rest)
                    .putInt(KEY_POMODORO_ROUNDS, rounds)
            }
        } else {
            val seconds = currentDurationSeconds()
            if (seconds != null) {
                editor.putInt(KEY_DURATION_SECONDS, seconds)
                    .putInt(KEY_DURATION, (seconds + 59) / 60)
            }
            editor.putBoolean(KEY_POMODORO_ENABLED, false)
        }
        editor.apply()
    }

    override fun onDestroy() {
        timer?.cancel()
        timer = null
        phaseBoundaryCheck?.let { if (::sessionLabel.isInitialized) sessionLabel.removeCallbacks(it) }
        phaseBoundaryCheck = null
        super.onDestroy()
    }

    private fun buildScreen() {
        screenReady = false
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                FocusPalette.backgroundGradient(dark)
            )
        }
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars() or
                        android.view.WindowInsets.Type.displayCutout()
                )
                view.setPadding(dp(20), dp(18) + bars.top, dp(20), dp(14) + bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    dp(20), dp(18) + insets.systemWindowInsetTop,
                    dp(20), dp(14) + insets.systemWindowInsetBottom
                )
            }
            insets
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_focusgate)
            contentDescription = "شعار FocusGate"
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(8) })
        header.addView(TextView(this).apply {
            text = "FocusGate"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val soundToggle = ImageView(this).apply { setPadding(dp(9), dp(9), dp(9), dp(9)) }
        fun refreshSoundIcon() {
            val on = prefs.getBoolean("focus_sounds_enabled", true)
            soundToggle.setImageResource(if (on) R.drawable.ic_sound_on else R.drawable.ic_sound_off)
            soundToggle.setColorFilter(if (on) accent else secondaryText)
            soundToggle.contentDescription = if (on) "إيقاف أصوات التنبيه" else "تشغيل أصوات التنبيه"
        }
        refreshSoundIcon()
        soundToggle.setOnClickListener {
            val now = !prefs.getBoolean("focus_sounds_enabled", true)
            prefs.edit().putBoolean("focus_sounds_enabled", now).apply()
            if (!now) FocusSoundController.stopAll()
            refreshSoundIcon()
        }
        soundToggle.setOnLongClickListener {
            startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
            true
        }
        header.addView(soundToggle, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(6) })
        header.addView(Button(this).apply {
            styleButton(this, false)
            text = "إعدادات"
            textSize = 11f
            setOnClickListener {
                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
            }
        })
        root.addView(header)
        modeTitle = TextView(this).apply {
            textSize = 23f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            letterSpacing = -0.025f
            setPadding(0, dp(8), 0, dp(2))
        }
        root.addView(modeTitle)
        modeDescription = TextView(this).apply {
            textSize = 13f
            setTextColor(secondaryText)
            setPadding(0, dp(1), 0, dp(8))
        }
        root.addView(modeDescription)
        heroArt = FocusHeroArtworkView(this).apply {
            contentDescription = "رسم توضيحي لوضع التركيز"
        }
        heroCaption = TextView(this).apply {
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            maxWidth = dp(190)
        }
        heroCard = FrameLayout(this).apply {
            elevation = 0f
            addView(heroCaption, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply {
                marginStart = dp(20)
            })
            addView(heroArt, FrameLayout.LayoutParams(dp(76), dp(76), Gravity.END or Gravity.CENTER_VERTICAL).apply {
                marginEnd = dp(12)
            })
        }
        root.addView(heroCard, LinearLayout.LayoutParams(-1, dp(92)).apply { bottomMargin = dp(12) })
        updateModeHero()

        val todaySummary = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun dailyMetric(label: String, valueColor: Int): Pair<LinearLayout, TextView> {
            val value = TextView(this).apply {
                textSize = 19f
                setTypeface(null, Typeface.BOLD)
                setTextColor(valueColor)
                gravity = Gravity.CENTER
            }
            val title = TextView(this).apply {
                text = label
                textSize = 11f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
            }
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(7), dp(8), dp(7))
                background = GradientDrawable().apply {
                    setColor(FocusPalette.elevatedSurface(dark))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), line)
                }
                addView(value)
                addView(title)
            } to value
        }
        val (todaySessionsTile, sessionsValue) = dailyMetric("جلسات اليوم", accent)
        val (todayDurationTile, durationValue) = dailyMetric("مدة الجلسات اليوم", FocusPalette.purple(dark))
        todaySessionsValue = sessionsValue
        todaySessionDurationValue = durationValue
        todaySummary.addView(todaySessionsTile, LinearLayout.LayoutParams(0, dp(64), 1f).apply {
            marginEnd = dp(6)
        })
        todaySummary.addView(todayDurationTile, LinearLayout.LayoutParams(0, dp(64), 1f))
        root.addView(todaySummary, LinearLayout.LayoutParams(-1, dp(64)).apply {
            bottomMargin = dp(12)
        })
        renderTodaySummary()

        // The session card is the primary action, following the quick-start pattern
        // used by focus apps. Configuration stays below it instead of dominating
        // the first screen.
        val sessionCard = card()
        sessionCardTitle = TextView(this).apply {
            text = when (activeMode) {
                MODE_STUDY -> "جلسة بومودورو"
                MODE_DETERMINED -> "جلسة الحظر المركبة"
                else -> "جلسة الالتزام"
            }
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
        }
        sessionCard.addView(sessionCardTitle)
        countLabel = TextView(this).apply {
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(FocusPalette.accentText(dark))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(4))
        }
        sessionCard.addView(countLabel)
        readySummary = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(12), dp(8), dp(14))
        }
        readySummaryTitle = TextView(this).apply {
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            gravity = Gravity.CENTER
        }
        readySummaryDetails = TextView(this).apply {
            textSize = 13f
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        }
        readySummary.addView(readySummaryTitle)
        readySummary.addView(readySummaryDetails)
        sessionCard.addView(readySummary, matchHeight(-2))
        timerRing = FocusTimerRingView(this).apply {
            elevation = 0f
        }
        timerFrame = FrameLayout(this).apply {
            addView(timerRing, FrameLayout.LayoutParams(dp(190), dp(190), Gravity.CENTER))
            sessionLabel = TextView(this@MainActivity).apply {
                textSize = 38f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(4), dp(10), dp(4))
                includeFontPadding = false
            }
            addView(sessionLabel, FrameLayout.LayoutParams(dp(150), -2, Gravity.CENTER))
        }
        sessionCard.addView(timerFrame, matchHeight(196))
        sessionButton = Button(this).apply {
            styleButton(this, true)
            textSize = 15f
            setOnClickListener { toggleSession() }
        }
        sessionCard.addView(sessionButton, matchHeight(54))
        root.addView(sessionCard, matchHeight(-2))

        quickActionsPanel = card()
        val quickActions = quickActionsPanel
        quickActions.addView(sectionLabel("اختصاراتك اليومية"))
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun quickAction(label: String, iconRes: Int, action: () -> Unit) = Button(this).apply {
            styleButton(this, false)
            text = label
            textSize = 12f
            gravity = Gravity.CENTER
            val icon = getDrawable(iconRes)?.mutate()?.apply { setTint(accent) }
            setCompoundDrawablesWithIntrinsicBounds(null, icon, null, null)
            compoundDrawablePadding = dp(1)
            setPadding(dp(4), dp(3), dp(4), dp(3))
            setOnClickListener { action() }
        }
        quickRow.addView(quickAction("الملفات", R.drawable.ic_quick_profiles, {
            startActivity(Intent(this@MainActivity, FocusProfilesActivity::class.java))
        }), LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(5) })
        quickRow.addView(quickAction("المواقع", R.drawable.ic_quick_websites, {
            startActivity(Intent(this@MainActivity, WebsiteBlockerActivity::class.java))
        }), LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(5) })
        quickRow.addView(quickAction("الإحصائيات", R.drawable.ic_quick_stats, {
            startActivity(Intent(this@MainActivity, FocusStatsActivity::class.java))
        }), LinearLayout.LayoutParams(0, dp(52), 1f))
        quickActions.addView(quickRow)
        root.addView(quickActions, matchHeight(-2))

        configurationToggleButton = Button(this).apply {
            styleButton(this, false)
            textSize = 13f
            minHeight = dp(48)
            setOnClickListener {
                configurationExpanded = !configurationExpanded
                updateConfigurationVisibility()
            }
        }
        root.addView(configurationToggleButton, matchHeight(48))

        configurationPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(configurationPanel, matchHeight(-2))

        val setup = card()
        setup.addView(sectionLabel("وضع التركيز"))
        val modeValues = listOf(MODE_STUDY, MODE_DETERMINED, MODE_STRICT)
        val modeLabels = listOf("بومودورو", "الحظر", "الالتزام")
        val modeIcons = listOf(R.drawable.ic_nav_study, R.drawable.ic_nav_block, R.drawable.ic_nav_commit)
        modeChoiceButtons = modeLabels.mapIndexed { index, label ->
            Button(this).apply {
                styleButton(this, index == modeIndex(activeMode))
                text = label
                textSize = 12f
                minWidth = 0
                minimumHeight = dp(56)
                setPadding(dp(3), dp(4), dp(3), dp(4))
                setCompoundDrawablesWithIntrinsicBounds(0, modeIcons[index], 0, 0)
                compoundDrawablePadding = dp(2)
                contentDescription = "اختيار وضع " + label.substringAfter(" ")
                setOnClickListener { setActiveMode(modeValues[index]) }
            }
        }
        modeInfo = TextView(this).apply {
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(6), 0, dp(8))
        }
        setup.addView(modeInfo)

        commitmentSlotsPanel = card()
        commitmentSlotsPanel.addView(sectionLabel("التطبيقات الإضافية المسموحة"))
        commitmentSlotsPanel.addView(TextView(this).apply {
            text = "اختر حتى ثلاثة تطبيقات إضافية. اترك أي خانة فارغة، ويمكن تغيير الاختيارات قبل بدء الجلسة فقط."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(2), 0, dp(8))
        })
        commitmentSlotButtons = (0 until CommitmentAppSlots.SLOT_COUNT).map { slot ->
            Button(this).apply {
                styleButton(this, false)
                textSize = 12f
                minWidth = 0
                setOnClickListener { showCommitmentAppPicker(slot) }
                commitmentSlotsPanel.addView(this, matchHeight(48))
            }
        }
        updateCommitmentSlotButtons()

        timerSettingsPanel = card()
        val timerSettings = timerSettingsPanel
        timerSettings.addView(sectionLabel("مدة الجلسة"))
        pomodoroPanel = card()
        pomodoroPanel.addView(TextView(this).apply {
            text = "🍅 تقنية بومودورو"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            setPadding(0, 0, 0, dp(5))
        })
        pomodoroPanel.addView(TextView(this).apply {
            text = "حدد التركيز والراحة وعدد الجولات."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, 0, 0, dp(8))
        })
        pomodoroCheck = CheckBox(this).apply {
            text = "تفعيل مؤقت بومودورو"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            minHeight = dp(48)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            isChecked = activeMode == MODE_STUDY
        }
        pomodoroCheck.visibility = View.GONE
        pomodoroPanel.addView(pomodoroCheck)

        val durationLabel = sectionLabel("مدة الجلسة")
        timerSettings.addView(durationLabel)
        val savedSeconds = prefs.getInt(
            KEY_DURATION_SECONDS,
            prefs.getInt(KEY_DURATION, 25) * 60
        ).coerceIn(1, SessionDuration.MAX_SECONDS)
        val savedAmount = SessionDuration.convertInput(savedSeconds, selectedDurationUnit)
        durationInput = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "اكتب العدد هنا"
            setText(savedAmount.toString())
            textSize = 16f
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), line)
            }
        }
        timerSettings.addView(durationInput, matchHeight(48))
        val durationUnitRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val unitOptions = listOf(
            "ثوانٍ" to "seconds",
            "دقائق" to "minutes",
            "ساعات" to "hours"
        )
        durationUnitButtons = unitOptions.map { (label, unit) ->
            Button(this).apply {
                styleButton(this, selectedDurationUnit == unit)
                text = label
                textSize = 11f
                setOnClickListener {
                    val seconds = currentDurationSeconds()
                    selectedDurationUnit = unit
                    if (seconds != null) {
                        durationInput.setText(SessionDuration.convertInput(seconds, unit))
                    }
                    prefs.edit().putString(KEY_DURATION_UNIT, unit).apply()
                    updateDurationUnitButtons()
                    renderSession()
                }
            }
        }
        durationUnitButtons.forEachIndexed { index, button ->
            durationUnitRow.addView(
                button,
                LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    if (index < durationUnitButtons.lastIndex) marginEnd = dp(6)
                }
            )
        }
        timerSettings.addView(durationUnitRow)
        updateDurationUnitButtons()

        val pomoOptions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        pomoOptions.addView(TextView(this).apply {
            text = "تقسيم جلسة بومودورو"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            setPadding(0, dp(5), 0, dp(7))
        })
        fun pomoField(hintText: String, value: Int): EditText = EditText(this).apply {
            hint = hintText
            setText(value.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), line)
            }
        }
        pomoFocusInput = pomoField("تركيز", prefs.getInt(KEY_POMODORO_FOCUS, 25))
        pomoBreakInput = pomoField("راحة", prefs.getInt(KEY_POMODORO_BREAK, 5))
        pomoRoundsInput = pomoField("جولات", prefs.getInt(KEY_POMODORO_ROUNDS, 4))
        fun pomoColumn(label: String, field: EditText) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 11f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(4))
            })
            addView(field, matchHeight(46))
        }
        val pomoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pomoRow.addView(pomoColumn("تركيز · دقيقة", pomoFocusInput), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        pomoRow.addView(pomoColumn("راحة · دقيقة", pomoBreakInput), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        pomoRow.addView(pomoColumn("عدد الجولات", pomoRoundsInput), LinearLayout.LayoutParams(0, -2, 1f))
        pomoOptions.addView(pomoRow)

        val pomoSummary = TextView(this).apply {
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(7), 0, dp(2))
        }
        pomoOptions.addView(pomoSummary)

        pomoOptions.addView(TextView(this).apply {
            text = "اختيارات سريعة"
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(8), 0, dp(4))
        })
        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun presetButton(label: String, focus: Int, rest: Int) = Button(this).apply {
            styleButton(this, false)
            text = label
            textSize = 11f
            setOnClickListener {
                pomoFocusInput.setText(focus.toString())
                pomoBreakInput.setText(rest.toString())
                pomodoroCheck.isChecked = true
            }
        }
        presetRow.addView(presetButton("25 / 5", 25, 5), LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(5) })
        presetRow.addView(presetButton("50 / 10", 50, 10), LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(5) })
        presetRow.addView(presetButton("90 / 15", 90, 15), LinearLayout.LayoutParams(0, dp(48), 1f))
        pomoOptions.addView(presetRow)
        pomodoroPanel.addView(pomoOptions)

        val updatePomodoroSummary = {
            val focus = pomoFocusInput.text.toString().toIntOrNull()
            val rest = pomoBreakInput.text.toString().toIntOrNull()
            val rounds = pomoRoundsInput.text.toString().toIntOrNull()
            pomoSummary.text = if (focus != null && rest != null && rounds != null &&
                focus in 1..180 && rest in 1..60 && rounds in 1..12
            ) {
                val total = focus * rounds + rest * (rounds - 1)
                "الإجمالي المخطط: $total دقيقة، منها $focus دقيقة تركيز في كل جولة."
            } else {
                "راجع قيم التركيز والراحة وعدد الجولات."
            }
        }
        fun watchInput(field: EditText) {
            field.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updatePomodoroSummary()
                    if (screenReady && prefs.getLong(KEY_END_AT, 0L) <= 0L) {
                        renderSession()
                    }
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        watchInput(pomoFocusInput)
        watchInput(pomoBreakInput)
        watchInput(pomoRoundsInput)
        durationInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (screenReady && prefs.getLong(KEY_END_AT, 0L) <= 0L) renderSession()
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        val updatePomodoroFields = {
            val enabled = pomodoroCheck.isChecked
            durationLabel.visibility = if (enabled) View.GONE else View.VISIBLE
            durationInput.visibility = if (enabled) View.GONE else View.VISIBLE
            pomoOptions.visibility = if (enabled) View.VISIBLE else View.GONE
            durationUnitRow.visibility = if (enabled) View.GONE else View.VISIBLE
            durationInput.isEnabled = !enabled && prefs.getLong(KEY_END_AT, 0L) <= 0L
            pomoFocusInput.isEnabled = enabled && prefs.getLong(KEY_END_AT, 0L) <= 0L
            pomoBreakInput.isEnabled = enabled && prefs.getLong(KEY_END_AT, 0L) <= 0L
            pomoRoundsInput.isEnabled = enabled && prefs.getLong(KEY_END_AT, 0L) <= 0L
            updatePomodoroSummary()
            if (screenReady && prefs.getLong(KEY_END_AT, 0L) <= 0L) renderSession()
        }
        pomodoroCheck.setOnCheckedChangeListener { _, _ -> updatePomodoroFields() }
        updatePomodoroFields()

        // Blocking mode is a configurable bundle. Pomodoro can run on top of
        // the same restriction session rather than replacing the blocking mode.
        blockOptionsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val blockSummaryCard = card()
        blockSummaryCard.addView(sectionLabel("ملخص الحظر"))
        blockSummaryCard.addView(TextView(this).apply {
            text = "اختر قيود الجلسة، وأضف بومودورو عند الحاجة."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(3), 0, dp(9))
        })
        val blockAppsCard = card().apply { addView(sectionLabel("التطبيقات")) }
        val blockSitesCard = card().apply { addView(sectionLabel("المواقع")) }
        val blockNotificationsCard = card().apply { addView(sectionLabel("الإشعارات")) }
        val blockPomodoroCard = card().apply { addView(sectionLabel("بومودورو الاختياري")) }

        fun addBlockSwitch(target: LinearLayout, control: Switch, description: String) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(5), 0, dp(5))
            }
            row.addView(control)
            row.addView(TextView(this).apply {
                text = description
                textSize = 11f
                setTextColor(secondaryText)
                setPadding(0, 0, 0, dp(2))
            })
            target.addView(row)
        }

        blockAppsSwitch = Switch(this).apply {
            text = "حظر التطبيقات"
            textSize = 13f
            setTextColor(primaryText)
            minHeight = dp(48)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            isChecked = prefs.getBoolean(KEY_BLOCK_APPS_ENABLED, true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(KEY_BLOCK_APPS_ENABLED, checked).apply()
                if (!checked && ::blockNotificationsSwitch.isInitialized && blockNotificationsSwitch.isChecked) {
                    blockNotificationsSwitch.isChecked = false
                }
                updateModeInfo()
                updateBlockOptionsStatus()
                if (checked && !appListLoaded) loadLaunchableApps()
            }
        }
        addBlockSwitch(
            blockAppsCard,
            blockAppsSwitch,
            "تحتاج خدمة إمكانية الوصول. اختر التطبيقات في قسم القائمة أدناه."
        )

        blockSitesSwitch = Switch(this).apply {
            text = "استخدام قائمة المواقع"
            textSize = 13f
            setTextColor(primaryText)
            minHeight = dp(48)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            isChecked = prefs.getBoolean(KEY_BLOCK_WEBSITES_ENABLED, false)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(KEY_BLOCK_WEBSITES_ENABLED, checked).apply()
                updateBlockOptionsStatus()
            }
        }
        addBlockSwitch(
            blockSitesCard,
            blockSitesSwitch,
            "يستخدم قائمة النطاقات عبر VPN. الحظر لا يشمل مسارات صفحات الويب."
        )

        blockNotificationsSwitch = Switch(this).apply {
            text = "تأجيل إشعارات التطبيقات المحظورة"
            textSize = 13f
            setTextColor(primaryText)
            minHeight = dp(48)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            isChecked = prefs.getBoolean(KEY_FILTER_NOTIFICATIONS, false) &&
                blockAppsSwitch.isChecked
            setOnCheckedChangeListener { _, checked ->
                if (checked && !blockAppsSwitch.isChecked) {
                    blockNotificationsSwitch.isChecked = false
                    Toast.makeText(
                        this@MainActivity,
                        "فعّل حظر التطبيقات أولاً؛ تأجيل الإشعارات يتبع التطبيقات المحظورة في الجلسة.",
                        Toast.LENGTH_LONG
                    ).show()
                } else if (checked && !FocusServiceReadiness.isNotificationListenerReady(this@MainActivity)) {
                    blockNotificationsSwitch.isChecked = false
                    if (!FocusServiceReadiness.isNotificationListenerSupported(this@MainActivity)) {
                        Toast.makeText(
                            this@MainActivity,
                            "Android لا يدعم تأجيل الإشعارات على الأجهزة المصنفة منخفضة الذاكرة في هذا الإصدار.",
                            Toast.LENGTH_LONG
                        ).show()
                    } else if (!hasNotificationListenerAccess()) {
                        Toast.makeText(
                            this@MainActivity,
                            "امنح إذن الوصول إلى الإشعارات أولاً، ثم فعّل الخيار.",
                            Toast.LENGTH_LONG
                        ).show()
                        try {
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        } catch (_: Exception) {
                            Toast.makeText(this@MainActivity, "تعذر فتح إعدادات الإشعارات.", Toast.LENGTH_LONG).show()
                        }
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "الإذن ممنوح، لكن خدمة تأجيل الإشعارات غير متصلة بعد. أعد المحاولة بعد اتصالها.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } else {
                    prefs.edit().putBoolean(KEY_FILTER_NOTIFICATIONS, checked).apply()
                    updateBlockOptionsStatus()
                }
            }
        }
        addBlockSwitch(
            blockNotificationsCard,
            blockNotificationsSwitch,
            "يؤجل إشعارات التطبيقات المحظورة حتى نهاية الجلسة."
        )

        blockPomodoroSwitch = Switch(this).apply {
            text = "تشغيل بومودورو داخل جلسة الحظر"
            textSize = 13f
            setTextColor(primaryText)
            minHeight = dp(48)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            isChecked = prefs.getBoolean(KEY_BLOCK_POMODORO_ENABLED, false)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(KEY_BLOCK_POMODORO_ENABLED, checked).apply()
                if (activeMode == MODE_DETERMINED) pomodoroCheck.isChecked = checked
                updateModeInfo()
                updateBlockOptionsStatus()
            }
        }
        addBlockSwitch(
            blockPomodoroCard,
            blockPomodoroSwitch,
            "تتبدل فترات التركيز والراحة، وتظل قيود الحظر مستمرة أثناء الراحة."
        )

        blockOptionsStatus = TextView(this).apply {
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(8), 0, dp(5))
        }
        blockSummaryCard.addView(blockOptionsStatus)

        val blockToolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun blockToolButton(title: String, action: () -> Unit) = Button(this).apply {
            styleButton(this, false)
            text = title
            textSize = 11f
            minWidth = 0
            setOnClickListener { action() }
        }
        blockToolsRow.addView(blockToolButton("إدارة المواقع") {
            startActivity(Intent(this@MainActivity, WebsiteBlockerActivity::class.java))
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
        blockToolsRow.addView(blockToolButton("حدود الاستخدام") {
            startActivity(Intent(this@MainActivity, UsageLimitsActivity::class.java))
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        blockSitesCard.addView(blockToolsRow)
        blockOptionsPanel.addView(blockSummaryCard)
        blockOptionsPanel.addView(blockAppsCard)
        blockOptionsPanel.addView(blockSitesCard)
        blockOptionsPanel.addView(blockNotificationsCard)
        blockOptionsPanel.addView(blockPomodoroCard)

        pomodoroCheck.isChecked = activeMode == MODE_STUDY ||
            (activeMode == MODE_DETERMINED && blockPomodoroSwitch.isChecked)
        updatePomodoroFields()
        updateModeInfo()
        updateBlockOptionsStatus()

        configurationPanel.addView(setup, matchHeight(-2))
        configurationPanel.addView(commitmentSlotsPanel, matchHeight(-2))
        configurationPanel.addView(blockOptionsPanel, matchHeight(-2))
        configurationPanel.addView(pomodoroPanel, matchHeight(-2))
        configurationPanel.addView(timerSettings, matchHeight(-2))

        appsCardView = card()
        val appHeader = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        appListTitle = sectionLabel("قائمة التطبيقات")
        appHeader.addView(appListTitle, LinearLayout.LayoutParams(0,-2,1f))
        saveButton = Button(this).apply {
            styleButton(this, false)
            text = "حفظ"
            textSize = 12f
            setOnClickListener { saveSelection() }
        }
        appHeader.addView(saveButton)
        appsCardView.addView(appHeader)

        appsCardView.addView(sectionLabel("طريقة تحديد التطبيقات"))
        appListModeSpinner = Spinner(this).apply {
            adapter = themedAdapter(listOf("السماح بالتطبيقات المحددة فقط", "حظر التطبيقات المحددة فقط"))
            setSelection(if (prefs.getString(KEY_APP_LIST_MODE, MODE_ALLOW_LIST) == MODE_BLOCK_LIST) 1 else 0)
        }
        appsCardView.addView(appListModeSpinner, matchHeight(48))
        appListDescription = TextView(this).apply {
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, dp(8))
        }
        appsCardView.addView(appListDescription)

        blockPermissionLabel = TextView(this).apply {
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(8), 0, dp(3))
        }
        appsCardView.addView(blockPermissionLabel)
        blockPermissionButton = Button(this).apply {
            styleButton(this, false)
            textSize = 12f
            setOnClickListener {
                if (!FocusRuntimeManager.isEnabled(this@MainActivity)) {
                    startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
                } else {
                    showAccessibilitySetupDialog()
                }
            }
        }
        appsCardView.addView(blockPermissionButton, matchHeight(48))
        appsCountLabel = TextView(this).apply {
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(8), 0, dp(8))
        }
        appsCardView.addView(appsCountLabel)
        appSearch = EditText(this).apply {
            hint = "ابحث عن تطبيق..."
            textSize = 13f
            isSingleLine = true
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            background = GradientDrawable().apply { setColor(bg); cornerRadius = dp(12).toFloat(); setStroke(dp(1), line) }
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderAppList(s?.toString().orEmpty()) }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        appsCardView.addView(appSearch, matchHeight(48))
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listContainer)
        scroll.isNestedScrollingEnabled = false
        appsCardView.addView(scroll, LinearLayout.LayoutParams(-1, dp(260)))

        // Attach the listener only after the Spinner, description, search field,
        // and list container exist. Selection callbacks can run immediately.
        appListModeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (prefs.getLong(KEY_END_AT, 0L) <= 0L) {
                    val selectedMode = if (position == 1) MODE_BLOCK_LIST else MODE_ALLOW_LIST
                    prefs.edit().putString(KEY_APP_LIST_MODE, selectedMode).apply()
                    updateAppListModeInfo()
                    renderAppList(appSearch.text.toString())
                }
            }
        }
        updateAppListModeInfo()

        configurationPanel.addView(appsCardView, matchHeight(-2))
        configurationPanel.addView(TextView(this).apply {
            text = "تُطلب أذونات Android عند تفعيل كل ميزة."
            textSize = 12f
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(12))
        })
        updateConfigurationVisibility()
        val pageScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                FocusPalette.backgroundGradient(dark)
            )
        }
        pageScroll.addView(root, ViewGroup.LayoutParams(-1, -2))

        // Keep the three focus modes reachable without scrolling, while the
        // content above remains independently scrollable on smaller screens.
        val modeNavigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(5), dp(6), dp(5))
            background = GradientDrawable().apply {
                setColor(FocusPalette.elevatedSurface(dark))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), line)
            }
            elevation = dp(5).toFloat()
        }
        modeChoiceButtons.forEachIndexed { index, button ->
            modeNavigation.addView(
                button,
                LinearLayout.LayoutParams(0, dp(56), 1f).apply {
                    if (index < modeChoiceButtons.lastIndex) marginEnd = dp(5)
                }
            )
        }

        val screenShell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                FocusPalette.backgroundGradient(dark)
            )
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        screenShell.setOnApplyWindowInsetsListener { view, insets ->
            val bottomInset = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            view.setPadding(dp(12), dp(8), dp(12), dp(8) + bottomInset)
            insets
        }
        screenShell.addView(pageScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        screenShell.addView(modeNavigation, LinearLayout.LayoutParams(-1, dp(68)))
        setContentView(screenShell)
        screenReady = true
        updateModeInfo()
        renderSession()
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply {
            setColor(surface)
            cornerRadius = dp(20).toFloat()
            setStroke(dp(1), line)
        }
        elevation = dp(1).toFloat()
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.bottomMargin = dp(14)
        layoutParams = lp
    }

    private fun sectionLabel(value: String) = TextView(this).apply {
        text = value
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setTextColor(primaryText)
        setPadding(0, dp(2), 0, dp(3))
    }

    private fun themedAdapter(items: List<String>) = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items).also {
        it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
    }

    
    private fun styleButton(button: Button, primary: Boolean) {
        button.apply {
            isAllCaps = false
            setTextColor(
                if (primary) FocusPalette.primaryButtonText(dark)
                else FocusPalette.accentText(dark)
            )
            background = GradientDrawable().apply {
                setColor(
                    if (primary) FocusPalette.primaryButton(dark)
                    else FocusPalette.elevatedSurface(dark)
                )
                cornerRadius = dp(if (primary) 18 else 15).toFloat()
                setStroke(dp(1), if (primary) FocusPalette.primaryButton(dark) else line)
            }
            stateListAnimator = null
            elevation = if (primary) dp(2).toFloat() else 0f
            minimumHeight = dp(if (primary) 54 else 48)
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
    }

    private fun matchHeight(height: Int) = LinearLayout.LayoutParams(-1, if (height == -2) -2 else dp(height))

    private fun updateBlockOptionsStatus() {
        if (!::blockOptionsStatus.isInitialized) return
        val domains = prefs.getStringSet(KEY_BLOCKED_DOMAINS, emptySet())?.size ?: 0
        val vpnActive = FocusServiceReadiness.isVpnReady(this)
        val runtimeEnabled = FocusRuntimeManager.isEnabled(this)
        val accessibilityEnabled = isAccessibilityBlockingEnabled()
        val accessibilityReady = FocusServiceReadiness.isAccessibilityReady(this)
        val pieces = mutableListOf<String>()
        pieces.add(
            when {
                !blockAppsSwitch.isChecked -> "التطبيقات: متوقفة · ${selectedPackages.size} محددة"
                !runtimeEnabled -> "التطبيقات: خدمات FocusGate متوقفة · ${selectedPackages.size} محددة"
                !accessibilityEnabled -> "التطبيقات: إذن إمكانية الوصول غير ممنوح · ${selectedPackages.size} محددة"
                !accessibilityReady -> "التطبيقات: الخدمة غير متصلة · ${selectedPackages.size} محددة"
                else -> "التطبيقات: جاهزة · ${selectedPackages.size} محددة"
            }
        )
        pieces.add(
            when {
                !blockSitesSwitch.isChecked && vpnActive -> "المواقع: $domains نطاقًا · خدمة مستقلة نشطة خارج إعداد هذه الجلسة"
                !blockSitesSwitch.isChecked -> "المواقع: $domains نطاقًا · غير مطلوبة لهذه الجلسة"
                domains == 0 -> "المواقع: لا توجد نطاقات محفوظة"
                !vpnActive -> "المواقع: $domains نطاقًا · نفق VPN غير جاهز"
                else -> "المواقع: $domains نطاقًا · VPN جاهز"
            }
        )
        val notificationFilterRequested =
            prefs.getBoolean(KEY_FILTER_NOTIFICATIONS, false) && blockAppsSwitch.isChecked
        val notificationFilterReady = FocusServiceReadiness.isNotificationListenerReady(this)
        pieces.add(
            when {
                !notificationFilterRequested -> "الإشعارات: متوقفة"
                !FocusServiceReadiness.isNotificationListenerSupported(this) ->
                    "الإشعارات: غير مدعومة على جهاز منخفض الذاكرة"
                notificationFilterReady -> "الإشعارات: جاهزة"
                !hasNotificationListenerAccess() -> "الإشعارات: إذن الوصول غير متاح"
                else -> "الإشعارات: الخدمة غير متصلة"
            }
        )
        pieces.add(if (blockPomodoroSwitch.isChecked) "بومودورو: مفعّل" else "بومودورو: متوقف")
        blockOptionsStatus.text = pieces.joinToString("\n")
        val sitesNeedSetup = blockSitesSwitch.isChecked && (domains == 0 || !vpnActive)
        val notificationsNeedSetup = notificationFilterRequested && !notificationFilterReady
        val appsNeedSetup = blockAppsSwitch.isChecked && (!runtimeEnabled || !accessibilityEnabled || !accessibilityReady)
        blockOptionsStatus.setTextColor(
            if (sitesNeedSetup || notificationsNeedSetup || appsNeedSetup) FocusPalette.warning(dark) else secondaryText
        )
        val editable = prefs.getLong(KEY_END_AT, 0L) <= 0L
        blockAppsSwitch.isEnabled = editable
        blockSitesSwitch.isEnabled = editable
        blockNotificationsSwitch.isEnabled = editable
        blockPomodoroSwitch.isEnabled = editable
    }

    private fun hasNotificationListenerAccess(): Boolean =
        FocusServiceReadiness.isNotificationListenerAccessGranted(this)

    private fun updateModeHero() {
        if (!::heroCard.isInitialized) return
        val caption: String
        val title: String
        val description: String
        val backgroundColor: Int
        val textColor: Int
        when (activeMode) {
            MODE_DETERMINED -> {
                caption = "حظر المشتتات · تطبيقات ومواقع"
                title = "مركز الحظر"
                description = "اختر القيود التي تريد تشغيلها."
                backgroundColor = FocusPalette.blockingModeSurface(dark)
                textColor = FocusPalette.blockingMode(dark)
            }
            MODE_STRICT -> {
                caption = "الالتزام · أساسياتك طوال المدة"
                title = "وضع الالتزام"
                description = "التطبيقات الأساسية متاحة حتى ينتهي المؤقت."
                backgroundColor = FocusPalette.commitmentModeSurface(dark)
                textColor = FocusPalette.commitmentMode(dark)
            }
            else -> {
                caption = "بومودورو · تركيز وراحة بجولات"
                title = "وضع بومودورو"
                description = "تركيز وراحة بجولات تلقائية."
                backgroundColor = FocusPalette.accentSurface(dark)
                textColor = FocusPalette.accentText(dark)
            }
        }
        modeTitle.text = title
        modeDescription.text = description
        if (::sessionCardTitle.isInitialized) {
            sessionCardTitle.text = when (activeMode) {
                MODE_DETERMINED -> "جلسة الحظر المركبة"
                MODE_STRICT -> "جلسة الالتزام"
                else -> "جلسة بومودورو"
            }
        }
        heroArt.mode = activeMode
        heroArt.contentDescription = when (activeMode) {
            MODE_DETERMINED -> "رسم توضيحي لدرع يرمز إلى الحظر"
            MODE_STRICT -> "رسم توضيحي لقفل يرمز إلى وضع الالتزام"
            else -> "رسم توضيحي لمؤقت يرمز إلى بومودورو"
        }
        heroCaption.text = caption
        heroCaption.setTextColor(textColor)
        heroCard.background = GradientDrawable().apply {
            setColor(backgroundColor)
            cornerRadius = dp(20).toFloat()
            setStroke(dp(1), line)
        }
    }

    private fun updateConfigurationVisibility() {
        if (!::configurationPanel.isInitialized || !::configurationToggleButton.isInitialized) return
        configurationPanel.visibility = if (configurationExpanded) View.VISIBLE else View.GONE
        configurationToggleButton.text = if (configurationExpanded) {
            "إخفاء إعدادات الوضع والتطبيقات"
        } else {
            "إعدادات الوضع والتطبيقات"
        }
        configurationToggleButton.contentDescription = configurationToggleButton.text
    }

    private fun renderTodaySummary() {
        val stats = FocusStatsManager.read(this)
        todaySessionsValue.text = stats.todaySessions.toString()
        todaySessionDurationValue.text = formatSessionDuration(stats.todayElapsedSeconds)
    }

    private fun formatSessionDuration(seconds: Long): String {
        val totalMinutes = seconds.coerceAtLeast(0L) / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0) "${hours} س ${minutes} د" else "$minutes دقيقة"
    }

    private fun updateModeInfo() {
        modeInfo.text = when(activeMode) {
            MODE_DETERMINED -> "الحظر: اختر التطبيقات أو المواقع أو الإشعارات، وأضف بومودورو عند الحاجة."
            MODE_STRICT -> "الالتزام: الهاتف والرسائل وواتساب، مع ما يصل إلى ثلاثة تطبيقات تختارها."
            else -> "بومودورو: فترات تركيز وراحة تلقائية، دون حظر التطبيقات."
        }
        if (::commitmentSlotsPanel.isInitialized) {
            commitmentSlotsPanel.visibility = if (activeMode == MODE_STRICT) View.VISIBLE else View.GONE
            updateCommitmentSlotButtons()
        }
        val pomodoroForMode = activeMode == MODE_STUDY ||
            (activeMode == MODE_DETERMINED && ::blockPomodoroSwitch.isInitialized && blockPomodoroSwitch.isChecked)
        if (::appsCardView.isInitialized) {
            appsCardView.visibility = if (
                activeMode == MODE_DETERMINED &&
                (!::blockAppsSwitch.isInitialized || blockAppsSwitch.isChecked)
            ) View.VISIBLE else View.GONE
        }
        if (::blockOptionsPanel.isInitialized) {
            blockOptionsPanel.visibility = if (activeMode == MODE_DETERMINED) View.VISIBLE else View.GONE
        }
        if (::pomodoroPanel.isInitialized) {
            pomodoroPanel.visibility = if (pomodoroForMode) View.VISIBLE else View.GONE
        }
        if (::timerSettingsPanel.isInitialized) {
            timerSettingsPanel.visibility = when {
                activeMode == MODE_STRICT -> View.VISIBLE
                activeMode == MODE_DETERMINED && !pomodoroForMode -> View.VISIBLE
                else -> View.GONE
            }
        }
        if (::quickActionsPanel.isInitialized) quickActionsPanel.visibility = View.VISIBLE
        if (::pomodoroCheck.isInitialized && pomodoroCheck.isChecked != pomodoroForMode) {
            pomodoroCheck.isChecked = pomodoroForMode
        }
        if (::blockOptionsStatus.isInitialized) updateBlockOptionsStatus()
        if (::timerRing.isInitialized) timerRing.isRestPhase = false
    }

    @Suppress("DEPRECATION")
    private fun loadLaunchableApps() {
        // The app list is only needed for the ordinary blocking mode. Avoid
        // querying packages and loading dozens of labels/icons on cold startup
        // when the default study/commitment surfaces do not display that list.
        if (activeMode != MODE_DETERMINED && activeMode != MODE_STRICT) return
        if (activeMode == MODE_DETERMINED && ::blockAppsSwitch.isInitialized && !blockAppsSwitch.isChecked) return
        if (!::listContainer.isInitialized) return
        if (appListLoaded) {
            if (activeMode == MODE_DETERMINED) {
                renderAppList(if (::appSearch.isInitialized) appSearch.text.toString() else "")
            }
            updateCommitmentSlotButtons()
            return
        }
        if (appListLoadInProgress) return

        appListLoadInProgress = true
        appListLoadError = null
        updateCommitmentSlotButtons()
        listContainer.removeAllViews()
        listContainer.addView(TextView(this).apply {
            text = "جارٍ تجهيز قائمة التطبيقات..."
            textSize = 12f
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(18), dp(12), dp(18))
        })

        Thread({
            val loaded = try {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                    .filter { it.activityInfo.packageName != packageName }
                    .distinctBy { it.activityInfo.packageName }
                    .map { info ->
                        LaunchableApp(
                            info.activityInfo.packageName,
                            info.loadLabel(packageManager).toString(),
                            info
                        )
                    }
                    .sortedBy { it.label.lowercase(Locale.getDefault()) }
            } catch (error: Exception) {
                android.util.Log.e("FocusGate", "تعذر تجهيز قائمة التطبيقات", error)
                null
            }

            runOnUiThread {
                appListLoadInProgress = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (loaded == null) {
                    appListLoadError = "تعذر تحميل التطبيقات."
                    if (activeMode == MODE_DETERMINED) renderAppList(
                        if (::appSearch.isInitialized) appSearch.text.toString() else ""
                    )
                    updateCommitmentSlotButtons()
                    return@runOnUiThread
                }
                allLaunchableApps = loaded
                appListLoaded = true
                if (activeMode == MODE_DETERMINED) {
                    renderAppList(if (::appSearch.isInitialized) appSearch.text.toString() else "")
                }
                updateCommitmentSlotButtons()
            }
        }, "FocusGate-AppList").start()
    }

    private fun renderAppList(query: String) {
        if (!::listContainer.isInitialized) return
        listContainer.removeAllViews()
        val loadError = appListLoadError
        if (loadError != null) {
            val errorState = TextView(this).apply {
                text = loadError
                textSize = 13f
                setTextColor(FocusPalette.warning(dark))
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(12), dp(12), dp(8))
            }
            listContainer.addView(errorState, matchHeight(-2))
            listContainer.addView(Button(this).apply {
                styleButton(this, false)
                text = "إعادة المحاولة"
                setOnClickListener {
                    appListLoadError = null
                    loadLaunchableApps()
                }
            }, matchHeight(48))
            return
        }
        val apps = allLaunchableApps.filter { it.label.contains(query.trim(), ignoreCase = true) }
        if (apps.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = when {
                    allLaunchableApps.isEmpty() -> "لا توجد تطبيقات قابلة للاختيار."
                    query.isNotBlank() -> "لا توجد تطبيقات تطابق البحث."
                    else -> "لا توجد تطبيقات متاحة."
                }
                textSize = 13f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(20), dp(12), dp(20))
            })
            updateCount()
            return
        }
        val essentialPackages = EssentialAppPackages.resolve(this)
        for (info in apps) {
            val pkg = info.packageName
            val icon = appIconCache.get(pkg) ?: try {
                info.resolveInfo.loadIcon(packageManager).also { appIconCache.put(pkg, it) }
            } catch (error: Exception) {
                android.util.Log.w("FocusGate", "تعذر تحميل أيقونة $pkg", error)
                packageManager.defaultActivityIcon
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52)
                setPadding(dp(6), dp(4), dp(6), dp(4))
            }
            val isSelected = selectedPackages.contains(pkg)
            row.background = GradientDrawable().apply {
                setColor(if (isSelected) FocusPalette.accentSurface(dark) else surface)
                cornerRadius = dp(12).toFloat()
            }
            row.addView(ImageView(this).apply {
                setImageDrawable(icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = null
            }, LinearLayout.LayoutParams(dp(40), dp(40)))
            val essential = FocusBlockPolicy.isEssentialPackage(pkg, packageName, essentialPackages)
            val label = TextView(this).apply {
                text = if (essential) info.label + " · أساسي مستثنى" else info.label
                textSize = 14f
                setTextColor(if (essential) secondaryText else primaryText)
                setPadding(dp(10), 0, dp(4), 0)
            }
            row.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
            val check = CheckBox(this).apply {
                isChecked = isSelected
                minHeight = dp(48)
                contentDescription = if (essential) {
                    "تطبيق أساسي مستثنى: ${info.label}"
                } else if (isBlockListMode()) {
                    "حظر تطبيق ${info.label}"
                } else {
                    "السماح بتطبيق ${info.label}"
                }
                isEnabled = canEditSelection() && !essential
                buttonTintList = android.content.res.ColorStateList.valueOf(accent)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedPackages.add(pkg) else selectedPackages.remove(pkg)
                    row.background = GradientDrawable().apply {
                        setColor(if (checked) FocusPalette.accentSurface(dark) else surface)
                        cornerRadius = dp(12).toFloat()
                    }
                    if (canEditSelection()) prefs.edit().putStringSet(KEY_ALLOWED, selectedPackages.toSet()).apply()
                    updateCount()
                    updateBlockOptionsStatus()
                }
            }
            row.addView(check)
            row.setOnClickListener {
                if (canEditSelection() && !essential) check.isChecked = !check.isChecked
            }
            listContainer.addView(row)
            listContainer.addView(View(this).apply { setBackgroundColor(line) }, LinearLayout.LayoutParams(-1, dp(1)))
        }
        updateCount()
    }


    private fun updateCommitmentSlotButtons() {
        if (!::commitmentSlotButtons.isInitialized) return
        val sessionActive = SessionClock.isActive(this)
        commitmentSlotButtons.forEachIndexed { slot, button ->
            val selectedPackage = prefs.getString(CommitmentAppSlots.key(slot), null).orEmpty()
            val label = when {
                appListLoadError != null -> "تعذر التحميل · اضغط لإعادة المحاولة"
                !appListLoaded && appListLoadInProgress -> "جارٍ تجهيز قائمة التطبيقات"
                !appListLoaded -> "تعذر تحميل قائمة التطبيقات"
                selectedPackage.isBlank() -> "فارغة"
                else -> allLaunchableApps.firstOrNull { it.packageName == selectedPackage }?.label
                    ?: "التطبيق غير مثبت"
            }
            button.text = "الخانة ${slot + 1}: $label"
            button.isEnabled = !sessionActive && (appListLoaded || appListLoadError != null)
        }
    }

    private fun showCommitmentAppPicker(slot: Int) {
        if (slot !in 0 until CommitmentAppSlots.SLOT_COUNT) return
        if (SessionClock.isActive(this)) {
            Toast.makeText(this, "لا يمكن تغيير التطبيقات أثناء جلسة الالتزام.", Toast.LENGTH_SHORT).show()
            return
        }
        if (appListLoadError != null) {
            loadLaunchableApps()
            return
        }
        if (!appListLoaded) {
            loadLaunchableApps()
            Toast.makeText(this, "قائمة التطبيقات قيد التجهيز؛ حاول مرة أخرى بعد لحظات.", Toast.LENGTH_SHORT).show()
            return
        }

        val currentPackage = prefs.getString(CommitmentAppSlots.key(slot), null)
        val alreadyAllowed = CommitmentAllowedPackages.resolve(this) - setOfNotNull(currentPackage)
        val choices = allLaunchableApps.filter { it.packageName !in alreadyAllowed }
        if (choices.isEmpty()) {
            Toast.makeText(this, "لا توجد تطبيقات إضافية متاحة للاختيار.", Toast.LENGTH_LONG).show()
            return
        }

        val currentLabel = currentPackage?.let { selected ->
            allLaunchableApps.firstOrNull { it.packageName == selected }?.label ?: "التطبيق غير مثبت"
        }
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
            background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), line)
            }
        }
        pickerContent.addView(search, LinearLayout.LayoutParams(-1, dp(48)))
        val selectionSummary = TextView(this).apply {
            text = currentLabel?.let { "الخانة ${slot + 1} · $it" } ?: "الخانة ${slot + 1} · لم يُحدّد تطبيق"
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(8), 0, dp(8))
        }
        pickerContent.addView(selectionSummary)
        val choicesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val choicesScroll = ScrollView(this).apply {
            isFillViewport = false
            isNestedScrollingEnabled = true
            isVerticalScrollBarEnabled = false
            addView(choicesContainer)
        }
        val availableHeightDp = (resources.displayMetrics.heightPixels / resources.displayMetrics.density).toInt()
        pickerContent.addView(
            choicesScroll,
            LinearLayout.LayoutParams(-1, dp((availableHeightDp - 260).coerceIn(180, 420)))
        )

        lateinit var dialog: AlertDialog
        fun renderChoices(query: String) {
            choicesContainer.removeAllViews()
            val visible = choices.filter { it.label.contains(query.trim(), ignoreCase = true) }
            if (visible.isEmpty()) {
                choicesContainer.addView(TextView(this).apply {
                    text = if (query.isBlank()) "لا توجد تطبيقات إضافية متاحة." else "لا توجد تطبيقات تطابق البحث."
                    textSize = 13f
                    setTextColor(secondaryText)
                    gravity = Gravity.CENTER
                    setPadding(dp(12), dp(24), dp(12), dp(24))
                })
                return
            }
            visible.forEach { app ->
                val chosen = app.packageName == currentPackage
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(56)
                    setPadding(dp(8), dp(5), dp(8), dp(5))
                    background = GradientDrawable().apply {
                        setColor(if (chosen) FocusPalette.accentSurface(dark) else surface)
                        cornerRadius = dp(12).toFloat()
                    }
                }
                val icon = try {
                    app.resolveInfo.loadIcon(packageManager)
                } catch (error: Exception) {
                    android.util.Log.w("FocusGate", "تعذر تحميل أيقونة ${app.packageName}", error)
                    getDrawable(android.R.drawable.sym_def_app_icon)
                }
                item.addView(ImageView(this).apply {
                    setImageDrawable(icon)
                    contentDescription = null
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }, LinearLayout.LayoutParams(dp(40), dp(40)))
                item.addView(TextView(this).apply {
                    text = app.label
                    textSize = 14f
                    setTextColor(primaryText)
                    setPadding(dp(10), 0, dp(6), 0)
                }, LinearLayout.LayoutParams(0, -2, 1f))
                item.addView(TextView(this).apply {
                    text = if (chosen) "محدد" else "اختيار"
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(FocusPalette.accentText(dark))
                    gravity = Gravity.CENTER
                    minWidth = dp(56)
                })
                item.contentDescription = "${app.label}، " + if (chosen) "محدد" else "اختيار التطبيق"
                item.setOnClickListener {
                    prefs.edit().putString(CommitmentAppSlots.key(slot), app.packageName).apply()
                    updateCommitmentSlotButtons()
                    dialog.dismiss()
                }
                choicesContainer.addView(item, LinearLayout.LayoutParams(-1, -2).apply {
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

        dialog = AlertDialog.Builder(this)
            .setTitle("اختيار التطبيق — الخانة ${slot + 1}")
            .setView(pickerContent)
            .setNeutralButton("إفراغ الخانة") { _, _ ->
                prefs.edit().remove(CommitmentAppSlots.key(slot)).apply()
                updateCommitmentSlotButtons()
            }
            .setNegativeButton("إلغاء", null)
            .create()
        dialog.show()
    }

    private fun isAccessibilityBlockingEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val target = ComponentName(this, FocusBlockAccessibilityService::class.java)
        return enabledServices.split(':').any { component ->
            ComponentName.unflattenFromString(component) == target
        }
    }

    private fun updateBlockPermissionUi() {
        if (!::blockPermissionLabel.isInitialized || !::blockPermissionButton.isInitialized) return
        val enabled = isAccessibilityBlockingEnabled()
        val connected = FocusServiceReadiness.isAccessibilityReady(this)
        val runtimeEnabled = FocusRuntimeManager.isEnabled(this)
        blockPermissionLabel.text = when {
            !runtimeEnabled ->
                "خدمات FocusGate متوقفة. شغّلها من الإعدادات قبل بدء جلسة تتضمن حظر التطبيقات."
            enabled && connected -> {
                if (isBlockListMode()) {
                    "حالة الحظر: الخدمة متصلة — سيتم إرجاع التطبيقات المحددة إلى الشاشة الرئيسية."
                } else {
                    "حالة الحظر: الخدمة متصلة — سيتم إرجاع التطبيقات غير المحددة إلى الشاشة الرئيسية."
                }
            }
            enabled ->
                "الإذن مفعّل، لكن خدمة الحظر لم تؤكد اتصالها بعد. افتح FocusGate مجددًا وتحقق من عدم تقييد التطبيق في إعدادات البطارية."
            else ->
                "إذن الحظر غير ممنوح — الجلسة ستعمل كمؤقت فقط. راجع إعدادات إمكانية الوصول لإكمال التفعيل."
        }
        // Keep a review action available after denial, failed setup, or later revocation.
        blockPermissionButton.text =
            if (runtimeEnabled) "مراجعة إعدادات الحظر" else "فتح إعدادات التطبيق"
    }

    private fun showAccessibilitySetupDialog() {
        AlertDialog.Builder(this)
            .setTitle("صلاحية حظر التطبيقات")
            .setMessage(
                "يحتاج FocusGate إلى خدمة إمكانية الوصول لرصد اسم التطبيق الذي يظهر في المقدمة أثناء جلسة نشطة فقط، ثم إعادة التطبيقات غير المحددة إلى الشاشة الرئيسية. لا يقرأ نصوص الشاشة أو محتواها أو كلمات المرور، ولا يرسل بياناتك.\n\nAndroid يتطلب منك تشغيل الخدمة يدويًا من صفحة إمكانية الوصول. يمكنك إيقافها من الصفحة نفسها في أي وقت."
            )
            .setPositiveButton("فتح إعدادات إمكانية الوصول") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (_: Exception) {
                    Toast.makeText(this, "تعذر فتح إعدادات إمكانية الوصول على هذا الجهاز.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("ليس الآن", null)
            .show()
    }

    private fun isBlockListMode(): Boolean =
        (prefs.getString(KEY_APP_LIST_MODE, MODE_ALLOW_LIST) ?: MODE_ALLOW_LIST) == MODE_BLOCK_LIST

    private fun updateAppListModeInfo() {
        if (!::appListModeSpinner.isInitialized || !::appListDescription.isInitialized) return
        if (isBlockListMode()) {
            appListTitle.text = "التطبيقات المحظورة أثناء الجلسة"
            appListDescription.text = "ضع علامة على التطبيقات التي تريد حظرها. بقية التطبيقات تظل متاحة، باستثناء التطبيقات الأساسية التي تبقى متاحة دائمًا."
        } else {
            appListTitle.text = "التطبيقات المسموح بها أثناء الجلسة"
            appListDescription.text = "ضع علامة على التطبيقات التي تريد السماح بها. التطبيقات الأخرى ستُعاد إلى الشاشة الرئيسية، مع استثناءات النظام والطوارئ."
        }
    }

    private fun setActiveMode(mode: String) {
        if (mode !in setOf(MODE_STUDY, MODE_DETERMINED, MODE_STRICT)) return
        if (prefs.getLong(KEY_END_AT, 0L) > 0L) return
        activeMode = mode
        configurationExpanded = mode != MODE_STUDY
        updateConfigurationVisibility()
        if (::pomodoroCheck.isInitialized) {
            pomodoroCheck.isChecked = mode == MODE_STUDY ||
                (mode == MODE_DETERMINED && ::blockPomodoroSwitch.isInitialized && blockPomodoroSwitch.isChecked)
        }
        prefs.edit().putString(KEY_MODE, mode).apply()
        updateModeInfo()
        updateModeHero()
        updateModeChoiceButtons()
        updateBlockPermissionUi()
        renderSession()
        if (mode == MODE_DETERMINED && appListLoaded) {
            renderAppList(if (::appSearch.isInitialized) appSearch.text.toString() else "")
        } else if (mode == MODE_DETERMINED || mode == MODE_STRICT) {
            loadLaunchableApps()
        }
    }

    private fun updateDurationUnitButtons() {
        if (!::durationUnitButtons.isInitialized) return
        durationUnitButtons.forEachIndexed { index, button ->
            val unit = listOf("seconds", "minutes", "hours")[index]
            val selected = unit == selectedDurationUnit
            styleButton(button, selected)
            button.alpha = if (selected) 1f else 0.78f
        }
    }

    private fun currentDurationSeconds(): Int? =
        SessionDuration.parse(durationInput.text.toString(), selectedDurationUnit)

    private fun canEditSelection(): Boolean {
        val active = prefs.getLong(KEY_END_AT, 0L) > 0L
        return !active || activeMode == MODE_STUDY
    }

    private fun updateCount() {
        if (!::appsCountLabel.isInitialized) return
        appsCountLabel.text = if (selectedPackages.isEmpty()) {
            "لا توجد تطبيقات محددة · 0"
        } else {
            "التطبيقات المحددة: ${selectedPackages.size}"
        }
    }

    private fun saveSelection() {
        if (prefs.getLong(KEY_END_AT, 0L) > 0L) return
        prefs.edit()
            .putStringSet(KEY_ALLOWED, selectedPackages.toSet())
            .putString(KEY_APP_LIST_MODE, if (isBlockListMode()) MODE_BLOCK_LIST else MODE_ALLOW_LIST)
            .apply()
        updateBlockOptionsStatus()
        Toast.makeText(this, "تم حفظ قائمة التطبيقات", Toast.LENGTH_SHORT).show()
    }

    private fun toggleSession() {
        if (!FocusRuntimeManager.isEnabled(this) && prefs.getLong(KEY_END_AT, 0L) <= 0L) {
            AlertDialog.Builder(this)
                .setTitle("خدمات FocusGate متوقفة")
                .setMessage("أعد تشغيل خدمات التطبيق من الإعدادات قبل بدء جلسة جديدة.")
                .setPositiveButton("الإعدادات") { _, _ ->
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
                .setNegativeButton("إلغاء", null)
                .show()
            return
        }
        if (prefs.getLong(KEY_END_AT, 0L) > 0L) {
            if (isStrictSessionActive()) showStrictEndDialog() else stopSession()
            return
        }

        if (activeMode == MODE_STRICT) {
            AlertDialog.Builder(this)
                .setTitle("تفعيل وضع الالتزام")
                .setMessage("بعد بدء وضع الالتزام ستظهر واجهة الهاتف والرسائل وواتساب، بالإضافة إلى التطبيقات التي اخترتها في الخانات الثلاث قبل الجلسة. يمكنك ترك الخانات فارغة. لا يوجد زر إنهاء عادي داخل FocusGate قبل انتهاء المؤقت؛ وتظل وسائل الطوارئ واستعادة التحكم التابعة لنظام Android متاحة. يعتمد إرجاع التطبيقات غير المسموح بها على استمرار خدمة إمكانية الوصول.")
                .setPositiveButton("بدء وضع الالتزام") { _, _ -> startConfiguredSession() }
                .setNegativeButton("رجوع", null)
                .show()
        } else {
            startConfiguredSession()
        }
    }

    private fun isStrictSessionActive(): Boolean {
        val sessionMode = prefs.getString(
            KEY_ACTIVE_SESSION_MODE,
            prefs.getString(KEY_MODE, MODE_STUDY)
        ) ?: MODE_STUDY
        if (sessionMode != MODE_STRICT) return false
        val remaining = SessionClock.remainingMillis(this)
        return remaining > 0L || FocusModePolicy.shouldHoldCommitmentDuringInvalidClock(
            sessionMode = sessionMode,
            sessionStartedAt = prefs.getLong(KEY_SESSION_STARTED_AT, 0L),
            hasSessionEndMarker = prefs.getLong(KEY_END_AT, 0L) > 0L,
            sessionRemainingMillis = remaining,
            deadlineExpired = SessionClock.isExpired(this)
        )
    }

    /**
     * Commitment mode has no in-app early-exit control. The timer releases the
     * session automatically; Android system recovery controls remain available.
     */
    private fun showStrictEndDialog() {
        val remaining = SessionClock.remainingMillis(this)
        val status = if (remaining > 0L) {
            "الوقت المتبقي: ${SessionDuration.formatCountdown(remaining)}"
        } else {
            "انتهى الوقت، ويجري إنهاء الجلسة تلقائيًا."
        }
        AlertDialog.Builder(this)
            .setTitle("وضع الالتزام")
            .setMessage("لا يوجد إنهاء داخل التطبيق قبل انتهاء المؤقت.\\n$status")
            .setPositiveButton("متابعة الالتزام", null)
            .show()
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

    private fun startConfiguredSession() {
        if (!FocusRuntimeManager.isEnabled(this)) {
            AlertDialog.Builder(this)
                .setTitle("خدمات FocusGate متوقفة")
                .setMessage("أوقفت خدمات FocusGate من الإعدادات. شغّلها أولًا حتى يعمل المؤقت والحظر والجداول بصورة متسقة.")
                .setPositiveButton("فتح الإعدادات") { _, _ ->
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
                .setNegativeButton("إلغاء", null)
                .show()
            return
        }
        if (activeMode == MODE_STRICT && !isRemovalProtectionActive()) {
            AlertDialog.Builder(this)
                .setTitle("فعّل حماية إزالة التطبيق")
                .setMessage(
                    "قبل بدء وضع الالتزام، فعّل طبقة مسؤول الجهاز من Android. " +
                        "ستضيف خطوة تعطيل صريحة قبل إزالة التطبيق، لكنها لا تمنع مالك الهاتف من استعادة التحكم من إعدادات النظام."
                )
                .setPositiveButton("تفعيل الحماية") { _, _ -> requestRemovalProtection() }
                .setNegativeButton("رجوع", null)
                .show()
            return
        }
        val pomodoro = FocusModePolicy.shouldUsePomodoro(
            sessionMode = activeMode,
            pomodoroEnabled = pomodoroCheck.isChecked,
            blockModePomodoroEnabled = activeMode == MODE_DETERMINED &&
                ::blockPomodoroSwitch.isInitialized && blockPomodoroSwitch.isChecked
        )
        val focusMinutes = if (pomodoro) {
            pomoFocusInput.text.toString().trim().toIntOrNull()
        } else null
        val durationSeconds = if (pomodoro) {
            focusMinutes?.takeIf { it in 1..180 }?.times(60)
        } else {
            currentDurationSeconds()
        }
        if (durationSeconds == null || durationSeconds !in 1..SessionDuration.MAX_SECONDS) {
            if (pomodoro) pomoFocusInput.error = "أدخل مدة تركيز من 1 إلى 180 دقيقة"
            else durationInput.error = "راجع الوقت والوحدة؛ الحد الأقصى 12 ساعة."
            return
        }
        val minutes = (durationSeconds + 59) / 60

        val breakMinutes = pomoBreakInput.text.toString().trim().toIntOrNull() ?: 5
        val rounds = pomoRoundsInput.text.toString().trim().toIntOrNull() ?: 4
        if (pomodoro && breakMinutes !in 1..60) {
            pomoBreakInput.error = "مدة الراحة من 1 إلى 60 دقيقة"
            return
        }
        if (pomodoro && rounds !in 1..12) {
            pomoRoundsInput.error = "عدد الجولات من 1 إلى 12"
            return
        }
        if (pomodoro) {
            val totalSessionMinutes = minutes * rounds + breakMinutes * (rounds - 1)
            if (totalSessionMinutes > 720) {
                Toast.makeText(this, "إجمالي جلسة Pomodoro لا يمكن أن يتجاوز 12 ساعة. قلّل المدة أو عدد الجولات.", Toast.LENGTH_LONG).show()
                return
            }
        }

        durationInput.error = null
        pomoFocusInput.error = null
        pomoBreakInput.error = null
        pomoRoundsInput.error = null

        // Validate optional restrictions before writing active-session state.
        requestNotificationPermissionIfNeeded()
        val sessionMinutes = minutes
        if (activeMode == MODE_DETERMINED && blockSitesSwitch.isChecked) {
            val domainCount = prefs.getStringSet(KEY_BLOCKED_DOMAINS, emptySet())?.size ?: 0
            val vpnReady = FocusServiceReadiness.isVpnReady(this)
            if (!FocusModePolicy.websitesReady(true, domainCount, vpnReady)) {
                AlertDialog.Builder(this)
                    .setTitle("حظر المواقع غير جاهز")
                    .setMessage(
                        if (domainCount == 0) "أضف نطاقاً واحداً على الأقل من شاشة حظر المواقع، ثم ارجع لتشغيل الجلسة."
                        else "قائمة المواقع جاهزة، لكن VPN المحلي متوقف. فعّل حظر المواقع من شاشة المواقع أولاً."
                    )
                    .setPositiveButton("إدارة المواقع") { _, _ ->
                        startActivity(Intent(this, WebsiteBlockerActivity::class.java))
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
                return
            }
        }
        if (activeMode == MODE_DETERMINED && blockNotificationsSwitch.isChecked &&
            !FocusServiceReadiness.isNotificationListenerReady(this)
        ) {
            val permissionGranted = hasNotificationListenerAccess()
            val platformSupported = FocusServiceReadiness.isNotificationListenerSupported(this)
            AlertDialog.Builder(this)
                .setTitle(
                    when {
                        !platformSupported -> "ميزة تأجيل الإشعارات غير مدعومة"
                        permissionGranted -> "خدمة تأجيل الإشعارات غير متصلة"
                        else -> "إذن الإشعارات مطلوب"
                    }
                )
                .setMessage(
                    when {
                        !platformSupported ->
                            "يصنّف Android هذا الجهاز منخفض الذاكرة، ولا يتيح ربط Notification Listener على Android 10. أوقف خيار تأجيل الإشعارات ثم أعد بدء الجلسة."
                        permissionGranted ->
                            "إذن الوصول ممنوح، لكن خدمة FocusGate لم تؤكد اتصالها. أعد تفعيلها من إعدادات الإشعارات ثم ارجع."
                        else ->
                            "فعّل إذن الوصول إلى الإشعارات من Android ثم ارجع لتشغيل جلسة الحظر."
                    }
                )
                .setPositiveButton(if (platformSupported) "فتح الإعدادات" else "حسنًا") { _, _ ->
                    if (platformSupported) {
                        try {
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        } catch (_: Exception) {
                            Toast.makeText(this, "تعذر فتح إعدادات الإشعارات.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                .setNegativeButton("إلغاء", null)
                .show()
            return
        }

        val accessibilityEnabled = isAccessibilityBlockingEnabled()
        val accessibilityConnected = FocusServiceReadiness.isAccessibilityConnected(this)
        val appBlockingRequired = activeMode == MODE_STRICT ||
            (activeMode == MODE_DETERMINED && blockAppsSwitch.isChecked)
        if (appBlockingRequired && (!accessibilityEnabled || !accessibilityConnected)) {
            val reason = if (!accessibilityEnabled) {
                "لم يتم منح إذن إمكانية الوصول. فعّل خدمة FocusGate من إعدادات Android، ثم ارجع إلى التطبيق."
            } else {
                "الإذن ظاهر كمفعّل، لكن الخدمة لم تؤكد اتصالها بعد. افتح إعدادات إمكانية الوصول وتأكد من بقاء خدمة FocusGate قيد التشغيل، ثم ارجع إلى التطبيق."
            }
            AlertDialog.Builder(this)
                .setTitle("خدمة حظر التطبيقات غير جاهزة")
                .setMessage(reason)
                .setPositiveButton("مراجعة إعدادات الحظر") { _, _ -> showAccessibilitySetupDialog() }
                .setNegativeButton("ليس الآن", null)
                .show()
            return
        } else if (activeMode == MODE_DETERMINED && blockAppsSwitch.isChecked && selectedPackages.isEmpty()) {
            val emptyListMessage = if (isBlockListMode()) {
                "قائمة الحظر فارغة؛ لن يُحظر أي تطبيق عادي في هذه الجلسة."
            } else {
                "قائمة السماح فارغة؛ التطبيقات غير الأساسية ستُعاد للشاشة الرئيسية."
            }
            Toast.makeText(this, emptyListMessage, Toast.LENGTH_LONG).show()
        }

        if (activeMode == MODE_STRICT) CommitmentUsageStore.reset(this)
        val sessionStartedAt = System.currentTimeMillis()
        prefs.edit()
            .putString(KEY_ACTIVE_SESSION_MODE, activeMode)
            .putInt(KEY_DURATION, sessionMinutes)
            .putInt(KEY_DURATION_SECONDS, durationSeconds)
            .putString(KEY_DURATION_UNIT, selectedDurationUnit)
            .putBoolean(KEY_POMODORO_ENABLED, pomodoro)
            .putInt(KEY_POMODORO_FOCUS, if (pomodoro) minutes else prefs.getInt(KEY_POMODORO_FOCUS, 25))
            .putInt(KEY_POMODORO_BREAK, if (pomodoro) breakMinutes else prefs.getInt(KEY_POMODORO_BREAK, 5))
            .putInt(KEY_POMODORO_ROUNDS, if (pomodoro) rounds else prefs.getInt(KEY_POMODORO_ROUNDS, 4))
            .putInt(KEY_POMODORO_CURRENT_ROUND, 1)
            .putBoolean(KEY_POMODORO_IS_BREAK, false)
            .putBoolean(KEY_BLOCK_APPS_ENABLED, activeMode == MODE_STRICT ||
                (activeMode == MODE_DETERMINED && blockAppsSwitch.isChecked))
            .putBoolean(KEY_BLOCK_WEBSITES_ENABLED, activeMode == MODE_DETERMINED && blockSitesSwitch.isChecked)
            .putBoolean(KEY_BLOCK_POMODORO_ENABLED, activeMode == MODE_DETERMINED && blockPomodoroSwitch.isChecked)
            .putBoolean(
                KEY_SESSION_FILTER_NOTIFICATIONS,
                activeMode == MODE_DETERMINED && blockAppsSwitch.isChecked && blockNotificationsSwitch.isChecked
            )
            .apply()

        remainingMs = durationSeconds * 1000L
        FocusStatsManager.start(this)
        prefs.edit()
            .putLong(KEY_SESSION_STARTED_AT, sessionStartedAt)
            .apply()
        SessionClock.start(this, remainingMs, sessionStartedAt)
        updateBlockOptionsStatus()
        lastRenderedSessionActive = true
        if (!startSessionService()) {
            abortSessionAfterServiceStartFailure()
            return
        }
        FocusSoundController.play(this, FocusSoundController.Cue.START)
        configurationExpanded = false
        updateConfigurationVisibility()
        startTimer()
        if (activeMode == MODE_STRICT) openCommitmentHome()
    }

    private fun restoreSession() {
        val end = prefs.getLong(KEY_END_AT, 0L)
        if (end <= 0L) {
            phaseBoundaryCheck?.let { if (::sessionLabel.isInitialized) sessionLabel.removeCallbacks(it) }
            phaseBoundaryCheck = null
            val staleSessionMode = prefs.getString(KEY_ACTIVE_SESSION_MODE, null)
            FocusStatsManager.finish(this, completed = false)
            if (staleSessionMode == MODE_STRICT) CommitmentUsageStore.reset(this)
            prefs.edit()
                .remove(KEY_SESSION_STARTED_AT)
                .remove(KEY_ACTIVE_SESSION_MODE)
                .remove("strict_exit_unlock_at")
                .putBoolean(KEY_SESSION_FILTER_NOTIFICATIONS, false)
                .apply()
            SessionClock.clear(this)
            timer?.cancel()
            timer = null
            remainingMs = 0L
            renderSession()
            return
        }
        remainingMs = SessionClock.remainingMillis(this)
        if (remainingMs <= 0L) {
            waitForSessionServiceBoundary()
            return
        }
        phaseBoundaryCheck?.let { if (::sessionLabel.isInitialized) sessionLabel.removeCallbacks(it) }
        phaseBoundaryCheck = null
        if (!startSessionService()) {
            abortSessionAfterServiceStartFailure()
            return
        }
        startTimer()
    }

    /**
     * A failed foreground-service start leaves no component responsible for
     * ending the persisted session. Close statistics first, then clear every
     * session marker so Commitment cannot remain blocked without its timer.
     */
    private fun abortSessionAfterServiceStartFailure() {
        val staleMode = prefs.getString(KEY_ACTIVE_SESSION_MODE, null)
        FocusStatsManager.finish(this, completed = false)
        if (staleMode == MODE_STRICT) CommitmentUsageStore.reset(this)

        timer?.cancel()
        timer = null
        phaseBoundaryCheck?.let { if (::sessionLabel.isInitialized) sessionLabel.removeCallbacks(it) }
        phaseBoundaryCheck = null
        remainingMs = 0L

        prefs.edit()
            .remove(KEY_SESSION_STARTED_AT)
            .remove(KEY_ACTIVE_SESSION_MODE)
            .remove("strict_exit_unlock_at")
            .putBoolean(KEY_SESSION_FILTER_NOTIFICATIONS, false)
            .apply()
        SessionClock.clear(this)
        renderSession()
    }

    /**
     * At a Pomodoro boundary the foreground service may still be advancing the
     * phase. Keep the stored session active and let the service reconcile the
     * next deadline instead of marking the whole session as stopped early.
     */
    private fun waitForSessionServiceBoundary(attempt: Int = 0) {
        if (phaseBoundaryCheck != null) return
        val end = prefs.getLong(KEY_END_AT, 0L)
        if (end <= 0L) {
            phaseBoundaryCheck = null
            remainingMs = 0L
            renderSession()
            return
        }
        val remaining = SessionClock.remainingMillis(this)
        if (remaining > 0L) {
            phaseBoundaryCheck = null
            remainingMs = remaining
            startTimer()
            return
        }

        timer?.cancel()
        timer = null
        remainingMs = 0L
        renderSession()

        if (attempt >= MAX_PHASE_BOUNDARY_RETRIES) {
            Toast.makeText(
                this,
                "لم يستجب مؤقت الجلسة بعد انتهاء المرحلة؛ أُوقفت الجلسة باعتبارها غير مكتملة.",
                Toast.LENGTH_LONG
            ).show()
            abortSessionAfterServiceStartFailure()
            return
        }

        if (!startSessionService()) {
            abortSessionAfterServiceStartFailure()
            return
        }

        val check = Runnable {
            phaseBoundaryCheck = null
            waitForSessionServiceBoundary(attempt + 1)
        }
        phaseBoundaryCheck = check
        sessionLabel.postDelayed(check, PHASE_BOUNDARY_RETRY_MS)
    }

    private fun openCommitmentHome() {
        if (prefs.getLong(KEY_END_AT, 0L) <= 0L || !isStrictSessionActive()) return
        startActivity(Intent(this, CommitmentHomeActivity::class.java))
    }

    private fun startSessionService(): Boolean {
        val serviceIntent = Intent(this, FocusSessionService::class.java)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
            else startService(serviceIntent)
            true
        } catch (_: Exception) {
            Toast.makeText(this, "تعذر تشغيل خدمة مؤقت FocusGate في الخلفية.", Toast.LENGTH_LONG).show()
            false
        }
    }

    private fun startTimer() {
        timer?.cancel()
        val end = prefs.getLong(KEY_END_AT, 0L)
        remainingMs = SessionClock.remainingMillis(this)
        if (remainingMs <= 0L) { waitForSessionServiceBoundary(); return }
        timer = object : CountDownTimer(remainingMs, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                remainingMs = SessionClock.remainingMillis(this@MainActivity)
                renderSession()
            }
            override fun onFinish() {
                timer = null
                remainingMs = 0L
                // The foreground service owns phase transitions and final completion.
                sessionLabel.postDelayed({
                    restoreSession()
                    if (prefs.getLong(KEY_END_AT, 0L) <= 0L) {
                        renderSession()
                    }
                }, 1_500L)
            }
        }.start()
        renderSession()
    }

    private fun notifySessionFinished() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                android.app.NotificationChannel(
                    COMPLETION_CHANNEL,
                    "انتهاء جلسة التركيز",
                    android.app.NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    setSound(null, null)
                }
            )
        }
        val openIntent = Intent(this, MainActivity::class.java)
        val pending = android.app.PendingIntent.getActivity(
            this, 2, openIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            android.app.Notification.Builder(this, COMPLETION_CHANNEL)
        } else {
            android.app.Notification.Builder(this)
        }
        manager.notify(
            COMPLETION_NOTIFICATION_ID,
            builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("انتهت جلسة التركيز")
                .setContentText("أكملت الوقت المحدد لجلسة المذاكرة.")
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
        )
    }

    private fun stopSession() {
        // The visible strict-session flag may already be false at the exact
        // deadline; use persisted session identity to classify its completion.
        val persistedSessionMode = prefs.getString(
            KEY_ACTIVE_SESSION_MODE,
            prefs.getString(KEY_MODE, MODE_STUDY)
        ) ?: MODE_STUDY
        val strictSession = persistedSessionMode == MODE_STRICT &&
            prefs.getLong(KEY_SESSION_STARTED_AT, 0L) > 0L
        val timerReachedEnd = SessionClock.isExpired(this)
        if (strictSession && !timerReachedEnd) {
            showStrictEndDialog()
            return
        }
        val sessionCompleted = PomodoroSessionCompletionPolicy.isCompleted(
            deadlineExpired = timerReachedEnd,
            pomodoroEnabled = prefs.getBoolean(KEY_POMODORO_ENABLED, false),
            currentRound = prefs.getInt(KEY_POMODORO_CURRENT_ROUND, 1),
            isBreak = prefs.getBoolean(KEY_POMODORO_IS_BREAK, false),
            totalRounds = prefs.getInt(KEY_POMODORO_ROUNDS, 4),
            focusMinutes = prefs.getInt(KEY_POMODORO_FOCUS, 25),
            breakMinutes = prefs.getInt(KEY_POMODORO_BREAK, 5)
        )
        timer?.cancel()
        timer = null
        phaseBoundaryCheck?.let { if (::sessionLabel.isInitialized) sessionLabel.removeCallbacks(it) }
        phaseBoundaryCheck = null
        remainingMs = 0L
        // An expired Pomodoro phase is only a completed session when it was
        // the final focus phase. Intermediate focus/rest phases remain incomplete.
        FocusStatsManager.finish(this, completed = sessionCompleted)
        prefs.edit()
            .remove(KEY_SESSION_STARTED_AT)
            .remove(KEY_ACTIVE_SESSION_MODE)
            .apply()
        SessionClock.clear(this)
        stopService(Intent(this, FocusSessionService::class.java))
        loadLaunchableApps()
        renderSession()
        Toast.makeText(
            this,
            when {
                !sessionCompleted -> "تم إيقاف الجلسة."
                strictSession -> "انتهى وقت الالتزام."
                else -> "انتهى وقت التركيز."
            },
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun renderSession() {
        if (!screenReady) return
        val active = prefs.getLong(KEY_END_AT, 0L) > 0L
        if (lastRenderedSessionActive != active) {
            updateBlockOptionsStatus()
            lastRenderedSessionActive = active
        }
        if (!active) {
            timer?.cancel()
            timer = null
        }
        val pomoEnabled = if (active) prefs.getBoolean(KEY_POMODORO_ENABLED, false) else pomodoroCheck.isChecked
        val duration = if (active) {
            prefs.getInt(KEY_DURATION, 25)
        } else if (pomoEnabled) {
            pomoFocusInput.text.toString().toIntOrNull() ?: prefs.getInt(KEY_POMODORO_FOCUS, 25)
        } else {
            durationInput.text.toString().toIntOrNull() ?: prefs.getInt(KEY_DURATION, 25)
        }
        if (active && pomoEnabled) {
            val round = prefs.getInt(KEY_POMODORO_CURRENT_ROUND, 1)
            val rounds = prefs.getInt(KEY_POMODORO_ROUNDS, 4)
            val isBreak = prefs.getBoolean(KEY_POMODORO_IS_BREAK, false)
            countLabel.text = (if (isBreak) "استراحة" else "تركيز") + " · الجولة " + round + "/" + rounds
        } else {
            countLabel.text = if (active) {
                when (activeMode) {
                    MODE_DETERMINED -> "جلسة الحظر نشطة"
                    MODE_STRICT -> "جلسة الالتزام نشطة"
                    else -> "جلسة بومودورو نشطة"
                }
            } else {
                ""
            }
        }
        val remainingForDisplay = SessionClock.remainingMillis(this)
        val isPomodoroBreak = active && pomoEnabled && prefs.getBoolean(KEY_POMODORO_IS_BREAK, false)
        sessionLabel.text = if (active) {
            SessionDuration.formatCountdown(remainingForDisplay)
        } else {
            ""
        }
        val plannedSeconds = if (active) {
            if (pomoEnabled) {
                val isBreak = prefs.getBoolean(KEY_POMODORO_IS_BREAK, false)
                (if (isBreak) prefs.getInt(KEY_POMODORO_BREAK, 5) else prefs.getInt(KEY_POMODORO_FOCUS, 25)) * 60
            } else {
                prefs.getInt(KEY_DURATION_SECONDS, prefs.getInt(KEY_DURATION, 25) * 60)
            }
        } else if (pomoEnabled) {
            (pomoFocusInput.text.toString().toIntOrNull() ?: prefs.getInt(KEY_POMODORO_FOCUS, 25)) * 60
        } else {
            currentDurationSeconds() ?: 25 * 60
        }
        readySummaryTitle.text = "جاهز للبدء"
        readySummaryDetails.text = if (pomoEnabled) {
            val focus = pomoFocusInput.text.toString().toIntOrNull() ?: prefs.getInt(KEY_POMODORO_FOCUS, 25)
            val rest = pomoBreakInput.text.toString().toIntOrNull() ?: prefs.getInt(KEY_POMODORO_BREAK, 5)
            val rounds = pomoRoundsInput.text.toString().toIntOrNull() ?: prefs.getInt(KEY_POMODORO_ROUNDS, 4)
            if (focus !in 1..180 || rest !in 1..60 || rounds !in 1..12 ||
                focus * rounds + rest * (rounds - 1) > 720
            ) {
                "راجع مدة التركيز والراحة وعدد الجولات."
            } else {
                val total = focus * rounds + rest * (rounds - 1)
                "$rounds جولات · تركيز $focus د · راحة $rest د\nالإجمالي المخطط: $total دقيقة"
            }
        } else {
            "مدة الجلسة المخططة: ${SessionDuration.formatLabel(plannedSeconds)}"
        }
        readySummary.visibility = if (active) View.GONE else View.VISIBLE
        timerFrame.visibility = if (active) View.VISIBLE else View.GONE
        countLabel.textSize = if (active && pomoEnabled) 14f else 12f
        timerRing.isRestPhase = isPomodoroBreak
        timerRing.progress = if (active && plannedSeconds > 0) {
            (remainingForDisplay.toFloat() / (plannedSeconds * 1000f)).coerceIn(0f, 1f)
        } else 0f
        val accessibleRemainingSeconds = (remainingForDisplay.coerceAtLeast(0L) / 1000L)
        val accessibleMinutes = accessibleRemainingSeconds / 60L
        val accessibleSeconds = accessibleRemainingSeconds % 60L
        timerRing.contentDescription = if (active) {
            (if (isPomodoroBreak) "مؤقت الاستراحة" else "مؤقت التركيز") +
                ": متبقي " + accessibleMinutes + " دقيقة و" + accessibleSeconds + " ثانية"
        } else {
            "مؤقت الجلسة غير نشط"
        }
        sessionButton.text = if (active) {
            if (activeMode == MODE_STRICT) "الالتزام مستمر" else "إنهاء الجلسة"
        } else {
            when (activeMode) {
                MODE_STUDY -> "ابدأ بومودورو · تركيز $duration دقيقة"
                MODE_DETERMINED -> if (pomodoroCheck.isChecked) {
                    "ابدأ الحظر مع بومودورو · $duration دقيقة"
                } else {
                    "ابدأ جلسة الحظر · " + SessionDuration.formatLabel(plannedSeconds)
                }
                else -> "ابدأ وضع الالتزام · " + SessionDuration.formatLabel(plannedSeconds)
            }
        }
        val editing = !active
        val selectionEditing = !active || activeMode == MODE_STUDY
        updateModeChoiceButtons()
        // The app-list section can be absent while the screen is being rebuilt
        // or restored. Guard each optional view instead of letting a timer refresh
        // crash the whole activity through an uninitialized lateinit property.
        if (::appListModeSpinner.isInitialized) appListModeSpinner.isEnabled = editing
        durationInput.isEnabled = editing && !pomodoroCheck.isChecked
        pomodoroCheck.isEnabled = editing
        pomoFocusInput.isEnabled = editing && pomodoroCheck.isChecked
        pomoBreakInput.isEnabled = editing && pomodoroCheck.isChecked
        pomoRoundsInput.isEnabled = editing && pomodoroCheck.isChecked
        if (::saveButton.isInitialized) saveButton.isEnabled = editing
        if (::listContainer.isInitialized) {
            for (i in 0 until listContainer.childCount) {
                val child = listContainer.getChildAt(i)
                if (child is LinearLayout && child.childCount > 1) {
                    val checkbox = child.getChildAt(child.childCount - 1)
                    if (checkbox is CheckBox) checkbox.isEnabled = selectionEditing
                    child.isEnabled = selectionEditing
                }
            }
        }
        updateCount()
    }

    private fun settingsSnapshot(): String {
        val allowed = (prefs.getStringSet(KEY_ALLOWED, emptySet()) ?: emptySet()).sorted().joinToString(",")
        return listOf(
            prefs.getString(KEY_MODE, MODE_STUDY) ?: MODE_STUDY,
            prefs.getInt(KEY_DURATION, 25).toString(),
            prefs.getInt(KEY_DURATION_SECONDS, prefs.getInt(KEY_DURATION, 25) * 60).toString(),
            selectedDurationUnit,
            allowed,
            prefs.getString(KEY_APP_LIST_MODE, MODE_ALLOW_LIST) ?: MODE_ALLOW_LIST,
            prefs.getBoolean(KEY_POMODORO_ENABLED, false).toString(),
            prefs.getInt(KEY_POMODORO_FOCUS, 25).toString(),
            prefs.getInt(KEY_POMODORO_BREAK, 5).toString(),
            prefs.getInt(KEY_POMODORO_ROUNDS, 4).toString(),
            prefs.getBoolean(KEY_BLOCK_APPS_ENABLED, true).toString(),
            prefs.getBoolean(KEY_BLOCK_WEBSITES_ENABLED, false).toString(),
            prefs.getBoolean(KEY_BLOCK_POMODORO_ENABLED, false).toString(),
            prefs.getBoolean(KEY_FILTER_NOTIFICATIONS, false).toString(),
            prefs.getBoolean("focus_sounds_enabled", true).toString(),
            (prefs.getStringSet(KEY_BLOCKED_DOMAINS, emptySet()) ?: emptySet()).sorted().joinToString(","),
            FocusServiceReadiness.isVpnReady(this).toString(),
            FocusServiceReadiness.isNotificationListenerReady(this).toString()
        ).joinToString("|")
    }

    private fun updateModeChoiceButtons() {
        if (!::modeChoiceButtons.isInitialized) return
        val selected = modeIndex(activeMode)
        modeChoiceButtons.forEachIndexed { index, button ->
            val isSelected = index == selected
            button.isEnabled = prefs.getLong(KEY_END_AT, 0L) <= 0L
            button.setTextColor(
                if (isSelected) FocusPalette.accentText(dark)
                else FocusPalette.accentText(dark)
            )
            button.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(
                if (isSelected) FocusPalette.accentText(dark)
                else FocusPalette.accentText(dark)
            )
            button.background = GradientDrawable().apply {
                setColor(
                    if (isSelected) FocusPalette.accentSurface(dark)
                    else FocusPalette.elevatedSurface(dark)
                )
                cornerRadius = dp(15).toFloat()
                setStroke(dp(1), if (isSelected) FocusPalette.accent(dark) else line)
            }
            button.alpha = if (button.isEnabled) 1f else 0.62f
        }
    }

    private fun modeIndex(mode: String) = when(mode) { MODE_DETERMINED -> 1; MODE_STRICT -> 2; else -> 0 }
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val MODE_STUDY = "study"
        private const val MODE_DETERMINED = "determined"
        private const val MODE_STRICT = "strict"
        private const val KEY_ALLOWED = "allowed_packages"
        private const val KEY_APP_LIST_MODE = "app_list_mode"
        private const val MODE_ALLOW_LIST = "allow"
        private const val MODE_BLOCK_LIST = "block"
        private const val KEY_END_AT = "session_end_at"
        private const val KEY_SESSION_STARTED_AT = "session_start_at"
        private const val KEY_MODE = "focus_mode"
        private const val KEY_ACTIVE_SESSION_MODE = "active_session_mode"
        const val EXTRA_REQUEST_STRICT_EXIT = "com.focusgate.app.REQUEST_STRICT_EXIT"
        private const val KEY_DURATION = "session_duration_minutes"
        private const val KEY_DURATION_SECONDS = "session_duration_seconds"
        private const val KEY_DURATION_UNIT = "session_duration_unit"
        private const val KEY_DARK = "dark_theme"
        private const val KEY_POMODORO_ENABLED = "pomodoro_enabled"
        private const val KEY_POMODORO_FOCUS = "pomodoro_focus_minutes"
        private const val KEY_POMODORO_BREAK = "pomodoro_break_minutes"
        private const val KEY_POMODORO_ROUNDS = "pomodoro_rounds"
        private const val KEY_POMODORO_CURRENT_ROUND = "pomodoro_current_round"
        private const val KEY_POMODORO_IS_BREAK = "pomodoro_is_break"
        private const val KEY_BLOCK_APPS_ENABLED = "block_apps_enabled"
        private const val KEY_BLOCK_WEBSITES_ENABLED = "block_websites_in_session"
        private const val KEY_BLOCK_POMODORO_ENABLED = "block_pomodoro_enabled"
        private const val KEY_FILTER_NOTIFICATIONS = "mute_blocked_app_notifications"
        private const val KEY_SESSION_FILTER_NOTIFICATIONS = "session_mute_blocked_notifications"
        private const val KEY_BLOCKED_DOMAINS = "blocked_sites"
        private const val KEY_VPN_ACTIVE = "site_vpn_active"
        private const val KEY_USAGE_LIMITS_ENABLED = "usage_limits_enabled"
        private const val PHASE_BOUNDARY_RETRY_MS = 750L
        private const val MAX_PHASE_BOUNDARY_RETRIES = 6
        private const val COMPLETION_CHANNEL = "focus_session_complete_audio_v2"
        private const val COMPLETION_NOTIFICATION_ID = 4109
    }
}