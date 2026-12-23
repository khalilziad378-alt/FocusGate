package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class WebsiteBlockerActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private var dark = true
    private val bg get() = FocusPalette.background(dark)
    private val surface get() = FocusPalette.surface(dark)
    private val primaryText get() = FocusPalette.primaryText(dark)
    private val secondaryText get() = FocusPalette.secondaryText(dark)
    private val accent get() = FocusPalette.accent(dark)
    private val border get() = FocusPalette.border(dark)
    private lateinit var domainInput: EditText
    private lateinit var listContainer: LinearLayout
    private lateinit var statusLabel: TextView
    private lateinit var diagnosticLabel: TextView
    private lateinit var countLabel: TextView
    private lateinit var toggleButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        dark = ThemeMode.isDark(this)
        setTheme(ThemeMode.themeResourceId(dark))
        super.onCreate(savedInstanceState)
        ThemeMode.applyWindow(this, dark)
        prefs.edit().putBoolean("dark_theme", dark).apply()
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        val systemDark = ThemeMode.isDark(this)
        val themeChanged = systemDark != dark
        dark = systemDark
        ThemeMode.applyWindow(this, dark)
        prefs.edit().putBoolean("dark_theme", dark).apply()
        if (themeChanged) buildScreen()
        if (::statusLabel.isInitialized) refreshList()
    }

    private fun buildScreen() {
        val scrollPage = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, FocusPalette.backgroundGradient(dark))
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(22))
        }
        scrollPage.addView(content, android.view.ViewGroup.LayoutParams(-1, -2))

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "حظر المواقع"
            textSize = 25f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(Button(this).apply {
            styleButton(this, false)
            text = "رجوع"
            setOnClickListener { finish() }
        })
        content.addView(header)
        content.addView(TextView(this).apply {
            text = "أدر المواقع التي تريد إبعادها عن جلسات التركيز."
            textSize = 13f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, dp(15))
        })

        val statusCard = card()
        val statusTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusLabel = TextView(this).apply {
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }
        statusTop.addView(statusLabel, LinearLayout.LayoutParams(0, -2, 1f))
        countLabel = TextView(this).apply {
            textSize = 11f
            setTextColor(FocusPalette.accentText(dark))
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = rounded(FocusPalette.accentSurface(dark), accent)
        }
        statusTop.addView(countLabel)
        statusCard.addView(statusTop)
        statusCard.addView(TextView(this).apply {
            text = "يعمل الحظر عبر VPN محلي على طلبات DNS القياسية، وليس على محتوى صفحات الويب."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(6), 0, dp(5))
        })
        diagnosticLabel = TextView(this).apply {
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, 0, 0, dp(10))
        }
        statusCard.addView(diagnosticLabel)
        toggleButton = Button(this).apply {
            styleButton(this, true)
            setOnClickListener { toggleVpn() }
        }
        statusCard.addView(toggleButton, matchHeight(48))
        statusCard.addView(Button(this).apply {
            styleButton(this, false)
            text = "اختبار الحظر الآن"
            setOnClickListener { testBlockedDomain() }
        }, matchHeight(48))
        content.addView(statusCard)

        val entryCard = card()
        entryCard.addView(TextView(this).apply {
            text = "إضافة موقع"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        entryCard.addView(TextView(this).apply {
            text = "اكتب النطاق الأساسي مثل example.com؛ سيشمل الحظر نطاقاته الفرعية."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, dp(8))
        })
        domainInput = EditText(this).apply {
            hint = "example.com"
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
            styleButton(this, true)
            text = "إضافة إلى قائمة الحظر"
            setOnClickListener { addDomain() }
        }
        entryCard.addView(addButton, matchHeight(48))
        val entryLp = LinearLayout.LayoutParams(-1, -2)
        entryLp.topMargin = dp(2)
        content.addView(entryCard, entryLp)

        val listCard = card()
        val listHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        listHeader.addView(TextView(this).apply {
            text = "قائمة المواقع"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        listHeader.addView(TextView(this).apply {
            text = "يمكنك حذف أي نطاق لاحقًا"
            textSize = 11f
            setTextColor(secondaryText)
        })
        listCard.addView(listHeader)
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        listCard.addView(listContainer)
        content.addView(listCard)

        val privacyCard = card()
        privacyCard.addView(TextView(this).apply {
            text = "تفاصيل الخصوصية وحدود الحظر"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        })
        privacyCard.addView(TextView(this).apply {
            text = "يعتمد الحظر على طلبات DNS عبر VPN محلي؛ لا يفحص محتوى HTTPS ولا يضمن حجب كل اتصال."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, dp(8))
        })
        val privacyDetails = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        privacyDetails.addView(TextView(this).apply {
            text = "تُرسل استعلامات DNS العادية غير المحظورة إلى Cloudflare (1.1.1.1). ويُسقط النفق الاتصالات المباشرة إلى عناوين ثابتة لخوادم DNS عامة شائعة من Cloudflare وGoogle وQuad9 وAdGuard وOpenDNS وCleanBrowsing، بما يشمل بعض اتصالات DoT وDoH. لا يقرأ التطبيق محتوى الصفحات ولا يسجل أسماء النطاقات المطلوبة. هذه القائمة ليست شاملة؛ قد تتجاوزها خوادم مخصصة أو غير مدرجة أو VPN أو اتصال مباشر بعنوان IP."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(5), 0, 0)
        })
        privacyDetails.addView(TextView(this).apply {
            text = "لأفضل تغطية، أوقف DNS الخاص في Android وخيار Secure DNS داخل المتصفح قبل الجلسة. ملاحظة: عناوين خوادم DNS نفسها تُوجَّه إلى النفق ويُسقط اتصالها؛ قد تتعطل خدمة أخرى تستخدم عنوان IP نفسه. لا يستطيع هذا الأسلوب ضمان منع كل DoH أو كل اتصال مشفّر."
            textSize = 12f
            setTextColor(secondaryText)
            setPadding(0, dp(8), 0, dp(6))
        })
        privacyDetails.addView(Button(this).apply {
            styleButton(this, false)
            text = "فتح إعدادات الشبكة وDNS الخاص"
            textSize = 12f
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
        }, matchHeight(48))
        val privacyToggle = Button(this).apply {
            styleButton(this, false)
            text = "عرض تفاصيل الخصوصية وحدود الحظر"
            contentDescription = text
            setOnClickListener {
                val expanded = privacyDetails.visibility != android.view.View.VISIBLE
                privacyDetails.visibility = if (expanded) android.view.View.VISIBLE else android.view.View.GONE
                text = if (expanded) "إخفاء التفاصيل" else "عرض تفاصيل الخصوصية وحدود الحظر"
                contentDescription = text
            }
        }
        privacyCard.addView(privacyToggle, matchHeight(48))
        privacyCard.addView(privacyDetails)
        content.addView(privacyCard)

        ThemeMode.applySystemBarInsets(scrollPage)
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
        if (!FocusServiceReadiness.isVpnReady(this)) {
            AlertDialog.Builder(this)
                .setTitle("تفعيل حظر المواقع")
                .setMessage("حتى يبدأ منع هذا الموقع، يحتاج FocusGate إلى موافقتك على اتصال VPN محلي لتصفية طلبات DNS. سيُرسل DNS العادي غير المحظور إلى Cloudflare (1.1.1.1)، ولن يقرأ التطبيق محتوى صفحات الويب. يظل الحظر محدودًا بآلية DNS وعناوين الخوادم المعروفة.")
                .setPositiveButton("متابعة وتفعيل") { _, _ -> requestVpnStart() }
                .setNegativeButton("لاحقًا", null)
                .show()
        }
    }

    private fun removeDomain(domain: String) {
        val domains = getDomains().toMutableSet()
        domains.remove(domain)
        prefs.edit().putStringSet(KEY_BLOCKED_DOMAINS, domains).apply()
        if (domains.isEmpty()) {
            // Stop a stale or disconnected VPN service as well as a ready one.
            // Readiness is an enforcement signal, not a lifecycle ownership flag.
            stopService(Intent(this, VpnDnsBlockService::class.java))
            FocusServiceReadiness.markVpnStopped(this)
            statusLabel.postDelayed({ refreshList() }, 350)
        } else {
            refreshList()
        }
    }

    private fun getDomains(): Set<String> =
        prefs.getStringSet(KEY_BLOCKED_DOMAINS, emptySet())?.toSet() ?: emptySet()

    private fun testBlockedDomain() {
        if (!FocusRuntimeManager.isEnabled(this)) {
            Toast.makeText(this, "شغّل خدمات FocusGate أولًا.", Toast.LENGTH_LONG).show()
            return
        }
        if (!FocusServiceReadiness.isVpnReady(this)) {
            Toast.makeText(this, "خدمة VPN غير متصلة حاليًا. فعّل النفق وانتظر تأكيد جاهزيته قبل الاختبار.", Toast.LENGTH_LONG).show()
            return
        }
        val domain = getDomains().sorted().firstOrNull()
        if (domain == null) {
            Toast.makeText(this, "أضف موقعًا إلى القائمة أولًا.", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "جارٍ اختبار $domain عبر نفق FocusGate…", Toast.LENGTH_SHORT).show()
        val blockedCountBefore = prefs.getInt(KEY_DNS_BLOCKED, 0)
        Thread({
            val message = try {
                val transactionId = System.nanoTime().toInt() and 0xFFFF
                val bytes = ByteArrayOutputStream()
                val data = DataOutputStream(bytes)
                data.writeShort(transactionId)
                data.writeShort(0x0100)
                data.writeShort(1)
                data.writeShort(0)
                data.writeShort(0)
                data.writeShort(0)
                domain.split('.').forEach { label ->
                    val labelBytes = label.toByteArray(Charsets.US_ASCII)
                    data.writeByte(labelBytes.size)
                    data.write(labelBytes)
                }
                data.writeByte(0)
                data.writeShort(1)
                data.writeShort(1)
                val query = bytes.toByteArray()
                DatagramSocket().use { socket ->
                    socket.soTimeout = 5_000
                    socket.send(
                        DatagramPacket(
                            query,
                            query.size,
                            InetAddress.getByName("10.89.0.1"),
                            53
                        )
                    )
                    val responseBytes = ByteArray(2_048)
                    val response = DatagramPacket(responseBytes, responseBytes.size)
                    socket.receive(response)
                    if (response.length < 12) {
                        "وصل رد DNS غير مكتمل."
                    } else {
                        val responseId = ((response.data[0].toInt() and 0xFF) shl 8) or
                            (response.data[1].toInt() and 0xFF)
                        val responseCode = response.data[3].toInt() and 0x0F
                        val isResponse = (response.data[2].toInt() and 0x80) != 0
                        if (responseId != transactionId || !isResponse) {
                            "وصل رد DNS، لكن تعذر التحقق من هويته."
                        } else when (responseCode) {
                            3 -> {
                                val blockedCountAfter = prefs.getInt(KEY_DNS_BLOCKED, 0)
                                if (DnsBlockProbePolicy.confirmsLocalBlock(
                                        responseCode,
                                        blockedCountBefore,
                                        blockedCountAfter
                                    )
                                ) {
                                    "نجح الاختبار: أكد عدّاد النفق أن FocusGate حظر الطلب."
                                } else {
                                    "وصل NXDOMAIN، لكن لم يزد عدّاد الحظر؛ قد يكون النطاق غير موجود أصلًا، ولم نثبت أن FocusGate منعه."
                                }
                            }
                            0 -> "وصل الطلب، لكن $domain لم يُحظر. راجع النطاق المحفوظ."
                            else -> "وصل رد DNS برمز $responseCode؛ لم نثبت نجاح الحظر."
                        }
                    }
                }
            } catch (_: java.net.SocketTimeoutException) {
                "لم يصل رد من DNS المحلي خلال 5 ثوانٍ. المشكلة في مسار النفق أو خدمة DNS."
            } catch (error: Exception) {
                "تعذر الاختبار: ${error.javaClass.simpleName}."
            }
            runOnUiThread {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                refreshList()
            }
        }, "FocusGate-DNS-Test").start()
    }

    private fun toggleVpn() {
        if (FocusServiceReadiness.isVpnReady(this)) {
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
        if (!FocusRuntimeManager.isEnabled(this)) {
            Toast.makeText(this, "شغّل خدمات FocusGate من الإعدادات أولًا.", Toast.LENGTH_LONG).show()
            return
        }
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
        // Re-check after the Android consent screen returns: global pause may have
        // been activated while VPN consent was open.
        if (!FocusRuntimeManager.isEnabled(this)) {
            Toast.makeText(this, "خدمات FocusGate متوقفة؛ لم يبدأ VPN.", Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(this, VpnDnsBlockService::class.java).setAction(VpnDnsBlockService.ACTION_START)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            Toast.makeText(this, "جارٍ تشغيل حظر المواقع…", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "تعذر بدء خدمة حظر المواقع. تحقق من عدم تشغيل VPN آخر.", Toast.LENGTH_LONG).show()
        }
        listOf(350L, 900L, 1_800L, 3_000L).forEach { delay ->
            statusLabel.postDelayed({ refreshList() }, delay)
        }
    }

    private fun refreshList() {
        if (!::listContainer.isInitialized) return
        val domains = getDomains().sorted()
        val active = FocusServiceReadiness.isVpnReady(this)
        val seen = prefs.getInt(KEY_DNS_QUERIES, 0)
        val blocked = prefs.getInt(KEY_DNS_BLOCKED, 0)
        statusLabel.text = when {
            !active -> "حظر المواقع متوقف"
            seen == 0 -> "اتصال الحظر نشط · لم يُختبر بعد"
            blocked == 0 -> "اتصال الحظر نشط · لم يرصد طلبًا محظورًا بعد"
            else -> "اتصال الحظر نشط · حُظرت $blocked طلبات DNS"
        }
        statusLabel.setTextColor(
            if (active && blocked > 0) FocusPalette.success(dark) else secondaryText
        )
        val privateDnsMode = try {
            Settings.Global.getString(contentResolver, "private_dns_mode").orEmpty()
        } catch (_: Exception) {
            ""
        }
        val privateDnsMayBypass = privateDnsMode == "hostname" || privateDnsMode == "opportunistic"
        diagnosticLabel.text = when {
            !active -> "بعد التفعيل، افتح الموقع المحظور من جديد لمراقبة طلبات DNS."
            seen == 0 -> "النفق يعمل، لكن لم يرصد طلب DNS بعد. قد يستخدم الهاتف أو المتصفح DNS مشفّرًا يتجاوز هذا النوع من الحظر."
            else -> "طلبات DNS التي وصلت للنفق: $seen · طلبات حُظرت: $blocked. جرّب فتح الموقع في تبويب جديد بعد التفعيل."
        } + if (active && privateDnsMayBypass) {
            "\nملاحظة: DNS الخاص مفعّل؛ قد يستخدم مزوّدًا مخصصًا غير موجود ضمن عناوين DNS المعروفة التي يعترضها التطبيق."
        } else ""
        countLabel.text = domains.size.toString() + " موقع"
        toggleButton.text = if (active) "إيقاف حظر المواقع" else "تفعيل حظر المواقع"
        toggleButton.isEnabled = active || domains.isNotEmpty()
        toggleButton.alpha = if (toggleButton.isEnabled) 1f else 0.5f

        listContainer.removeAllViews()
        if (domains.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(18), dp(14), dp(18))
                background = rounded(bg, border)
            }
            empty.addView(TextView(this).apply {
                text = "قائمتك فارغة"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            })
            empty.addView(TextView(this).apply {
                text = "أضف أول نطاق لتبدأ إدارة المواقع المشتتة."
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(4), 0, 0)
            })
            listContainer.addView(empty)
        }
        domains.forEach { domain ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(11), dp(9), dp(7), dp(9))
                background = rounded(bg, border)
            }
            val details = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            details.addView(TextView(this@WebsiteBlockerActivity).apply {
                text = domain
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            })
            details.addView(TextView(this@WebsiteBlockerActivity).apply {
                text = "يشمل النطاقات الفرعية"
                textSize = 11f
                setTextColor(secondaryText)
                setPadding(0, dp(2), 0, 0)
            })
            row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Button(this).apply {
                styleButton(this, false)
                text = "حذف"
                textSize = 11f
                setOnClickListener { removeDomain(domain) }
            })
            val params = LinearLayout.LayoutParams(-1, -2)
            params.bottomMargin = dp(7)
            listContainer.addView(row, params)
        }
    }

    private fun card() = FocusUiComponents.card(this, dark, horizontalPaddingDp = 15, cornerRadiusDp = 20, elevationDp = 4)

    private fun styleButton(button: Button, primary: Boolean) {
        FocusUiComponents.styleButton(this@WebsiteBlockerActivity, button, dark, primary, 12, 5, 15)
    }

    private fun fieldBackground() = rounded(surface, border)

    private fun rounded(color: Int, stroke: Int) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        when (color) {
            surface -> FocusPalette.cardGradient(dark)
            bg -> FocusPalette.backgroundGradient(dark)
            FocusPalette.accentSurface(dark) -> intArrayOf(color, surface)
            else -> intArrayOf(color, color)
        }
    ).apply {
        cornerRadius = dp(15).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun matchHeight(height: Int) = LinearLayout.LayoutParams(-1, dp(height))
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREFS_NAME = "focusgate_settings"
        private const val KEY_BLOCKED_DOMAINS = "blocked_sites"
        private const val KEY_DNS_QUERIES = "site_dns_queries"
        private const val KEY_DNS_BLOCKED = "site_dns_blocked"
        private const val REQUEST_VPN_PERMISSION = 5200
    }
}
