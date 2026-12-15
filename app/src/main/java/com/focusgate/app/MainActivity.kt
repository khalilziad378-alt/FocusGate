package com.focusgate.app

import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private val selectedPackages = linkedSetOf<String>()
    private lateinit var listContainer: LinearLayout
    private lateinit var countLabel: TextView
    private lateinit var sessionLabel: TextView
    private lateinit var sessionButton: Button
    private var timer: CountDownTimer? = null
    private var remainingMs = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedPackages.addAll(prefs.getStringSet(KEY_ALLOWED, emptySet()) ?: emptySet())
        remainingMs = prefs.getLong(KEY_REMAINING, 0L)
        buildScreen()
        loadLaunchableApps()
        renderSession()
    }

    override fun onDestroy() {
        timer?.cancel()
        super.onDestroy()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(12))
            layoutParams = ViewGroup.LayoutParams(-1, -1)
        }
        root.addView(TextView(this).apply {
            text = "FocusGate"
            textSize = 27f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF17213A.toInt())
        })
        root.addView(TextView(this).apply {
            text = "اختر التطبيقات المسموح بها، ثم ابدأ جلسة تركيز."
            textSize = 15f
            setTextColor(0xFF596579.toInt())
            setPadding(0, dp(6), 0, dp(10))
        })
        countLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF355CDE.toInt())
            setPadding(0, 0, 0, dp(8))
        }
        root.addView(countLabel)

        sessionLabel = TextView(this).apply {
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF17213A.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(6))
        }
        root.addView(sessionLabel)
        sessionButton = Button(this)
        sessionButton.setOnClickListener { toggleSession() }
        root.addView(sessionButton, LinearLayout.LayoutParams(-1, dp(50)))

        val save = Button(this).apply {
            text = "حفظ التطبيقات المسموح بها"
            setOnClickListener { saveSelection() }
        }
        root.addView(save, LinearLayout.LayoutParams(-1, dp(48)))

        val scroll = ScrollView(this)
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listContainer)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        root.addView(TextView(this).apply {
            text = "ملاحظة: الجلسة مؤقت تركيز ولا تمنع التطبيقات الأخرى في هذه النسخة. يمكنك إيقافها في أي وقت."
            textSize = 12f
            setTextColor(0xFF8A4B10.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })
        setContentView(root)
    }

    @Suppress("DEPRECATION")
    private fun loadLaunchableApps() {
        listContainer.removeAllViews()
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }

        for (info in apps) {
            val pkg = info.activityInfo.packageName
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(7), 0, dp(7))
            }
            row.addView(ImageView(this).apply {
                setImageDrawable(info.loadIcon(packageManager))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dp(38), dp(38)))
            val label = TextView(this).apply {
                text = info.loadLabel(packageManager).toString()
                textSize = 15f
                setTextColor(0xFF20283A.toInt())
                setPadding(dp(10), 0, dp(4), 0)
            }
            row.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
            val check = CheckBox(this).apply {
                isChecked = selectedPackages.contains(pkg)
                contentDescription = "السماح بتطبيق ${label.text}"
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedPackages.add(pkg) else selectedPackages.remove(pkg)
                    updateCount()
                }
            }
            row.addView(check)
            row.setOnClickListener { check.isChecked = !check.isChecked }
            listContainer.addView(row)
            listContainer.addView(android.view.View(this).apply {
                setBackgroundColor(0xFFE8EBF1.toInt())
            }, LinearLayout.LayoutParams(-1, dp(1)))
        }
        updateCount()
    }

    private fun updateCount() {
        countLabel.text = "التطبيقات المختارة: ${selectedPackages.size}"
    }

    private fun saveSelection() {
        prefs.edit().putStringSet(KEY_ALLOWED, selectedPackages.toSet()).apply()
        Toast.makeText(this, "تم حفظ قائمة التطبيقات المسموح بها", Toast.LENGTH_SHORT).show()
    }

    private fun toggleSession() {
        if (timer != null) {
            timer?.cancel()
            timer = null
            remainingMs = 0L
            prefs.edit().remove(KEY_REMAINING).apply()
            renderSession()
            Toast.makeText(this, "تم إيقاف جلسة التركيز", Toast.LENGTH_SHORT).show()
            return
        }
        remainingMs = 25L * 60L * 1000L
        prefs.edit().putLong(KEY_REMAINING, remainingMs).apply()
        startTimer()
    }

    private fun startTimer() {
        timer?.cancel()
        timer = object : CountDownTimer(remainingMs, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                remainingMs = millisUntilFinished
                renderSession()
            }
            override fun onFinish() {
                timer = null
                remainingMs = 0L
                prefs.edit().remove(KEY_REMAINING).apply()
                renderSession()
                Toast.makeText(this@MainActivity, "انتهت جلسة التركيز", Toast.LENGTH_LONG).show()
            }
        }.start()
        renderSession()
    }

    private fun renderSession() {
        val active = timer != null
        sessionLabel.text = if (active) "الوقت المتبقي: ${formatTime(remainingMs)}" else "جلسة تركيز: 25 دقيقة"
        sessionButton.text = if (active) "إيقاف جلسة التركيز" else "ابدأ جلسة التركيز"
    }

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Locale.getDefault(), "%02d:%02d", total / 60L, total % 60L)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val KEY_ALLOWED = "allowed_packages"
        private const val KEY_REMAINING = "remaining_session_ms"
    }
}
