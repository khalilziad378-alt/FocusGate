package com.focusgate.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import kotlin.math.PI
import kotlin.math.sin

/**
 * Generates a few short, original PCM cues locally.
 *
 * AudioTrack is used instead of ToneGenerator because the app needs distinct,
 * testable session cues rather than telephony/DTMF tones. Playback and track
 * cleanup happen on a dedicated worker thread, never on the UI thread.
 */
object FocusSoundController {
    enum class Cue { START, BREAK, FOCUS, COMPLETE, PREVIEW }

    private const val SAMPLE_RATE = 22_050
    private const val GAP_MS = 45
    private const val OUTPUT_GAIN = 0.78f

    private data class Note(
        val frequencyHz: Double,
        val durationMs: Int,
        val amplitude: Double
    )

    private val workerThread = HandlerThread("FocusGate-Audio").apply { start() }
    private val worker = Handler(workerThread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val activeTracks = mutableSetOf<AudioTrack>()

    /**
     * The callback reports whether Android accepted and started the PCM stream.
     * It cannot prove that a speaker/headset is physically audible.
     */
    fun play(
        context: Context,
        cue: Cue,
        onResult: ((success: Boolean, message: String) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        val enabled = appContext.getSharedPreferences(
            "focusgate_settings",
            Context.MODE_PRIVATE
        ).getBoolean("focus_sounds_enabled", true)

        if (!enabled) {
            deliver(onResult, false, "أصوات الجلسة متوقفة من الإعدادات.")
            return
        }

        worker.post {
            playOnWorker(appContext, cue, onResult)
        }
    }

    /**
     * Plays every session cue in order so users can check the full sound set
     * from Settings without waiting for an actual focus session.
     */
    fun playSessionSoundDemo(
        context: Context,
        onResult: ((success: Boolean, message: String) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        val enabled = appContext.getSharedPreferences(
            "focusgate_settings",
            Context.MODE_PRIVATE
        ).getBoolean("focus_sounds_enabled", true)

        if (!enabled) {
            deliver(onResult, false, "أصوات الجلسة متوقفة من الإعدادات.")
            return
        }

        val cues = listOf(Cue.START, Cue.BREAK, Cue.FOCUS, Cue.COMPLETE)
        worker.post {
            fun playCue(index: Int) {
                val stillEnabled = appContext.getSharedPreferences(
                    "focusgate_settings",
                    Context.MODE_PRIVATE
                ).getBoolean("focus_sounds_enabled", true)
                if (!stillEnabled) {
                    deliver(onResult, false, "تم إيقاف تجربة الصوت لأن أصوات الجلسة أُوقفت.")
                    return
                }

                playOnWorker(appContext, cues[index]) { success, message ->
                    if (!success) {
                        deliver(onResult, false, message)
                    } else if (index == cues.lastIndex) {
                        deliver(
                            onResult,
                            true,
                            "تم إرسال نغمات البداية والاستراحة والعودة للتركيز والانتهاء. تحقق من مستوى صوت الوسائط ومخرج الصوت."
                        )
                    } else {
                        worker.postDelayed({ playCue(index + 1) }, 900L)
                    }
                }
            }
            playCue(0)
        }
    }

    private fun playOnWorker(
        context: Context,
        cue: Cue,
        onResult: ((Boolean, String) -> Unit)?
    ) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0) {
            // Media can be muted while notification audio remains available.
            playToneGeneratorFallback(context, cue, onResult)
            return
        }

        releaseActiveTracks()

        val samples = createSamples(cue)
        if (samples.isEmpty()) {
            deliver(onResult, false, "تعذر إنشاء بيانات نغمة الاختبار.")
            return
        }

        var track: AudioTrack? = null
        try {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                playToneGeneratorFallback(context, cue, onResult)
                return
            }

            val written = track.write(
                samples,
                0,
                samples.size,
                AudioTrack.WRITE_BLOCKING
            )
            if (written != samples.size) {
                track.release()
                playToneGeneratorFallback(context, cue, onResult)
                return
            }

            track.setVolume(OUTPUT_GAIN)
            activeTracks.add(track)
            track.play()

            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                activeTracks.remove(track)
                track.release()
                playToneGeneratorFallback(context, cue, onResult)
                return
            }

            val playingTrack = track
            val durationMs = samples.size * 1_000L / SAMPLE_RATE
            worker.postDelayed({
                releaseTrack(playingTrack)
            }, durationMs + 250L)

            deliver(
                onResult,
                true,
                "أرسل FocusGate نغمة الاختبار إلى صوت الوسائط. ارفع مستوى الوسائط إن لم تسمعها."
            )
        } catch (error: Exception) {
            if (track != null) {
                activeTracks.remove(track)
                try { track.release() } catch (_: Exception) {}
            }
            playToneGeneratorFallback(context, cue, onResult)
        }
    }

    /**
     * Device-native fallback for phones whose PCM AudioTrack cannot initialize
     * at the requested format. It uses Android's built-in media tone generator
     * and keeps the same four semantic cues.
     */
    private fun playToneGeneratorFallback(
        context: Context,
        cue: Cue,
        onResult: ((Boolean, String) -> Unit)?
    ) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val streams = listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_NOTIFICATION)
            .distinct()
            .filter { audioManager.getStreamVolume(it) > 0 }
        if (streams.isEmpty()) {
            deliver(onResult, false, "صوت الوسائط والإشعارات مغلق. ارفع أحدهما ثم أعد التجربة.")
            return
        }

        val pattern = when (cue) {
            Cue.START, Cue.PREVIEW -> listOf(
                ToneGenerator.TONE_PROP_ACK to 170,
                ToneGenerator.TONE_PROP_ACK to 230
            )
            Cue.BREAK -> listOf(ToneGenerator.TONE_PROP_BEEP to 360)
            Cue.FOCUS -> listOf(
                ToneGenerator.TONE_PROP_PROMPT to 180,
                ToneGenerator.TONE_PROP_PROMPT to 240
            )
            Cue.COMPLETE -> listOf(
                ToneGenerator.TONE_PROP_ACK to 140,
                ToneGenerator.TONE_PROP_ACK to 140,
                ToneGenerator.TONE_PROP_ACK to 300
            )
        }

        fun playOnStream(streamIndex: Int) {
            if (streamIndex >= streams.size) {
                deliver(
                    onResult,
                    false,
                    "تعذر تهيئة مخرج الصوت في Android عبر صوت الوسائط أو الإشعارات. تحقق من مخرج الصوت ثم أعد تشغيل التطبيق."
                )
                return
            }

            val generator = try {
                ToneGenerator(streams[streamIndex], 90)
            } catch (_: Exception) {
                playOnStream(streamIndex + 1)
                return
            }

            fun playTone(index: Int) {
                if (index >= pattern.size) {
                    worker.postDelayed({
                        try { generator.release() } catch (_: Exception) {}
                        deliver(
                            onResult,
                            true,
                            "شُغّلت النغمة عبر مخرج Android البديل. اختبر السماع من مكبر الهاتف ثم البلوتوث."
                        )
                    }, 100L)
                    return
                }

                val (toneType, durationMs) = pattern[index]
                val started = try {
                    generator.startTone(toneType, durationMs)
                } catch (_: Exception) {
                    false
                }
                if (!started) {
                    try { generator.stopTone() } catch (_: Exception) {}
                    try { generator.release() } catch (_: Exception) {}
                    playOnStream(streamIndex + 1)
                    return
                }

                worker.postDelayed({
                    try { generator.stopTone() } catch (_: Exception) {}
                    playTone(index + 1)
                }, durationMs + 90L)
            }

            playTone(0)
        }

        playOnStream(0)
    }

    private fun createSamples(cue: Cue): ShortArray {
        val notes = when (cue) {
            Cue.START, Cue.PREVIEW -> listOf(
                Note(587.33, 125, 0.34),
                Note(783.99, 175, 0.36)
            )
            Cue.BREAK -> listOf(
                Note(493.88, 260, 0.30)
            )
            Cue.FOCUS -> listOf(
                Note(659.25, 130, 0.32),
                Note(587.33, 170, 0.32)
            )
            Cue.COMPLETE -> listOf(
                Note(523.25, 145, 0.28),
                Note(659.25, 145, 0.32),
                Note(783.99, 260, 0.36)
            )
        }

        val noteSamples = notes.map { it.durationMs * SAMPLE_RATE / 1_000 }
        val gapSamples = GAP_MS * SAMPLE_RATE / 1_000
        val total = noteSamples.sum() + gapSamples * (notes.size - 1)
        val output = ShortArray(total)
        var cursor = 0

        notes.forEachIndexed { index, note ->
            val count = noteSamples[index]
            val attackSamples = (SAMPLE_RATE * 0.012).toInt().coerceAtLeast(1)
            val releaseSamples = (SAMPLE_RATE * 0.040).toInt().coerceAtLeast(1)

            for (i in 0 until count) {
                val attack = (i.toDouble() / attackSamples).coerceIn(0.0, 1.0)
                val release = ((count - i - 1).toDouble() / releaseSamples).coerceIn(0.0, 1.0)
                val envelope = minOf(attack, release)
                val phase = 2.0 * PI * note.frequencyHz * i / SAMPLE_RATE
                val fundamental = sin(phase)
                val harmonic = sin(phase * 2.0) * 0.12
                val value = (fundamental + harmonic) * note.amplitude * envelope
                output[cursor + i] = (value * Short.MAX_VALUE)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
            cursor += count
            if (index < notes.lastIndex) cursor += gapSamples
        }
        return output
    }

    private fun releaseActiveTracks() {
        activeTracks.toList().forEach { releaseTrack(it) }
    }

    private fun releaseTrack(track: AudioTrack) {
        activeTracks.remove(track)
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
        } catch (_: Exception) {
        }
        try {
            track.release()
        } catch (_: Exception) {
        }
    }

    private fun deliver(
        callback: ((Boolean, String) -> Unit)?,
        success: Boolean,
        message: String
    ) {
        if (callback == null) return
        main.post { callback(success, message) }
    }
}
