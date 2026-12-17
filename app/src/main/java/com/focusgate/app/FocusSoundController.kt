package com.focusgate.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.sin

/**
 * Generates short local session cues.
 *
 * Playback is serialized on a worker thread. AudioTrack is kept alive until
 * playbackHeadPosition confirms that all PCM frames have been consumed.
 * ToneGenerator is a fallback for devices where AudioTrack cannot start.
 *
 * A successful callback means Android accepted playback and the app observed
 * completion. It cannot prove that the speaker/headset was physically audible.
 */
object FocusSoundController {
    enum class Cue { START, BREAK, FOCUS, COMPLETE, PREVIEW }

    private const val SAMPLE_RATE = 22_050
    private const val GAP_MS = 55
    private const val OUTPUT_GAIN = 0.96f
    private const val POLL_INTERVAL_MS = 25L
    private const val COMPLETION_TIMEOUT_EXTRA_MS = 2_000L
    private const val PLAYER_TIMEOUT_EXTRA_MS = 2_500L

    private data class Note(
        val frequencyHz: Double,
        val durationMs: Int,
        val amplitude: Double
    )

    private val workerThread = HandlerThread("FocusGate-Audio").apply { start() }
    private val worker = Handler(workerThread.looper)
    private val main = Handler(Looper.getMainLooper())

    private var activePlayer: MediaPlayer? = null
    private var activePlayerCallback: ((Boolean, String) -> Unit)? = null
    private var activePlayerTimeout: Runnable? = null

    private var activeTrack: AudioTrack? = null
    private var activeTrackPoll: Runnable? = null
    private var activeTrackCallback: ((Boolean, String) -> Unit)? = null

    private var activeTone: ToneGenerator? = null
    private var activeToneCallback: ((Boolean, String) -> Unit)? = null
    private var activeDemoCallback: ((Boolean, String) -> Unit)? = null
    private var demoGeneration = 0L

