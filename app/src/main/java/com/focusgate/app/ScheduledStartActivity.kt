package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.net.VpnService
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class ScheduledStartActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private var profile: FocusProfile? = null
    private var checkingAccessibilitySettings = false
    private var waitingForVpnConsent = false
    private var continuingWithoutVpn = false
    private var vpnStartAccepted = false
    private var startHandled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val profileId = intent.getStringExtra(FocusScheduleManager.EXTRA_PROFILE_ID)
        profile = FocusProfileStore.all(this).firstOrNull { it.id == profileId }
        if (profile == null) {
            Toast.makeText(this, "لم يعد ملف التركيز موجودًا.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
            addView(TextView(this@ScheduledStartActivity).apply {
                text = "موعد جلسة FocusGate"
                textSize = 22f
                gravity = Gravity.CENTER
            })
        }
        setContentView(content)
        content.post { showStartPrompt() }
    }

    private fun showStartPrompt() {
        val item = profile ?: return finish()
        if (prefs.getLong(KEY_END_AT, 0L) > System.currentTimeMillis()) {
            AlertDialog.Builder(this)
                .setTitle("هناك جلسة نشطة بالفعل")
                .setMessage("لن يستبدل FocusGate الجلسة الحالية بالملف المجدول «" + item.name + "».")
                .setPositiveButton("حسنًا") { _, _ -> finish() }
                .show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("حان موعد " + item.name)
            .setMessage(
                "المدة: " + scheduledDuration(item) + " دقيقة. " +
                    "هل تريد بدء جلسة التركيز الآن؟"
            )
            .setPositiveButton("بدء الجلسة") { _, _ -> ensureRequiredPermissions() }
            .setNegativeButton("لاحقًا") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun ensureRequiredPermissions() {
        val item = profile ?: return finish()
        if (item.mode != MODE_STUDY && !isAccessibilityBlockingEnabled()) {
            AlertDialog.Builder(this)
                .setTitle("حظر التطبيقات غير مفعّل")
                .setMessage("يحتاج هذا الملف إلى خدمة إمكانية الوصول حتى يمنع التطبيقات غير المسموح بها. لن يبدأ الحظر قبل تفعيل الخدمة.")
                .setPositiveButton("فتح إعدادات الحظر") { _, _ ->
                    checkingAccessibilitySettings = true
                    try {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    } catch (_: Exception) {
                        checkingAccessibilitySettings = false
                        showCannotBlockDialog()
                    }
                }
                .setNegativeButton("إلغاء") { _, _ -> finish() }
                .show()
            return
        }
        requestVpnIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        if (checkingAccessibilitySettings) {
            checkingAccessibilitySettings = false
            if (profile?.mode == MODE_STUDY || isAccessibilityBlockingEnabled()) {
                requestVpnIfNeeded()
            } else {
                showCannotBlockDialog()
            }
        }
    }

    private fun showCannotBlockDialog() {
        AlertDialog.Builder(this)
            .setTitle("لم يتم تفعيل الحظر")
            .setMessage("لم يتم منح خدمة إمكانية الوصول. لم تبدأ الجلسة حتى لا يظهر لك أن التطبيقات محظورة وهي ليست كذلك.")
            .setPositiveButton("إغلاق") { _, _ -> finish() }
            .show()
    }

    private fun requestVpnIfNeeded() {
        val item = profile ?: return finish()
        if (item.mode == MODE_STUDY || item.blockedDomains.isEmpty()) {
            FocusProfileVpnController.stop(this)
            startScheduledSession()
            return
        }

        val consent = VpnService.prepare(this)
        if (consent != null) {
            waitingForVpnConsent = true
            try {
                startActivityForResult(consent, REQUEST_VPN_CONSENT)
            } catch (_: Exception) {
                waitingForVpnConsent = false
                showVpnFallbackDialog()
            }
        } else {
            val started = FocusProfileVpnController.startIfAlreadyAuthorized(this)
            if (started) {
                vpnStartAccepted = true
                startScheduledSession()
            } else {
                showVpnFallbackDialog()
            }
        }
    }

    @Deprecated("Handled for Android VPN consent activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_VPN_CONSENT || !waitingForVpnConsent) return
        waitingForVpnConsent = false
        if (resultCode == RESULT_OK) {
            if (FocusProfileVpnController.startIfAlreadyAuthorized(this)) {
                vpnStartAccepted = true
                startScheduledSession()
            } else {
                showVpnFallbackDialog()
            }
        } else {
            showVpnFallbackDialog()
        }
    }

    private fun showVpnFallbackDialog() {
        AlertDialog.Builder(this)
            .setTitle("حظر المواقع لم يبدأ")
            .setMessage("لم يتم منح إذن VPN. يمكنك بدء الجلسة دون حظر المواقع، أو إلغاء البدء والرجوع إلى إعدادات الملف.")
            .setPositiveButton("البدء دون حظر المواقع") { _, _ ->
                continuingWithoutVpn = true
                startScheduledSession()
            }
            .setNegativeButton("إلغاء") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun startScheduledSession() {
        if (startHandled) return
        val item = profile ?: return finish()

        if (item.mode != MODE_STUDY && !isAccessibilityBlockingEnabled()) {
            showCannotBlockDialog()
            return
        }

        if (prefs.getLong(KEY_END_AT, 0L) > System.currentTimeMillis()) {
            Toast.makeText(this, "هناك جلسة أخرى نشطة بالفعل.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        startHandled = true
        FocusProfileStore.apply(this, item)

        if (item.mode != MODE_STUDY && item.blockedDomains.isNotEmpty() &&
            !continuingWithoutVpn && !vpnStartAccepted
        ) {
            // Consent was granted, but VPN startup can still fail on a device.
            startHandled = false
            showVpnFallbackDialog()
            return
        }
        if (item.mode == MODE_STUDY || item.blockedDomains.isEmpty() || continuingWithoutVpn) {
            FocusProfileVpnController.stop(this)
        }

        val duration = scheduledDuration(item)
        prefs.edit()
            .putBoolean(KEY_POMODORO_ENABLED, item.pomodoroEnabled)
            .putInt(KEY_POMODORO_FOCUS, item.focusMinutes.coerceIn(1, 180))
            .putInt(KEY_POMODORO_BREAK, item.breakMinutes.coerceIn(1, 60))
            .putInt(KEY_POMODORO_ROUNDS, item.rounds.coerceIn(1, 12))
            .putInt(KEY_POMODORO_CURRENT_ROUND, 1)
            .putBoolean(KEY_POMODORO_IS_BREAK, false)
            .putInt(KEY_DURATION, duration)
            .putLong(KEY_END_AT, System.currentTimeMillis() + duration * 60_000L)
            .apply()
        FocusStatsManager.start(this)

        val service = Intent(this, FocusSessionService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(service)
            } else {
                startService(service)
            }
            Toast.makeText(this, "بدأت جلسة " + item.name, Toast.LENGTH_LONG).show()
            finish()
        } catch (_: Exception) {
            FocusStatsManager.finish(this, completed = false)
            prefs.edit().remove(KEY_END_AT).apply()
            startHandled = false
            AlertDialog.Builder(this)
                .setTitle("تعذر بدء الجلسة")
                .setMessage("لم يسمح Android بتشغيل خدمة المؤقت في الخلفية. افتح FocusGate وابدأ الملف من داخله.")
                .setPositiveButton("إغلاق") { _, _ -> finish() }
                .show()
        }
    }

    private fun isAccessibilityBlockingEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val target = ComponentName(this, FocusBlockAccessibilityService::class.java)
        return enabledServices.split(':').any { component ->
            ComponentName.unflattenFromString(component) == target
        }
    }

    private fun scheduledDuration(item: FocusProfile): Int = if (item.pomodoroEnabled) {
        item.focusMinutes.coerceIn(1, 180)
    } else {
        item.durationMinutes.coerceIn(1, 720)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_VPN_CONSENT = 7501
        private const val MODE_STUDY = "study"
        private const val KEY_END_AT = "session_end_at"
        private const val KEY_POMODORO_ENABLED = "pomodoro_enabled"
        private const val KEY_POMODORO_FOCUS = "pomodoro_focus_minutes"
        private const val KEY_POMODORO_BREAK = "pomodoro_break_minutes"
        private const val KEY_POMODORO_ROUNDS = "pomodoro_rounds"
        private const val KEY_POMODORO_CURRENT_ROUND = "pomodoro_current_round"
        private const val KEY_POMODORO_IS_BREAK = "pomodoro_is_break"
        private const val KEY_DURATION = "session_duration_minutes"
    }
}
