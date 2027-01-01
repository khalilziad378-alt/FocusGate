package com.focusgate.app

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import android.widget.Toast

/**
 * FocusGate's in-app Commitment surface. It deliberately keeps Android's
 * status/navigation bars and notification shade available.
 */
class CommitmentHomeActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var timerText: TextView
    private lateinit var phaseText: TextView
    private lateinit var serviceDetailText: TextView
    private lateinit var serviceAction: android.widget.Button
    private lateinit var timerRing: FocusTimerRingView
    private var dark = false

    private val refresh = object : Runnable {
        override fun run() {
            if (!isCommitmentActive()) {
                finish()
                return
            }
            val remaining = SessionClock.remainingMillis(this@CommitmentHomeActivity)
            timerText.text = SessionDuration.formatCountdown(remaining)
            val planned = prefs.getInt(
                KEY_DURATION_SECONDS,
                prefs.getInt(KEY_DURATION, 25) * 60
            ).coerceAtLeast(1) * 1000L
            timerRing.progress = (remaining.toFloat() / planned.toFloat()).coerceIn(0f, 1f)
            val accessibilityReady = FocusServiceReadiness.isAccessibilityReady(this@CommitmentHomeActivity)
            phaseText.text = when {
                remaining <= 0L && !SessionClock.isExpired(this@CommitmentHomeActivity) ->
                    "بيانات المؤقت غير مكتملة؛ جارٍ إنهاء الجلسة بأمان"
                remaining <= 0L -> "انتهى الوقت"
                !accessibilityReady -> "الجلسة نشطة · خدمة إمكانية الوصول غير متصلة"
                else -> "الجلسة نشطة · حد زمني للتطبيقات المحددة"
            }
            val serviceUnavailable = remaining > 0L && !accessibilityReady
            serviceDetailText.visibility = if (serviceUnavailable) View.VISIBLE else View.GONE
            serviceAction.visibility = if (serviceUnavailable) View.VISIBLE else View.GONE
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        dark = ThemeMode.isDark(this)
        setTheme(ThemeMode.themeResourceId(dark))
        super.onCreate(savedInstanceState)
        ThemeMode.applyWindow(this, dark)
        if (!isCommitmentActive()) {
            finish()
            return
        }
        buildScreen()
        handler.post(refresh)
    }

    override fun onResume() {
        super.onResume()
        if (::timerText.isInitialized && !isCommitmentActive()) finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(refresh)
        super.onDestroy()
    }

    @Deprecated("Back is intentionally not a normal exit during Commitment mode.")
    override fun onBackPressed() {
        if (!isCommitmentActive()) super.onBackPressed()
    }

    private fun isCommitmentActive(): Boolean {
        val mode = prefs.getString(KEY_ACTIVE_MODE, prefs.getString(KEY_MODE, MODE_STUDY)) ?: MODE_STUDY
        if (mode != MODE_STRICT) return false
        val remaining = SessionClock.remainingMillis(this)
        return remaining > 0L || FocusModePolicy.shouldHoldCommitmentDuringInvalidClock(
            sessionMode = mode,
            sessionStartedAt = prefs.getLong(KEY_SESSION_STARTED_AT, 0L),
            hasSessionEndMarker = prefs.getLong("session_end_at", 0L) > 0L,
            sessionRemainingMillis = remaining,
            deadlineExpired = SessionClock.isExpired(this)
        )
    }

    private fun buildScreen() {
        val background = FocusPalette.background(dark)
        val surface = FocusPalette.surface(dark)
        val primary = FocusPalette.primaryText(dark)
        val secondary = FocusPalette.secondaryText(dark)
        val accent = FocusPalette.accent(dark)
        val border = FocusPalette.border(dark)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            this.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                FocusPalette.backgroundGradient(dark)
            )
        }

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = dp(42)
        }
        brand.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_focusgate)
            contentDescription = "شعار FocusGate"
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(8) })
        brand.addView(TextView(this).apply {
            text = "FocusGate"
            textSize = 27f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primary)
            gravity = Gravity.CENTER
        })
        root.addView(brand, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(this).apply {
            text = "وضع الالتزام"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(FocusPalette.coral(dark))
            gravity = Gravity.CENTER
            minHeight = dp(36)
            setPadding(0, dp(4), 0, dp(4))
        }, LinearLayout.LayoutParams(-1, -2))

        timerRing = FocusTimerRingView(this)
        val timerFrame = android.widget.FrameLayout(this).apply {
            addView(timerRing, android.widget.FrameLayout.LayoutParams(dp(204), dp(204), Gravity.CENTER))
            timerText = TextView(this@CommitmentHomeActivity).apply {
                text = "--:--"
                textSize = 34f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primary)
                gravity = Gravity.CENTER
                includeFontPadding = false
            }
            addView(timerText, android.widget.FrameLayout.LayoutParams(dp(160), dp(90), Gravity.CENTER))
        }
        root.addView(timerFrame, LinearLayout.LayoutParams(-1, dp(212)))

        phaseText = TextView(this).apply {
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(FocusPalette.coral(dark))
            gravity = Gravity.CENTER
            minHeight = dp(42)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            this.background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(FocusPalette.softCoral(dark), FocusPalette.surface(dark))
            ).apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), FocusPalette.coral(dark))
            }
        }
        root.addView(phaseText, LinearLayout.LayoutParams(-1, -2))

        serviceDetailText = TextView(this).apply {
            text = "جلسة الالتزام ما زالت نشطة. إذا بقيت خدمة إمكانية الوصول غير متصلة، سينهي FocusGate الجلسة."
            textSize = 12f
            setTextColor(secondary)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(5), dp(8), dp(3))
            visibility = View.GONE
        }
        root.addView(serviceDetailText, LinearLayout.LayoutParams(-1, -2))
        serviceAction = android.widget.Button(this).apply {
            text = "مراجعة خدمة إمكانية الوصول"
            textSize = 12f
            FocusUiComponents.styleButton(this@CommitmentHomeActivity, this, dark, false)
            setOnClickListener {
                try {
                    startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (_: Exception) {
                    Toast.makeText(
                        this@CommitmentHomeActivity,
                        "تعذر فتح إعدادات إمكانية الوصول.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            visibility = View.GONE
        }
        root.addView(serviceAction, LinearLayout.LayoutParams(-1, dp(48)))

        root.addView(TextView(this).apply {
            text = "واتساب والتطبيقات الإضافية: ساعة استخدام متراكمة لكل تطبيق طوال الجلسة. الهاتف والرسائل والمكالمات والطوارئ غير محدودة بهذا المؤقت."
            textSize = 12f
            setTextColor(secondary)
            gravity = Gravity.CENTER
            minHeight = dp(56)
            setPadding(dp(4), dp(7), dp(4), dp(7))
        }, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(this).apply {
            text = "التطبيقات المتاحة"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primary)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(0, dp(8), 0, dp(8))
        }, LinearLayout.LayoutParams(-1, -2))

        val grid = GridLayout(this).apply {
            columnCount = 2
            useDefaultMargins = false
        }
        addAppTile(grid, R.drawable.ic_app_phone, "الهاتف", Intent(Intent.ACTION_DIAL), surface, primary, secondary, border)
        val messaging = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)
        if (packageManager.resolveActivity(messaging, 0) == null) {
            messaging.action = Intent.ACTION_SENDTO
            messaging.data = Uri.parse("smsto:")
            messaging.categories.clear()
        }
        addAppTile(grid, R.drawable.ic_app_sms, "الرسائل", messaging, surface, primary, secondary, border)

        val whatsapp = listOf("com.whatsapp", "com.whatsapp.w4b")
            .firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
        if (whatsapp != null) {
            addAppTile(grid, R.drawable.ic_app_whatsapp, "واتساب", whatsapp, surface, primary, secondary, border)
        } else {
            addUnavailableTile(grid, R.drawable.ic_app_whatsapp, "واتساب غير مثبت", surface, primary, secondary, border)
        }

        CommitmentAppSlots.packagesInSlots(this).forEachIndexed { slot, packageName ->
            if (packageName == null) {
                addUnavailableTile(
                    grid, android.R.drawable.ic_menu_add, "الخانة ${slot + 1} فارغة",
                    surface, primary, secondary, border
                )
            } else {
                addCustomAppTile(grid, packageName, surface, primary, secondary, border)
            }
        }

        // Keep the timer and session status visible while allowing the app grid
        // to scroll on short screens and with larger accessibility font scales.
        val gridScroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            isVerticalScrollBarEnabled = false
        }
        gridScroll.addView(grid, android.view.ViewGroup.LayoutParams(-1, -2))
        root.addView(gridScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        ThemeMode.applySystemBarInsets(root)
        setContentView(root)
        // The system status bar and notification shade are intentionally not hidden.
    }

    private fun addAppTile(
        grid: GridLayout,
        iconRes: Int,
        label: String,
        intent: Intent,
        surface: Int,
        primary: Int,
        secondary: Int,
        border: Int
    ) {
        val tile = makeTile(grid, iconRes, label, surface, primary, secondary, border)
        tile.isEnabled = true
        tile.setOnClickListener {
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                Toast.makeText(this, "التطبيق غير متاح على هذا الهاتف.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun addCustomAppTile(
        grid: GridLayout,
        packageName: String,
        surface: Int,
        primary: Int,
        secondary: Int,
        border: Int
    ) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        } catch (_: Exception) {
            packageName
        }
        val icon = try {
            packageManager.getApplicationIcon(packageName)
        } catch (_: Exception) {
            getDrawable(android.R.drawable.sym_def_app_icon)
        } ?: return
        val tile = makeTile(grid, icon, label, surface, primary, secondary, border)
        tile.setOnClickListener {
            try {
                startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                Toast.makeText(this, "تعذر فتح التطبيق المحدد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun addUnavailableTile(
        grid: GridLayout,
        iconRes: Int,
        label: String,
        surface: Int,
        primary: Int,
        secondary: Int,
        border: Int
    ) {
        val tile = makeTile(grid, iconRes, label, surface, primary, secondary, border)
        tile.alpha = 0.55f
    }

    private fun makeTile(
        grid: GridLayout,
        iconRes: Int,
        label: String,
        surface: Int,
        primary: Int,
        secondary: Int,
        border: Int
    ): LinearLayout = makeTile(
        grid,
        getDrawable(iconRes) ?: getDrawable(android.R.drawable.sym_def_app_icon)!!,
        label,
        surface,
        primary,
        secondary,
        border
    )

    private fun makeTile(
        grid: GridLayout,
        icon: android.graphics.drawable.Drawable,
        label: String,
        surface: Int,
        primary: Int,
        secondary: Int,
        border: Int
    ): LinearLayout {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                FocusPalette.cardGradient(dark)
            ).apply {
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), FocusPalette.border(dark))
            }
            elevation = dp(3).toFloat()
            contentDescription = label
        }
        tile.addView(ImageView(this).apply {
            setImageDrawable(icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(10) })
        tile.addView(TextView(this).apply {
            text = label
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val lp = GridLayout.LayoutParams().apply {
            width = 0
            height = dp(84)
            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            setMargins(dp(4), dp(5), dp(4), dp(5))
        }
        grid.addView(tile, lp)
        return tile
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val KEY_ACTIVE_MODE = "active_session_mode"
        private const val KEY_SESSION_STARTED_AT = "session_start_at"
        private const val KEY_MODE = "focus_mode"
        private const val MODE_STUDY = "study"
        private const val MODE_STRICT = "strict"
        private const val KEY_DURATION = "session_duration_minutes"
        private const val KEY_DURATION_SECONDS = "session_duration_seconds"
    }
}