    /** Start one cue. A newer request replaces any cue that is still playing. */
    fun play(
        context: Context,
        cue: Cue,
        onResult: ((success: Boolean, message: String) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        worker.post {
            cancelDemo("استُبدلت تجربة الصوت بطلب تشغيل جديد.")
            stopCurrentPlayback("استُبدلت النغمة بطلب أحدث.")
            if (!soundsEnabled(appContext)) {
                deliver(onResult, false, "أصوات الجلسة متوقفة من الإعدادات.")
                return@post
            }
            playOnWorker(appContext, cue) { success, message ->
                deliver(onResult, success, message)
            }
        }
    }

    /** Play the four session cues sequentially and report only after completion. */
    fun playSessionSoundDemo(
        context: Context,
        onResult: ((success: Boolean, message: String) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        worker.post {
            cancelDemo("بدأ اختبار صوت جديد.")
            stopCurrentPlayback("بدأ اختبار صوت جديد.")
            if (!soundsEnabled(appContext)) {
                deliver(onResult, false, "أصوات الجلسة متوقفة من الإعدادات.")
                return@post
            }

            val token = ++demoGeneration
            activeDemoCallback = onResult
            val cues = listOf(Cue.START, Cue.BREAK, Cue.FOCUS, Cue.COMPLETE)
            val playbackResults = mutableListOf<String>()

            fun finishDemo(success: Boolean, message: String) {
                if (token != demoGeneration) return
                val callback = activeDemoCallback
                activeDemoCallback = null
                deliver(callback, success, message)
            }

            fun playNext(index: Int) {
                if (token != demoGeneration) return
                if (!soundsEnabled(appContext)) {
                    finishDemo(false, "أُوقف اختبار الصوت لأن أصوات الجلسة أُوقفت.")
                    return
                }
                if (index >= cues.size) {
                    val allBundledWav = playbackResults.size == cues.size &&
                        playbackResults.all { it.contains("MediaPlayer") }
                    val routeSummary = playbackResults.mapIndexed { cueIndex, result ->
                        val cueLabel = listOf("البداية", "الراحة", "العودة للتركيز", "النهاية")[cueIndex]
                        "$cueLabel: " + result.substringBefore(".")
                    }.joinToString("؛ ")
                    val message = if (allBundledWav) {
                        "اكتمل تشغيل ملفات WAV الأربعة عبر MediaPlayer. تأكد من سماع كل مؤثر على الهاتف."
                    } else {
                        "اكتمل اختبار الأصوات الأربعة. مسارات التشغيل: $routeSummary. تأكد من سماع كل مؤثر على الهاتف."
                    }
                    finishDemo(true, message)
                    return
                }

                playOnWorker(appContext, cues[index]) { success, message ->
                    if (token != demoGeneration) return@playOnWorker
                    if (!success) {
                        finishDemo(false, message)
                    } else {
                        playbackResults.add(message)
                        worker.postDelayed({ playNext(index + 1) }, 350L)
                    }
                }
            }

            playNext(0)
        }
    }

    /** Stop a running cue/demo immediately when the user disables session sounds. */
    fun stopAll() {
        worker.post {
            cancelDemo("تم إيقاف اختبار الصوت.")
            stopCurrentPlayback("تم إيقاف الصوت من الإعدادات.")
        }
    }

    private fun soundsEnabled(context: Context): Boolean =
        context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
            .getBoolean("focus_sounds_enabled", true)

    private fun cancelDemo(message: String) {
        demoGeneration++
        val callback = activeDemoCallback
        activeDemoCallback = null
        if (callback != null) deliver(callback, false, message)
    }

    private fun playOnWorker(
        context: Context,
        cue: Cue,
        onFinished: ((Boolean, String) -> Unit)?
    ) {
        if (!soundsEnabled(context)) {
            onFinished?.invoke(false, "أصوات الجلسة متوقفة من الإعدادات.")
            return
        }

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val streams = preferredStreams(audioManager)
        if (streams.isEmpty()) {
            onFinished?.invoke(
                false,
                "مستوى صوت المنبه والإشعارات والوسائط يساوي صفرًا. ارفع أحدها ثم أعد الاختبار."
            )
            return
        }

        // Bundled original WAV cues are the primary playback path. The
        // generated Android tones remain only as a compatibility fallback.
        if (playBundledSound(context, streams.first(), cue, onFinished)) return
        playGeneratedFallback(context, streams, cue, onFinished)
    }

    private fun soundResource(cue: Cue): Int = when (cue) {
        Cue.START, Cue.PREVIEW -> R.raw.focus_start
        Cue.BREAK -> R.raw.focus_break
        Cue.FOCUS -> R.raw.focus_resume
        Cue.COMPLETE -> R.raw.focus_complete
    }

    /**
     * Plays one of the original WAV files packaged in res/raw. MediaPlayer is
     * prepared on the audio worker so decoding never blocks the UI thread.
     */
    private fun playBundledSound(
        context: Context,
        stream: Int,
        cue: Cue,
        onFinished: ((Boolean, String) -> Unit)?
    ): Boolean {
        val attributes = AudioAttributes.Builder()
            .setLegacyStreamType(stream)
            .build()
        val player = try {
            MediaPlayer.create(
                context,
                soundResource(cue),
                attributes,
                AudioManager.AUDIO_SESSION_ID_GENERATE
            )
        } catch (_: Exception) {
            null
        } ?: return false

        return try {
            activePlayer = player
            activePlayerCallback = onFinished
            player.setVolume(0.88f, 0.88f)
            player.setOnCompletionListener { completed ->
                if (activePlayer !== completed) {
                    try { completed.release() } catch (_: Exception) {}
                    return@setOnCompletionListener
                }
                activePlayerTimeout?.let { worker.removeCallbacks(it) }
                activePlayerTimeout = null
                activePlayer = null
                activePlayerCallback = null
                try { completed.release() } catch (_: Exception) {}
                onFinished?.invoke(true, "اكتمل تشغيل ملف WAV المرفق عبر MediaPlayer.")
            }
            player.setOnErrorListener { failed, _, _ ->
                if (activePlayer === failed) {
                    activePlayerTimeout?.let { worker.removeCallbacks(it) }
                    activePlayerTimeout = null
                    activePlayer = null
                    activePlayerCallback = null
                    try { failed.release() } catch (_: Exception) {}
                    playGeneratedFallback(
                        context,
                        preferredStreams(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager),
                        cue,
                        onFinished
                    )
                }
                true
            }
            player.start()

            // Do not leave a demo waiting forever if an OEM media stack fails
            // to deliver the completion callback for a short local sound.
            val timeout = Runnable {
                if (activePlayer === player) {
                    activePlayer = null
                    activePlayerCallback = null
                    activePlayerTimeout = null
                    try { if (player.isPlaying) player.stop() } catch (_: Exception) {}
                    try { player.release() } catch (_: Exception) {}
                    playGeneratedFallback(
                        context,
                        preferredStreams(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager),
                        cue,
                        onFinished
                    )
                }
            }
            activePlayerTimeout = timeout
            worker.postDelayed(timeout, player.duration.toLong().coerceAtLeast(250L) + PLAYER_TIMEOUT_EXTRA_MS)
            true
        } catch (_: Exception) {
            if (activePlayer === player) {
                activePlayer = null
                activePlayerCallback = null
            }
            activePlayerTimeout?.let { worker.removeCallbacks(it) }
            activePlayerTimeout = null
            try { player.release() } catch (_: Exception) {}
            false
        }
    }
    private fun playGeneratedFallback(
        context: Context,
        streams: List<Int>,
        cue: Cue,
        onFinished: ((Boolean, String) -> Unit)?
    ) {
        if (streams.isEmpty()) {
            onFinished?.invoke(false, "تعذر تشغيل المؤثر الصوتي ولا يوجد مستوى صوت متاح.")
            return
        }
        val samples = createSamples(cue)
        playToneGeneratorFallback(streams, cue, onFinished) {
            var trackStarted = false
            for (stream in streams) {
                if (startAudioTrack(context, stream, samples, cue, onFinished)) {
                    trackStarted = true
                    break
                }
            }
            if (!trackStarted) {
                onFinished?.invoke(
                    false,
                    "تعذر تشغيل المؤثر المرفق أو النغمة الاحتياطية. تحقق من مستوى الصوت ومخرج السماعة."
                )
            }
        }
    }

    /**
     * Streams on the user's currently audible output. Prefer the stream with
     * the higher relative volume instead of assuming MEDIA is always audible.
     */
    private fun preferredStreams(audioManager: AudioManager): List<Int> {
        // Session cues behave like short in-app media sounds. Prefer the
        // media volume users normally adjust, then use notification/alarm
        // only when the media stream is muted. Never change a user's volume.
        return listOf(
            AudioManager.STREAM_MUSIC,
            AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_ALARM
        ).distinct().filter { stream -> audioManager.getStreamVolume(stream) > 0 }
    }

    private fun startAudioTrack(
        context: Context,
        stream: Int,
        samples: ShortArray,
        cue: Cue,
        onFinished: ((Boolean, String) -> Unit)?
    ): Boolean {
        var track: AudioTrack? = null
        try {
            val attributes = AudioAttributes.Builder()
                .setLegacyStreamType(stream)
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
                return false
            }

            val written = track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
            if (written != samples.size) {
                track.release()
                return false
            }

            track.setVolume(OUTPUT_GAIN)
            activeTrack = track
            activeTrackCallback = onFinished
            track.play()

            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                clearTrack(track)
                return false
            }

            monitorTrack(context, cue, track, samples.size, stream)
            return true
        } catch (_: Exception) {
            if (track != null) {
                if (activeTrack === track) clearTrack(track)
                else try { track.release() } catch (_: Exception) {}
            }
            return false
        }
    }

