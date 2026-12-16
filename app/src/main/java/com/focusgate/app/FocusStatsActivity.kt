package com.focusgate.app

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class FocusStatsActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private var dark = true
    private val bg get() = FocusPalette.background(dark)
    private val surface get() = FocusPalette.surface(dark)
    private val primaryText get() = FocusPalette.primaryText(dark)
    private val secondaryText get() = FocusPalette.secondaryText(dark)
    private val accent get() = FocusPalette.accent(dark)
    private val border get() = FocusPalette.border(dark)

    override fun onCreate(savedInstanceState: Bundle?) {
        dark = ThemeMode.isDark(this)
        setTheme(ThemeMode.themeResourceId(dark))
        super.onCreate(savedInstanceState)
        ThemeMode.applyWindow(this, dark)
        prefs.edit().putBoolean("dark_theme", dark).apply()
        render()
    }

    override fun onResume() {
        super.onResume()
        dark = ThemeMode.isDark(this)
        ThemeMode.applyWindow(this, dark)
        prefs.edit().putBoolean("dark_theme", dark).apply()
        render()
    }

    private fun render() {
        val stats = FocusStatsManager.read(this)
        val completionRate = if (stats.sessionsStarted > 0) {
            ((stats.sessionsCompleted * 100f) / stats.sessionsStarted).toInt().coerceIn(0, 100)
        } else 0

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(22))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.backgroundGradient(dark))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.backgroundGradient(dark))
        }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content, LinearLayout.LayoutParams(-1, -2))

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "إحصائيات التركيز"
            textSize = 25f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(button("رجوع", false) { finish() })
        content.addView(header)
        content.addView(TextView(this).apply {
            text = "تابع انتظام جلساتك وتقدمك مع الوقت."
            textSize = 13f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, dp(15))
        })

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                FocusPalette.chartGradient(dark)
            ).apply { cornerRadius = dp(22).toFloat() }
        }
        hero.addView(TextView(this).apply {
            text = "مدة الجلسات المسجلة اليوم"
            textSize = 12f
            setTextColor(secondaryText)
        })
        hero.addView(TextView(this).apply {
            text = formatDuration(stats.todayElapsedSeconds)
            textSize = 32f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            setPadding(0, dp(6), 0, dp(3))
        })
        hero.addView(TextView(this).apply {
            text = stats.todaySessions.toString() + " جلسة بدأت اليوم"
            textSize = 12f
            setTextColor(secondaryText)
        })
        val heroLp = LinearLayout.LayoutParams(-1, -2)
        heroLp.bottomMargin = dp(16)
        content.addView(hero, heroLp)

        content.addView(section("ملخص الأداء"))
        val rowOne = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        rowOne.addView(metricTile(stats.sessionsStarted.toString(), "إجمالي الجلسات التي بدأت", accent), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(7) })
        rowOne.addView(metricTile(stats.sessionsCompleted.toString(), "جلسات اكتملت", FocusPalette.success(dark)), LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(rowOne)
        val rowTwo = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(7), 0, 0)
        }
        rowTwo.addView(metricTile(stats.sessionsStoppedEarly.toString(), "توقفت مبكرًا", FocusPalette.warning(dark)), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(7) })
        rowTwo.addView(metricTile(formatDuration(stats.totalElapsedSeconds), "إجمالي الوقت", primaryText), LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(rowTwo)

        val progressCard = card()
        progressCard.addView(TextView(this).apply {
            text = "معدل إكمال الجلسات"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        val progressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(7))
        }
        progressRow.addView(TextView(this).apply {
            text = completionRate.toString() + "%"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accent)
        }, LinearLayout.LayoutParams(dp(72), -2))
        progressRow.addView(TextView(this).apply {
            text = if (stats.sessionsStarted == 0) "ستظهر النسبة بعد تسجيل أول جلسة."
            else "من إجمالي الجلسات التي بدأت."
            textSize = 11f
            setTextColor(secondaryText)
        })
        progressCard.addView(progressRow)
        val progress = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            this.progress = completionRate
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(border)
            minimumHeight = dp(8)
        }
        progressCard.addView(progress, LinearLayout.LayoutParams(-1, dp(8)))
        content.addView(progressCard)

        val note = card()
        note.addView(TextView(this).apply {
            text = "كيف تُحسب الأرقام؟"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        note.addView(TextView(this).apply {
            text = "الإحصائيات محلية على جهازك. مدة الجلسة تشمل فترات الاستراحة في Pomodoro؛ لذلك فهي مدة الجلسة الكاملة وليست صافي وقت الدراسة. تُنسب الجلسة إلى يوم بدايتها حتى لو انتهت بعد منتصف الليل."
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(0, dp(6), 0, 0)
        })
        content.addView(note)

        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        setContentView(page)
    }

    private fun metricTile(number: String, label: String, tint: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(14))
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.cardGradient(dark)).apply {
            cornerRadius = dp(20).toFloat()
            setStroke(dp(1), border)
        }
        elevation = dp(3).toFloat()
        addView(View(this@FocusStatsActivity).apply {
            setBackgroundColor(tint)
        }, LinearLayout.LayoutParams(dp(28), dp(3)))
        addView(TextView(this@FocusStatsActivity).apply {
            text = number
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            setPadding(0, dp(7), 0, dp(2))
        })
        addView(TextView(this@FocusStatsActivity).apply {
            text = label
            textSize = 11f
            setTextColor(secondaryText)
        })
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
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (primary) FocusPalette.primaryButtonGradient(dark) else FocusPalette.secondaryButtonGradient(dark)
            ).apply {
                cornerRadius = dp(15).toFloat()
                setStroke(dp(1), if (primary) FocusPalette.primaryButton(dark) else border)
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
