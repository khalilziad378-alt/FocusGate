package com.focusgate.app

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class FocusStatsActivity : Activity() {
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
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val stats = FocusStatsManager.read(this)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(18))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content, LinearLayout.LayoutParams(-1, -2))

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "إحصائيات التركيز"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(button("رجوع", false) { finish() })
        content.addView(header)

        content.addView(TextView(this).apply {
            text = "الأرقام محسوبة محليًا من جلسات FocusGate، ولا تتضمن الوقت الذي تقضيه داخل التطبيقات الأخرى خارج جلساتك."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(7), 0, dp(14))
        })

        val todayCard = card()
        todayCard.addView(section("اليوم"))
        todayCard.addView(value(stats.todaySessions.toString(), "جلسة بدأت اليوم"))
        todayCard.addView(value(formatDuration(stats.todayElapsedSeconds), "مدة الجلسات التي بدأت اليوم"))
        content.addView(todayCard)

        val totalCard = card()
        totalCard.addView(section("الإجمالي"))
        totalCard.addView(value(stats.sessionsStarted.toString(), "إجمالي الجلسات التي بدأت"))
        totalCard.addView(value(stats.sessionsCompleted.toString(), "جلسات اكتملت"))
        totalCard.addView(value(stats.sessionsStoppedEarly.toString(), "جلسات أُوقفت مبكرًا"))
        totalCard.addView(value(formatDuration(stats.totalElapsedSeconds), "إجمالي مدة الجلسات"))
        content.addView(totalCard)

        content.addView(TextView(this).apply {
            text = "ملاحظة: مدة الجلسة تشمل فترات الاستراحة في وضع Pomodoro؛ لذلك هي مدة الجلسة الكاملة وليست صافي وقت الدراسة. تُنسب الجلسة وإجمالي مدتها إلى يوم بدايتها حتى لو انتهت بعد منتصف الليل."
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(dp(3), dp(6), dp(3), dp(12))
        })

        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        setContentView(page)
    }

    private fun section(text: String) = TextView(this).apply {
        this.text = text
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        setTextColor(accent)
        setPadding(0, 0, 0, dp(7))
    }

    private fun value(number: String, label: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(7), 0, dp(7))
        addView(TextView(this@FocusStatsActivity).apply {
            text = number
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(dp(118), -2))
        addView(TextView(this@FocusStatsActivity).apply {
            text = label
            textSize = 13f
            setTextColor(secondaryText)
        })
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(14), dp(15), dp(14))
        background = GradientDrawable().apply {
            setColor(surface)
            cornerRadius = dp(17).toFloat()
            setStroke(dp(1), border)
        }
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
            background = GradientDrawable().apply {
                setColor(if (primary) accent else surface)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (primary) accent else border)
            }
            stateListAnimator = null
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener { action() }
        }

    private fun formatDuration(seconds: Long): String {
        val totalMinutes = seconds.coerceAtLeast(0L) / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0) hours.toString() + " س " + minutes.toString() + " د"
        else minutes.toString() + " دقيقة"
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