    /**
     * Poll the playback head rather than releasing the track after a guessed
     * delay. The timeout is a failure path, not a success path.
     */
    private fun monitorTrack(
        context: Context,
        cue: Cue,
        track: AudioTrack,
        expectedFrames: Int,
        stream: Int
    ) {
        val startedAt = SystemClock.elapsedRealtime()
        val expectedDuration = expectedFrames * 1_000L / SAMPLE_RATE
        val poll = object : Runnable {
            override fun run() {
                if (activeTrack !== track) return

                val playedFrames = track.playbackHeadPosition.toLong() and 0xffffffffL
                if (playedFrames >= expectedFrames.toLong()) {
                    val callback = activeTrackCallback
                    clearTrack(track)
                    callback?.invoke(
                        true,
                        "اكتمل تشغيل النغمة حتى آخر إطار عبر " + streamName(stream) + "."
                    )
                    return
                }

                val elapsed = SystemClock.elapsedRealtime() - startedAt
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING ||
                    elapsed > expectedDuration + COMPLETION_TIMEOUT_EXTRA_MS
                ) {
                    val callback = activeTrackCallback
                    clearTrack(track)
                    playToneGeneratorFallback(
                        preferredStreams(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager),
                        cue,
                        callback
                    )
                    return
                }

                worker.postDelayed(this, POLL_INTERVAL_MS)
            }
        }
        activeTrackPoll = poll
        worker.postDelayed(poll, POLL_INTERVAL_MS)
    }

    private fun clearTrack(track: AudioTrack) {
        if (activeTrack !== track) {
            try { track.release() } catch (_: Exception) {}
            return
        }
        activeTrackPoll?.let { worker.removeCallbacks(it) }
        activeTrackPoll = null
        activeTrack = null
        activeTrackCallback = null
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
        } catch (_: Exception) {}
        try { track.release() } catch (_: Exception) {}
    }

    private fun playToneGeneratorFallback(
        streams: List<Int>,
        cue: Cue,
        onFinished: ((Boolean, String) -> Unit)?,
        onFailure: (() -> Unit)? = null
    ) {
        if (streams.isEmpty()) {
            if (onFailure != null) onFailure()
            else onFinished?.invoke(false, "لا يوجد مستوى صوت متاح للمنبه أو الإشعارات أو الوسائط.")
            return
        }

        val pattern = when (cue) {
            Cue.START, Cue.PREVIEW -> listOf(
                ToneGenerator.TONE_PROP_ACK to 180,
                ToneGenerator.TONE_PROP_ACK to 260
            )
            Cue.BREAK -> listOf(ToneGenerator.TONE_PROP_BEEP to 420)
            Cue.FOCUS -> listOf(
                ToneGenerator.TONE_PROP_PROMPT to 210,
                ToneGenerator.TONE_PROP_PROMPT to 280
            )
            Cue.COMPLETE -> listOf(
                ToneGenerator.TONE_PROP_ACK to 160,
                ToneGenerator.TONE_PROP_ACK to 160,
                ToneGenerator.TONE_PROP_ACK to 340
            )
        }

        fun tryStream(streamIndex: Int) {
            if (streamIndex >= streams.size) {
                if (onFailure != null) onFailure()
                else onFinished?.invoke(
                    false,
                    "فشل تشغيل النغمة عبر AudioTrack وToneGenerator. تحقق من الصوت ومخرج السماعة."
                )
                return
            }

            val stream = streams[streamIndex]
            val generator = try {
                ToneGenerator(stream, 100)
            } catch (_: Exception) {
                tryStream(streamIndex + 1)
                return
            }

            activeTone = generator
            activeToneCallback = onFinished

            fun playStep(index: Int) {
                if (activeTone !== generator) return
                if (index >= pattern.size) {
                    worker.postDelayed({
                        if (activeTone !== generator) return@postDelayed
                        activeTone = null
                        activeToneCallback = null
                        try { generator.release() } catch (_: Exception) {}
                        onFinished?.invoke(
                            true,
                            "اكتمل تسلسل ToneGenerator عبر " + streamName(stream) + ". تحقق من السماع الفعلي على الهاتف."
                        )
                    }, 120L)
                    return
                }

                val (toneType, durationMs) = pattern[index]
                val started = try {
                    generator.startTone(toneType, durationMs)
                } catch (_: Exception) {
                    false
                }

                if (!started) {
                    if (activeTone === generator) {
                        activeTone = null
                        activeToneCallback = null
                    }
                    try { generator.stopTone() } catch (_: Exception) {}
                    try { generator.release() } catch (_: Exception) {}
                    tryStream(streamIndex + 1)
                    return
                }

                worker.postDelayed({
                    if (activeTone !== generator) return@postDelayed
                    try { generator.stopTone() } catch (_: Exception) {}
                    playStep(index + 1)
                }, durationMs + 100L)
            }

            playStep(0)
        }

        tryStream(0)
    }

    private fun stopCurrentPlayback(message: String) {
        val player = activePlayer
        val playerCallback = activePlayerCallback
        activePlayerTimeout?.let { worker.removeCallbacks(it) }
        activePlayerTimeout = null
        if (player != null) {
            activePlayer = null
            activePlayerCallback = null
            try {
                if (player.isPlaying) player.stop()
            } catch (_: Exception) {}
            try { player.release() } catch (_: Exception) {}
            playerCallback?.invoke(false, message)
        }

        val track = activeTrack
        val trackCallback = activeTrackCallback
        if (track != null) {
            clearTrack(track)
            activeTrackCallback = null
            trackCallback?.invoke(false, message)
        } else {
            activeTrackPoll?.let { worker.removeCallbacks(it) }
            activeTrackPoll = null
        }

        val generator = activeTone
        val toneCallback = activeToneCallback
        if (generator != null) {
            activeTone = null
            activeToneCallback = null
            try { generator.stopTone() } catch (_: Exception) {}
            try { generator.release() } catch (_: Exception) {}
            toneCallback?.invoke(false, message)
        }
    }

    private fun streamName(stream: Int): String = when (stream) {
        AudioManager.STREAM_ALARM -> "صوت المنبه"
        AudioManager.STREAM_NOTIFICATION -> "صوت الإشعارات"
        else -> "صوت الوسائط"
    }

    private fun createSamples(cue: Cue): ShortArray {
        val notes = when (cue) {
            Cue.START, Cue.PREVIEW -> listOf(
                Note(587.33, 145, 0.52),
                Note(783.99, 195, 0.58)
            )
            Cue.BREAK -> listOf(
                Note(493.88, 310, 0.48)
            )
            Cue.FOCUS -> listOf(
                Note(659.25, 145, 0.50),
                Note(587.33, 190, 0.50)
            )
            Cue.COMPLETE -> listOf(
                Note(523.25, 155, 0.48),
                Note(659.25, 155, 0.54),
                Note(783.99, 290, 0.60)
            )
        }

        val noteSamples = notes.map { it.durationMs * SAMPLE_RATE / 1_000 }
        val gapSamples = GAP_MS * SAMPLE_RATE / 1_000
        val total = noteSamples.sum() + gapSamples * (notes.size - 1)
        val output = ShortArray(total)
        var cursor = 0

        notes.forEachIndexed { index, note ->
            val count = noteSamples[index]
            val attackSamples = (SAMPLE_RATE * 0.014).toInt().coerceAtLeast(1)
            val releaseSamples = (SAMPLE_RATE * 0.045).toInt().coerceAtLeast(1)

            for (i in 0 until count) {
                val attack = (i.toDouble() / attackSamples).coerceIn(0.0, 1.0)
                val release = ((count - i - 1).toDouble() / releaseSamples).coerceIn(0.0, 1.0)
                val envelope = minOf(attack, release)
                val phase = 2.0 * PI * note.frequencyHz * i / SAMPLE_RATE
                val fundamental = sin(phase)
                val harmonic = sin(phase * 2.0) * 0.10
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

    private fun deliver(
        callback: ((Boolean, String) -> Unit)?,
        success: Boolean,
        message: String
    ) {
        if (callback == null) return
        main.post { callback(success, message) }
    }
}
