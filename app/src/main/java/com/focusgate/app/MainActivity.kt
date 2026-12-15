package com.focusgate.app

import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private val selectedPackages = linkedSetOf<String>()
    private lateinit var listContainer: LinearLayout
    private lateinit var countLabel: TextView
    private val checks = mutableListOf<CheckBox>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedPackages.addAll(prefs.getStringSet(KEY_ALLOWED, emptySet()) ?: emptySet())
        buildScreen()
        loadLaunchableApps()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(12))
            layoutParams = ViewGroup.LayoutParams(-1, -1)
        }

        val title = TextView(this).apply {
            text = "FocusGate"
            textSize = 27f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF17213A.toInt())
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "اختر التطبيقات التي تريد السماح بها أثناء وضع التركيز."
            textSize = 15f
            setTextColor(0xFF596579.toInt())
            setPadding(0, dp(6), 0, dp(12))
        }
        root.addView(subtitle)

        countLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF355CDE.toInt())
            setPadding(0, 0, 0, dp(8))
        }
        root.addView(countLabel)

        val scroll = ScrollView(this)
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listContainer)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val save = Button(this).apply {
            text = "حفظ التطبيقات المسموح بها"
            setOnClickListener { saveSelection() }
        }
        root.addView(save, LinearLayout.LayoutParams(-1, dp(52)))

        val note = TextView(this).apply {
            text = "نسخة تجريبية: تحفظ الاختيارات فقط، ولا تمنع تشغيل التطبيقات الأخرى بعد."
            textSize = 12f
            setTextColor(0xFF8A4B10.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(note)
        setContentView(root)
    }

    @Suppress("DEPRECATION")
    private fun loadLaunchableApps() {
        listContainer.removeAllViews()
        checks.clear()
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }

        if (apps.isEmpty()) {
            val empty = TextView(this).apply { text = "لم يتم العثور على تطبيقات قابلة للتشغيل."; textSize = 16f }
            listContainer.addView(empty)
        }

        for (resolveInfo in apps) {
            val pkg = resolveInfo.activityInfo.packageName
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(7), 0, dp(7))
            }
            val icon = ImageView(this).apply {
                setImageDrawable(resolveInfo.loadIcon(packageManager))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            row.addView(icon, LinearLayout.LayoutParams(dp(38), dp(38)))

            val label = TextView(this).apply {
                text = resolveInfo.loadLabel(packageManager).toString()
                textSize = 15f
                setTextColor(0xFF20283A.toInt())
                setPadding(dp(10), 0, dp(4), 0)
            }
            row.addView(label, LinearLayout.LayoutParams(0, -2, 1f))

            val check = CheckBox(this).apply {
                isChecked = selectedPackages.contains(pkg)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedPackages.add(pkg) else selectedPackages.remove(pkg)
                    updateCount()
                }
                contentDescription = "السماح بتطبيق ${label.text}"
            }
            checks.add(check)
            row.addView(check)
            row.setOnClickListener { check.isChecked = !check.isChecked }
            listContainer.addView(row)
            val divider = android.view.View(this).apply { setBackgroundColor(0xFFE8EBF1.toInt()) }
            listContainer.addView(divider, LinearLayout.LayoutParams(-1, dp(1)))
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object { private const val KEY_ALLOWED = "allowed_packages" }
}
