package com.focusgate.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.Locale

class FocusSessionService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private val tick = object : Runnable {
        override fun run() {
            val endAt = prefs.getLong("session_end_at", 0L)
            val remaining = endAt - System.currentTimeMillis()
            if (endAt <= 0L) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            if (remaining <= 0L) {
                prefs.edit().remove("session_end_at").apply()
                val manager = getSystemService(NotificationManager::class.java)
                manager.notify(COMPLETION_NOTIFICATION_ID, buildCompletionNotification())
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            val total = remaining / 1000L
            val time = String.format(Locale.getDefault(), "%02d:%02d", total / 60L, total % 60L)
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, buildNotification(time))
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "جلسة التركيز", NotificationManager.IMPORTANCE_LOW))
            manager.createNotificationChannel(
                NotificationChannel(COMPLETION_CHANNEL, "انتهاء جلسة التركيز", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            prefs.edit().remove("session_end_at").apply()
            handler.removeCallbacks(tick)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val endAt = prefs.getLong("session_end_at", 0L)
        if (endAt <= System.currentTimeMillis()) {
            // A sticky service restart can arrive without an active session.
            // Enter foreground first, then remove the transient notification safely.
            startForeground(NOTIFICATION_ID, buildNotification("00:00"))
            prefs.edit().remove("session_end_at").apply()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val remaining = endAt - System.currentTimeMillis()
        val seconds = remaining / 1000L
        val time = String.format(Locale.getDefault(), "%02d:%02d", seconds / 60L, seconds % 60L)
        startForeground(NOTIFICATION_ID, buildNotification(time))
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    private fun buildCompletionNotification(): Notification {
        val open = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this, 2, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, COMPLETION_CHANNEL)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("انتهت جلسة التركيز")
            .setContentText("أكملت الوقت المحدد لجلسة المذاكرة.")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
    }

    private fun buildNotification(time: String): Notification {
        val open = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stopIntent = Intent(this, FocusSessionService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(this, 1, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        return builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("FocusGate · جلسة تركيز نشطة")
            .setContentText("الوقت المتبقي: $time")
            .setContentIntent(pending)
            .addAction(android.R.drawable.ic_media_pause, "إيقاف الجلسة", stopPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.focusgate.app.STOP_SESSION"
        private const val CHANNEL_ID = "focus_session"
        private const val NOTIFICATION_ID = 4107
        private const val COMPLETION_CHANNEL = "focus_session_complete"
        private const val COMPLETION_NOTIFICATION_ID = 4109
    }
}
