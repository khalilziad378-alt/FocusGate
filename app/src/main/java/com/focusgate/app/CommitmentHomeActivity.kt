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
import android.widget.LinearLayout
import android.widget.TextView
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
    private lateinit var timerRing: FocusTimerRingView
    private var dark = false

    private val refresh = object : Runnable {
        override fun run() {
            if (!isCommitmentActive()) {
                finish()
                return
            }
            val remaining = (prefs.getLong(KEY_END_AT, 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
            timerText.text = SessionDuration.formatCountdown(remaining)
            val planned = prefs.getInt(
                KEY_DURATION_SECONDS,
                prefs.getInt(KEY_DURATION, 25) * 60
            ).coerceAtLeast(1) * 1000L
            timerRing.progress = (remaining.toFloat() / planned.toFloat()).coerceIn(0f, 1f)
            phaseText.text = if (remaining > 0L) "الالتزام مستمر · التطبيقات الأساسية فقط" else "انتهى الوقت"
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
        return mode == MODE_STRICT && prefs.getLong(KEY_END_AT, 0L) > 0L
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

        root.addView(TextView(this).apply {
            text = "FocusGate"
            textSize = 27f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primary)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(42)))

        root.addView(TextView(this).apply {
            text = "وضع الالتزام"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accent)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(30)))

        timerRing = FocusTimerRingView(this)
        val timerFrame = android.widget.FrameLayout(this).apply {
            addView(timerRing, android.widget.FrameLayout.LayoutParams(dp(244), dp(244), Gravity.CENTER))
            timerText = TextView(this@CommitmentHomeActivity).apply {
                text = "--:--"
                textSize = 34f
                setTypeface(null, Typeface.BOLD)
                setTextColor(0xFFF4F7FF.toInt())
                gravity = Gravity.CENTER
                includeFontPadding = false
            }
            addView(timerText, android.widget.FrameLayout.LayoutParams(dp(190), dp(100), Gravity.CENTER))
        }
        root.addView(timerFrame, LinearLayout.LayoutParams(-1, dp(252)))

        phaseText = TextView(this).apply {
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accent)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(5), dp(14), dp(5))
            this.background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(FocusPalette.accentSurface(dark), FocusPalette.surface(dark))
            ).apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), border)
            }
        }
        root.addView(phaseText, LinearLayout.LayoutParams(-1, dp(34)))

        root.addView(TextView(this).apply {
            text = "التطبيقات المتاحة"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primary)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        }, LinearLayout.LayoutParams(-1, dp(42)))

        val grid = GridLayout(this).apply {
            columnCount = 2
            useDefaultMargins = false
        }
        addAppTile(grid, "📞", "الهاتف", Intent(Intent.ACTION_DIAL), surface, primary, secondary, border)
        val messaging = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)
        if (packageManager.resolveActivity(messaging, 0) == null) {
            messaging.action = Intent.ACTION_SENDTO
            messaging.data = Uri.parse("smsto:")
            messaging.categories.clear()
        }
        addAppTile(grid, "✉️", "الرسائل", messaging, surface, primary, secondary, border)

        val whatsapp = listOf("com.whatsapp", "com.whatsapp.w4b")
            .firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
        if (whatsapp != null) {
            addAppTile(grid, "💬", "واتساب", whatsapp, surface, primary, secondary, border)
        } else {
            addUnavailableTile(grid, "💬", "واتساب غير مثبت", surface, primary, secondary, border)
        }

        addAppTile(
            grid,
            "🗺️",
            "الخرائط",
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=")),
            surface,
            primary,
            secondary,
            border
        )

        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))


        setContentView(root)
        // The system status bar and notification shade are intentionally not hidden.
    }

    private fun addAppTile(
        grid: GridLayout,
        emoji: String,
        label: String,
        intent: Intent,
        surface: Int,
        primary: Int,
        secondary: Int,
        border: Int
    ) {
        val tile = makeTile(grid, emoji, label, surface, primary, secondary, border)
        tile.isEnabled = true
        tile.setOnClickListener {
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                Toast.makeText(this, "التطبيق غير متاح على هذا الهاتف.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun addUnavailableTile(
        grid: GridLayout,
        emoji: String,
        label: String,
        surface: Int,
        primary: Int,
        secondary: Int,
        border: Int
    ) {
        val tile = makeTile(grid, emoji, label, surface, primary, secondary, border)
        tile.alpha = 0.55f
    }

    private fun makeTile(
        grid: GridLayout,
        emoji: String,
        label: String,
        surface: Int,
        primary: Int,
        secondary: Int,
        border: Int
    ): LinearLayout {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(12), dp(8), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                FocusPalette.cardGradient(dark)
            ).apply {
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), border)
            }
            elevation = dp(5).toFloat()
        }
        val iconOrb = android.widget.FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(FocusPalette.accentSurface(dark), FocusPalette.cardGradient(dark)[1])
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(1), border)
            }
            elevation = dp(3).toFloat()
            addView(TextView(this@CommitmentHomeActivity).apply {
                text = emoji
                textSize = 26f
                gravity = Gravity.CENTER
            }, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        tile.addView(iconOrb, LinearLayout.LayoutParams(dp(56), dp(56)))
        tile.addView(TextView(this).apply {
            text = label
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primary)
            gravity = Gravity.CENTER
            setPadding(0, dp(7), 0, 0)
        }, LinearLayout.LayoutParams(-1, dp(30)))
        val lp = GridLayout.LayoutParams().apply {
            width = 0
            height = dp(120)
            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            setMargins(dp(5), dp(5), dp(5), dp(5))
        }
        grid.addView(tile, lp)
        return tile
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val KEY_END_AT = "session_end_at"
        private const val KEY_ACTIVE_MODE = "active_session_mode"
        private const val KEY_MODE = "focus_mode"
        private const val MODE_STUDY = "study"
        private const val MODE_STRICT = "strict"
        private const val KEY_DURATION = "session_duration_minutes"
        private const val KEY_DURATION_SECONDS = "session_duration_seconds"
    }
}
