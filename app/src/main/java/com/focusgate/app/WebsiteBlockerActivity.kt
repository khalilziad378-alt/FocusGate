package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class WebsiteBlockerActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private var dark = true
    private val bg get() = if (dark) 0xFF101827.toInt() else 0xFFF3F6FC.toInt()
    private val surface get() = if (dark) 0xFF1D293B.toInt() else 0xFFFFFFFF.toInt()
    private val primaryText get() = if (dark) 0xFFF2F5FA.toInt() else 0xFF17213A.toInt()
    private val secondaryText get() = if (dark) 0xFFB2BED0.toInt() else 0xFF596579.toInt()
    private val accent get() = if (dark) 0xFF91ACFF.toInt() else 0xFF355CDE.toInt()
    private val border get() = if (dark) 0xFF344258.toInt() else 0xFFE3E9F2.toInt()
    private lateinit var domainInput: EditText
    private lateinit var listContainer: LinearLayout
    private lateinit var statusLabel: TextView
    private lateinit var toggleButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dark = prefs.getBoolean("dark_theme", true)
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        if (::statusLabel.isInitialized) refreshList()
    }

    private fun buildScreen() {
        val scrollPage = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(bg) }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scrollPage.addView(content, android.view.ViewGroup.LayoutParams(-1, -2))

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "حظر المواقع"
            textSize = 25f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val back = Button(this).apply { styleButton(this, false); text = "رجوع"; setOnClickListener { finish() } }
        header.addView(back)
        content.addView(header)

        content.addView(TextView(this).apply {
            text = "أضف اسم النطاق الذي تريد منعه، مثل example.com. سيشمل الحظر النطاقات الفرعية أيضًا."
            textSize = 13f
            setTextColor(secondaryText)
            setPadding(0, dp(7), 0, dp(14))
        })

        val statusCard = card()
        statusLabel = TextView(this).apply { textSize = 14f; setTextColor(primaryText) }
        statusCard.addView(statusLabel)
        toggleButton = Button(this).apply {
            styleButton(this, true)
            setOnClickListener { toggleVpn() }
        }
        statusCard.addView(toggleButton, matchHeight(50))
        content.addView(statusCard)

        val entryCard = card()
        entryCard.addView(TextView(this).apply {
            text = "إضافة موقع"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        domainInput = EditText(this).apply {
            hint = "example.com أو https://example.com/path"
            textSize = 14f
            isSingleLine = true
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = fieldBackground()
            setSelectAllOnFocus(false)
        }
        entryCard.addView(domainInput, matchHeight(48))
        val addButton = Button(this).apply {
            styleButton(this, false)
            text = "إضافة إلى قائمة الحظر"
            setOnClickListener { addDomain() }
        }
        entryCard.addView(addButton, matchHeight(46))
        content.addView(entryCard)

        val listCard = card()
        listCard.addView(TextView(this).apply {
            text = "المواقع المحظورة"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            setPadding(0, 0, 0, dp(8))
        })
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listCard.addView(listContainer)
        content.addView(listCard)

        content.addView(TextView(this).apply {
            text = "الخصوصية والحدود: يعمل الحظر محليًا على الجهاز عبر VPN من Android. تُرسل طلبات DNS غير المحظورة فقط إلى Cloudflare (1.1.1.1)، ولا يقرأ التطبيق محتوى الصفحات أو يسجل سجل التصفح. قد تتجاوز بعض المتصفحات أو التطبيقات الحظر عند استخدام DNS مشفّر خاص بها (مثل DNS-over-HTTPS) أو الاتصال بعنوان IP مباشر. قد تحتاج إلى تعطيل وضع DNS الخاص الصارم في Android حتى تصل طلبات DNS إلى عامل التصفية. ولتصفح المواقع المسموح بها أثناء جلسة التركيز، أضف المتصفح إلى قائمة التطبيقات المسموح بها في الشاشة الرئيسية."
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(dp(2), dp(5), dp(2), dp(12))
        })

        setContentView(scrollPage)
        refreshList()
    }

    private fun addDomain() {
        val normalized = BlockedDomain.normalize(domainInput.text.toString())
        if (normalized == null) {
            domainInput.error = "أدخل اسم نطاق صحيحًا مثل example.com"
            return
        }
        val domains = getDomains().toMutableSet()
        if (!domains.add(normalized)) {
            Toast.makeText(this, "هذا الموقع موجود بالفعل", Toast.LENGTH_SHORT).show()
            return
        }
        prefs.edit().putStringSet(KEY_BLOCKED_DOMAINS, domains).apply()
        domainInput.text?.clear()
        refreshList()
        Toast.makeText(this, "تمت إضافة $normalized إلى قائمة الحظر", Toast.LENGTH_SHORT).show()
        if (!prefs.getBoolean(KEY_VPN_ACTIVE, false)) {
            AlertDialog.Builder(this)
                .setTitle("تفعيل حظر المواقع")
                .setMessage("حتى يبدأ منع هذا الموقع، يحتاج FocusGate إلى موافقتك على اتصال VPN محلي. ستُرسل طلبات DNS غير المحظورة إلى Cloudflare (1.1.1.1)، ولن يقرأ التطبيق محتوى صفحات الويب.")
                .setPositiveButton("متابعة وتفعيل") { _, _ -> requestVpnStart() }
                .setNegativeButton("لاحقًا", null)
                .show()
        }
    }

    private fun removeDomain(domain: String) {
        val domains = getDomains().toMutableSet()
        domains.remove(domain)
        prefs.edit().putStringSet(KEY_BLOCKED_DOMAINS, domains).apply()
        if (domains.isEmpty() && prefs.getBoolean(KEY_VPN_ACTIVE, false)) {
            startService(Intent(this, VpnDnsBlockService::class.java).setAction(VpnDnsBlockService.ACTION_STOP))
            statusLabel.postDelayed({ refreshList() }, 350)
        } else {
            refreshList()
        }
    }

    private fun getDomains(): Set<String> =
        prefs.getStringSet(KEY_BLOCKED_DOMAINS, emptySet())?.toSet() ?: emptySet()

    private fun toggleVpn() {
        if (prefs.getBoolean(KEY_VPN_ACTIVE, false)) {
            startService(Intent(this, VpnDnsBlockService::class.java).setAction(VpnDnsBlockService.ACTION_STOP))
            statusLabel.postDelayed({ refreshList() }, 350)
            return
        }
        if (getDomains().isEmpty()) {
            Toast.makeText(this, "أضف موقعًا واحدًا على الأقل أولًا", Toast.LENGTH_LONG).show()
            return
        }
        requestVpnStart()
    }

    private fun requestVpnStart() {
        val approval = VpnService.prepare(this)
        if (approval != null) {
            startActivityForResult(approval, REQUEST_VPN_PERMISSION)
        } else {
            startDnsVpn()
        }
    }

    @Deprecated("Handled for Android VPN consent activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_VPN_PERMISSION) {
            if (resultCode == RESULT_OK) startDnsVpn()
            else Toast.makeText(this, "لم يتم منح إذن VPN؛ لم يبدأ حظر المواقع.", Toast.LENGTH_LONG).show()
            refreshList()
        }
    }

    private fun startDnsVpn() {
        val intent = Intent(this, VpnDnsBlockService::class.java).setAction(VpnDnsBlockService.ACTION_START)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            Toast.makeText(this, "جارٍ تشغيل حظر المواقع…", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "تعذر بدء خدمة حظر المواقع. تحقق من عدم تشغيل VPN آخر.", Toast.LENGTH_LONG).show()
        }
        statusLabel.postDelayed({ refreshList() }, 700)
    }

    private fun refreshList() {
        if (!::listContainer.isInitialized) return
        val domains = getDomains().sorted()
        val active = prefs.getBoolean(KEY_VPN_ACTIVE, false)
        statusLabel.text = if (active) {
            "الحالة: حظر المواقع مفعّل"
        } else {
            "الحالة: الحظر متوقف"
        }
        toggleButton.text = if (active) "إيقاف حظر المواقع" else "تفعيل حظر المواقع"
        toggleButton.isEnabled = active || domains.isNotEmpty()

        listContainer.removeAllViews()
        if (domains.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = "لم تضف أي مواقع بعد."
                textSize = 13f
                setTextColor(secondaryText)
                gravity = Gravity.CENTER
                setPadding(0, dp(15), 0, dp(15))
            })
        }
        domains.forEach { domain ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(6), dp(4), dp(6))
                background = rounded(surface, border)
            }
            row.addView(TextView(this).apply {
                text = domain
                textSize = 14f
                setTextColor(primaryText)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Button(this).apply {
                styleButton(this, false)
                text = "حذف"
                textSize = 12f
                setOnClickListener { removeDomain(domain) }
            })
            val params = LinearLayout.LayoutParams(-1, -2)
            params.bottomMargin = dp(6)
            listContainer.addView(row, params)
        }
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(14), dp(15), dp(14))
        background = rounded(surface, border)
        elevation = dp(1).toFloat()
        val params = LinearLayout.LayoutParams(-1, -2)
        params.bottomMargin = dp(12)
        layoutParams = params
    }

    private fun styleButton(button: Button, primary: Boolean) {
        button.apply {
            isAllCaps = false
            setTextColor(if (primary) 0xFFFFFFFF.toInt() else accent)
            background = rounded(if (primary) accent else surface, if (primary) accent else border)
            stateListAnimator = null
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }
    }

    private fun fieldBackground() = rounded(surface, border)

    private fun rounded(color: Int, stroke: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(15).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun matchHeight(height: Int) = LinearLayout.LayoutParams(-1, dp(height))
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREFS_NAME = "focusgate_settings"
        private const val KEY_BLOCKED_DOMAINS = "blocked_sites"
        private const val KEY_VPN_ACTIVE = "site_vpn_active"
        private const val REQUEST_VPN_PERMISSION = 5200
    }
}
