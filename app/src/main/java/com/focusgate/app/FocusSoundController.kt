package com.focusgate.app

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper

/** Short system-generated cues: no audio files, network, or extra permission required. */
object FocusSoundController {
    enum class Cue { START, BREAK, FOCUS, COMPLETE, PREVIEW }

    private val handler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var activeGenerator: ToneGenerator? = null

    fun play(context: Context, cue: Cue) {
        val enabled = context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
            .getBoolean("focus_sounds_enabled", true)
        if (!enabled) return

        handler.post {
            synchronized(lock) {
                releaseLocked()
                val generator = try {
                    ToneGenerator(AudioManager.STREAM_NOTIFICATION, 72)
                } catch (_: Exception) {
                    null
                } ?: return@post
                activeGenerator = generator
                val tone = when (cue) {
                    Cue.START -> ToneGenerator.TONE_PROP_ACK
                    Cue.BREAK -> ToneGenerator.TONE_PROP_BEEP
                    Cue.FOCUS -> ToneGenerator.TONE_PROP_PROMPT
                    Cue.COMPLETE -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
                    Cue.PREVIEW -> ToneGenerator.TONE_PROP_BEEP
                }
                val duration = if (cue == Cue.COMPLETE) 420 else 190
                generator.startTone(tone, duration)
                handler.postDelayed({
                    synchronized(lock) {
                        if (activeGenerator === generator) releaseLocked()
                    }
                }, duration + 70L)
            }
        }
    }

    private fun releaseLocked() {
        try {
            activeGenerator?.stopTone()
            activeGenerator?.release()
        } catch (_: Exception) {
        } finally {
            activeGenerator = null
        }
    }
}
