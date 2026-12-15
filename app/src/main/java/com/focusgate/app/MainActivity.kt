package com.focusgate.app

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.util.Locale

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private val selectedPackages = linkedSetOf<String>()
    private lateinit var listContainer: LinearLayout
    private lateinit var countLabel: TextView
    private lateinit var sessionLabel: TextView
    private lateinit var sessionButton: Button
    private lateinit var modeSpinner: Spinner
    private lateinit var durationSpinner: Spinner
    private lateinit var saveButton: Button
    private lateinit var modeInfo: TextView
    private var timer: CountDownTimer? = null
    private var remainingMs = 0L
    private var activeMode = MODE_STUDY

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedPackages.addAll(prefs.getStringSet(KEY_ALLOWED, emptySet()) ?: emptySet())
        remainingMs = prefs.getLong(KEY_REMAINING, 0L)
        activeMode = prefs.getString(KEY_MODE, MODE_STUDY) ?: MODE_STUDY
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
            setPadding(dp(16), dp(14), dp(16), dp(10))
            layoutParams = ViewGroup.LayoutParams(-1, -1)
        }
        root.addView(TextView(this).apply {
            text = "FocusGate"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF17213A.toInt())
        })
        root.addView(TextView(this).apply {
            text = "حدد وضع التركيز والتطبيقات المسموح بها قبل بدء الجلسة."
            textSize = 14f
            setTextColor(0xFF596579.toInt())
            setPadding(0, dp(5), 0, dp(8))
        })

        root.addView(sectionLabel("وضع التركيز"))
        modeSpinner = Spinner(this)
        val modes = listOf("وضع المذاكرة — تذكير ومؤقت", "الوضع الصارف — التزام أقوى داخل التطبيق", "الصرامة الشديدة — تتطلب إعداد إدارة الجهاز")
        modeSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, modes)
        modeSpinner.setSelection(modeIndex(activeMode))
        root.addView(modeSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        modeInfo = TextView(this).apply {
            textSize = 12f
            setTextColor(0xFF596579.toInt())
            setPadding(0, dp(4), 0, dp(8))
        }
        root.addView(modeInfo)
        modeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (timer == null) {
                    activeMode = when (position) {
                        1 -> MODE_DETERMINED
                        2 -> MODE_STRICT
                        else -> MODE_STUDY
                    }
                    prefs.edit().putString(KEY_MODE, activeMode).apply()
                    updateModeInfo()
                    renderSession()
                }
            }
        }

        root.addView(sectionLabel("مدة الجلسة"))
        durationSpinner = Spinner(this)
        durationSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("25 دقيقة", "45 دقيقة", "60 دقيقة", "90 دقيقة"))
        val savedDuration = prefs.getInt(KEY_DURATION, 25)
        durationSpinner.setSelection(listOf(25, 45, 60, 90).indexOf(savedDuration).coerceAtLeast(0))
        root.addView(durationSpinner, LinearLayout.LayoutParams(-1, dp(44)))

        countLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF355CDE.toInt())
            setPadding(0, dp(5), 0, dp(5))
        }
        root.addView(countLabel)
        sessionLabel = TextView(this).apply {
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF17213A.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(7), 0, dp(5))
        }
        root.addView(sessionLabel)
        sessionButton = Button(this)
        sessionButton.setOnClickListener { toggleSession() }
        root.addView(sessionButton, LinearLayout.LayoutParams(-1, dp(48)))

        saveButton = Button(this).apply {
            text = "حفظ التطبيقات المسموح بها"
            setOnClickListener { saveSelection() }
        }
        root.addView(saveButton, LinearLayout.LayoutParams(-1, dp(44)))

        val scroll = ScrollView(this)
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listContainer)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(TextView(this).apply {
            text = "تنبيه: هذه النسخة تنظم الجلسة والاختيارات فقط. حظر التطبيقات وإدارة الجهاز لم يُفعّلا بعد."
            textSize = 11f
            setTextColor(0xFF8A4B10.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        })
        setContentView(root)
        updateModeInfo()
    }

    private fun sectionLabel(value: String) = TextView(this).apply {
        text = value
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setTextColor(0xFF27344D.toInt())
    }

    private fun updateModeInfo() {
        modeInfo.text = when (activeMode) {
            MODE_DETERMINED -> "يمنع تعديل الاختيارات أثناء المؤقت، مع بقاء إمكانية إيقاف الجلسة."
            MODE_STRICT -> "غير مفعّل بعد: يحتاج إعداد Device Owner وتنفيذ واختبار سياسة السماح بالتطبيقات."
            else -> "مؤقت وتذكير بسيطان؛ يمكنك تعديل اختياراتك وإيقاف الجلسة."
        }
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
                setPadding(0, dp(5), 0, dp(5))
            }
            row.addView(ImageView(this).apply {
                setImageDrawable(info.loadIcon(packageManager))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dp(34), dp(34)))
            val label = TextView(this).apply {
                text = info.loadLabel(packageManager).toString()
                textSize = 14f
                setTextColor(0xFF20283A.toInt())
                setPadding(dp(8), 0, dp(4), 0)
            }
            row.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
            val check = CheckBox(this).apply {
                isChecked = selectedPackages.contains(pkg)
                contentDescription = "السماح بتطبيق ${label.text}"
                isEnabled = timer == null
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedPackages.add(pkg) else selectedPackages.remove(pkg)
                    updateCount()
                }
            }
            row.addView(check)
            row.setOnClickListener { if (timer == null) check.isChecked = !check.isChecked }
            listContainer.addView(row)
            listContainer.addView(View(this).apply { setBackgroundColor(0xFFE8EBF1.toInt()) },
                LinearLayout.LayoutParams(-1, dp(1)))
        }
        updateCount()
    }

    private fun updateCount() { countLabel.text = "التطبيقات المسموح بها: ${selectedPackages.size}" }

    private fun saveSelection() {
        if (timer != null) return
        prefs.edit().putStringSet(KEY_ALLOWED, selectedPackages.toSet()).apply()
        Toast.makeText(this, "تم حفظ قائمة التطبيقات", Toast.LENGTH_SHORT).show()
    }

    private fun toggleSession() {
        if (timer != null) {
            timer?.cancel()
            timer = null
            remainingMs = 0L
            prefs.edit().remove(KEY_REMAINING).apply()
            loadLaunchableApps()
            renderSession()
            Toast.makeText(this, "تم إيقاف الجلسة", Toast.LENGTH_SHORT).show()
            return
        }
        if (activeMode == MODE_STRICT) {
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            if (!dpm.isDeviceOwnerApp(packageName)) {
                Toast.makeText(this, "وضع الصرامة الشديدة غير متاح: لم يتم إعداد التطبيق كمالك للجهاز بعد.", Toast.LENGTH_LONG).show()
                return
            }
            Toast.makeText(this, "إدارة الجهاز موجودة، لكن سياسة الحظر لم تُنفّذ أو تُختبر بعد.", Toast.LENGTH_LONG).show()
            return
        }
        val minutes = listOf(25, 45, 60, 90)[durationSpinner.selectedItemPosition]
        prefs.edit().putInt(KEY_DURATION, minutes).apply()
        remainingMs = minutes * 60_000L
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
                loadLaunchableApps()
                renderSession()
                Toast.makeText(this@MainActivity, "انتهت جلسة التركيز", Toast.LENGTH_LONG).show()
            }
        }.start()
        renderSession()
    }

    private fun renderSession() {
        val active = timer != null
        val duration = prefs.getInt(KEY_DURATION, 25)
        sessionLabel.text = if (active) "الوقت المتبقي: ${formatTime(remainingMs)}" else "مدة الجلسة: ${duration} دقيقة"
        sessionButton.text = if (active) "إيقاف الجلسة" else "ابدأ جلسة التركيز"
        val editing = !active
        modeSpinner.isEnabled = editing
        durationSpinner.isEnabled = editing
        saveButton.isEnabled = editing
        if (::listContainer.isInitialized) {
            for (i in 0 until listContainer.childCount) {
                val child = listContainer.getChildAt(i)
                if (child is LinearLayout && child.childCount > 1 && child.getChildAt(1) is TextView) {
                    val checkbox = child.getChildAt(child.childCount - 1)
                    if (checkbox is CheckBox) checkbox.isEnabled = editing
                }
                child.isEnabled = editing
            }
        }
    }

    private fun modeIndex(mode: String) = when (mode) {
        MODE_DETERMINED -> 1
        MODE_STRICT -> 2
        else -> 0
    }

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Locale.getDefault(), "%02d:%02d", total / 60L, total % 60L)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val MODE_STUDY = "study"
        private const val MODE_DETERMINED = "determined"
        private const val MODE_STRICT = "strict"
        private const val KEY_ALLOWED = "allowed_packages"
        private const val KEY_REMAINING = "remaining_session_ms"
        private const val KEY_MODE = "focus_mode"
        private const val KEY_DURATION = "session_duration_minutes"
    }
}
