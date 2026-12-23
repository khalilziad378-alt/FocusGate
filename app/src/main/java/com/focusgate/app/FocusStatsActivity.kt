package com.focusgate.app

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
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
        val finalizedSessions = stats.sessionsCompleted + stats.sessionsStoppedEarly
        val completionRate = if (finalizedSessions > 0) {
            ((stats.sessionsCompleted * 100f) / finalizedSessions).toInt().coerceIn(0, 100)
        } else 0
        val dailyStats = FocusStatsManager.readLastSevenDays(this)

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(22))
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

        val hasRecordedActivity = stats.sessionsStarted > 0 ||
            stats.totalElapsedSeconds > 0L || stats.todaySessions > 0 ||
            dailyStats.any { it.sessions > 0 || it.elapsedSeconds > 0L }
        if (!hasRecordedActivity) {
            val emptyState = card()
            emptyState.gravity = Gravity.CENTER
            emptyState.setPadding(dp(20), dp(24), dp(20), dp(24))
            emptyState.addView(android.widget.ImageView(this).apply {
                setImageResource(android.R.drawable.ic_menu_recent_history)
                imageTintList = android.content.res.ColorStateList.valueOf(accent)
                contentDescription = null
            }, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                gravity = Gravity.CENTER
                bottomMargin = dp(10)
            })
            emptyState.addView(TextView(this).apply {
                text = "لا توجد إحصائيات بعد"
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
                gravity = Gravity.CENTER
            })
            emptyState.addView(TextView(this).apply {
                text = "ستظهر هنا ملخصات الجلسات والرسوم بعد تسجيل أول جلسة."
                textSize = 13f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, dp(10))
            })
            emptyState.addView(TextView(this).apply {
                text = "يحتفظ FocusGate بإجماليات يومية ومجمعة فقط، وليس بسجل تفصيلي لكل جلسة."
                textSize = 11f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
            })
            val emptyStateHost = FrameLayout(this).apply {
                addView(
                    emptyState,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                )
            }
            content.addView(emptyStateHost, LinearLayout.LayoutParams(-1, 0, 1f))
            page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
            ThemeMode.applySystemBarInsets(page)
            setContentView(page)
            return
        }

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
            text = stats.todaySessions.toString() + " جلسة سُجلت اليوم"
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

        // Real seven-day history: each bar comes from sessions recorded on that date.
        val weeklyCard = card()
        weeklyCard.addView(TextView(this).apply {
            text = "نشاط آخر 7 أيام"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        weeklyCard.addView(TextView(this).apply {
            text = "مدة الجلسات المسجلة حسب يوم بدايتها"
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(3), 0, dp(3))
        })
        if (dailyStats.any { it.sessions > 0 }) {
            weeklyCard.addView(
                FocusWeeklyChartView(this, dailyStats, dark),
                LinearLayout.LayoutParams(-1, dp(132))
            )
            val weekLabels = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            dailyStats.forEachIndexed { index, day ->
                weekLabels.addView(TextView(this).apply {
                    text = day.dayLabel
                    textSize = 10f
                    gravity = Gravity.CENTER
                    setTextColor(if (index == dailyStats.lastIndex) FocusPalette.accentText(dark) else secondaryText)
                }, LinearLayout.LayoutParams(0, dp(22), 1f))
            }
            weeklyCard.addView(weekLabels)
        } else {
            weeklyCard.addView(TextView(this).apply {
                text = "ستظهر بيانات النشاط هنا بعد انتهاء أول جلسة."
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(secondaryText)
                setPadding(0, dp(24), 0, dp(24))
            })
        }
        content.addView(weeklyCard)

        val progressCard = card()
        progressCard.addView(TextView(this).apply {
            text = "معدل إكمال الجلسات"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        val completionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        completionRow.addView(
            FocusCompletionRingView(this, stats.sessionsCompleted, stats.sessionsStoppedEarly, dark),
            LinearLayout.LayoutParams(dp(112), dp(112))
        )
        val completionLegend = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        completionLegend.addView(TextView(this).apply {
            text = if (finalizedSessions > 0) "$completionRate%" else "لا توجد جلسات منتهية"
            textSize = if (finalizedSessions > 0) 23f else 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        completionLegend.addView(TextView(this).apply {
            text = "معدل الإكمال من $finalizedSessions جلسة انتهت"
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(2), 0, dp(8))
        })
        fun addLegend(color: Int, label: String, count: Int) {
            val legendRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(3), 0, dp(3))
            }
            legendRow.addView(View(this).apply {
                setBackground(GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                })
            }, LinearLayout.LayoutParams(dp(8), dp(8)))
            legendRow.addView(TextView(this).apply {
                text = "$label: $count"
                textSize = 11f
                setTextColor(secondaryText)
                setPadding(dp(7), 0, 0, 0)
            })
            completionLegend.addView(legendRow)
        }
        addLegend(FocusPalette.success(dark), "اكتملت", stats.sessionsCompleted)
        addLegend(FocusPalette.heroCoral(dark), "توقفت مبكرًا", stats.sessionsStoppedEarly)
        completionRow.addView(completionLegend, LinearLayout.LayoutParams(0, -2, 1f))
        progressCard.addView(completionRow)
        content.addView(progressCard)

        val historyCard = card()
        historyCard.addView(TextView(this).apply {
            text = "سجل الجلسات"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        historyCard.addView(TextView(this).apply {
            text = "يحتفظ FocusGate بملخصات مجمعة وإجماليات يومية فقط، ولا يخزن سجلًا تفصيليًا لكل جلسة. الأرقام والرسوم أعلاه مبنية على البيانات المحفوظة فعلًا."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, 0)
        })
        content.addView(historyCard)

        val note = card()
        note.addView(TextView(this).apply {
            text = "كيف تُحسب الأرقام؟"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        note.addView(TextView(this).apply {
            text = "الإحصائيات محلية على جهازك. مدة الجلسة تشمل فترات الاستراحة في Pomodoro؛ لذلك فهي مدة الجلسة الكاملة وليست صافي وقت الدراسة. تُنسب الجلسة إلى يوم بدايتها حتى لو انتهت بعد منتصف الليل."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(6), 0, 0)
        })
        content.addView(note)

        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        ThemeMode.applySystemBarInsets(page)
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
            textSize = 12f
            setTextColor(secondaryText)
        })
    }

    private fun section(text: String) = TextView(this).apply {
        this.text = text
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        setTextColor(FocusPalette.accentText(dark))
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

    private fun card() = FocusUiComponents.card(this, dark, cornerRadiusDp = 17, elevationDp = 0)

    private fun button(label: String, primary: Boolean, action: () -> Unit) =
        Button(this).apply {
            text = label
            textSize = 12f
            FocusUiComponents.styleButton(this@FocusStatsActivity, this, dark, primary, 10, 5)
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
