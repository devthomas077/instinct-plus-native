package com.thomas0maged.relay.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A voice note while it is being recorded: how long it has run, how loud the room is, and whether
 * it is paused.
 *
 * The microphone is a MediaRecorder, and the level is its own getMaxAmplitude sampled ten times a
 * second. That is the same reading the audio path already uses, so the bars show what the phone
 * hears rather than an animation that runs on its own.
 */
object Recorder {

    /** Bars kept for the waveform: at [TICK_MS] each, the last four seconds scroll past. */
    const val BARS = 40

    private const val TICK_MS = 100L

    data class State(
        val active: Boolean = false,
        val paused: Boolean = false,
        val elapsedMs: Long = 0,
        val bars: List<Float> = emptyList(),
        val error: String? = null
    ) {
        /** What the recorder bar shows: m:ss, counting only the time that was actually recorded. */
        val clock: String get() = clockOf(elapsedMs)
    }

    val state = MutableStateFlow(State())

    /**
     * Called when the note ended on its own because he stopped talking. The screen does the same
     * thing it does for the stop button, so the file is uploaded either way.
     */
    var onAutoStop: (() -> Unit)? = null

    /** Watches the level while a note runs; null when auto-stop is switched off. */
    private var gate: Vad.LevelGate? = null

    private var rec: MediaRecorder? = null
    private var file: java.io.File? = null
    private var startedAt = 0L
    private var pausedAt = 0L
    private var spentPaused = 0L
    private val handler = Handler(Looper.getMainLooper())

    private val tick = object : Runnable {
        override fun run() {
            val r = rec ?: return
            val s = state.value
            if (!s.active) return
            var level = 0f
            if (!s.paused) {
                val amp = try {
                    r.maxAmplitude
                } catch (e: Exception) {
                    0
                }
                // The amplitude runs to 32767 and is heard on a curve, so the square root is what
                // makes a normal speaking voice fill the middle of the bar instead of the floor.
                level = Math.sqrt((amp.coerceIn(0, 32767)).toDouble() / 32767.0).toFloat()
            }
            val bars = if (s.paused) s.bars else (s.bars + level).takeLast(BARS)
            state.value = s.copy(elapsedMs = elapsedNow(), bars = bars)
            val g = gate
            if (g != null && !s.paused && g.feed(level)) {
                // Stop posting first: the callback below ends the note, which clears the tick.
                handler.removeCallbacks(this)
                onAutoStop?.invoke()
                return
            }
            handler.postDelayed(this, TICK_MS)
        }
    }

    private fun elapsedNow(): Long {
        if (startedAt == 0L) return 0L
        val running = if (pausedAt > 0L) pausedAt - startedAt else System.currentTimeMillis() - startedAt
        return (running - spentPaused).coerceAtLeast(0L)
    }

    /** Starts a note in the cache directory. False when the microphone refused, with the reason in state. */
    fun start(ctx: Context): Boolean {
        if (rec != null) return true
        val f = java.io.File(ctx.cacheDir, "voice-" + System.currentTimeMillis() + ".m4a")
        val r = try {
            if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
        } catch (e: Exception) {
            state.value = State(error = "التسجيل مش راضي يبدأ")
            return false
        }
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(96000)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            try {
                r.release()
            } catch (x: Exception) {
            }
            state.value = State(error = e.message ?: "التسجيل مش راضي يبدأ")
            return false
        }
        rec = r
        file = f
        startedAt = System.currentTimeMillis()
        pausedAt = 0L
        spentPaused = 0L
        state.value = State(active = true, bars = emptyList())
        gate = if (com.thomas0maged.relay.data.Prefs.get(ctx, "voice.autostop", "1") == "1") {
            Vad.LevelGate()
        } else {
            null
        }
        handler.postDelayed(tick, TICK_MS)
        return true
    }

    /** Holds the note where it is; the timer stops with it. */
    fun pause() {
        val r = rec ?: return
        val s = state.value
        if (s.paused) return
        try {
            r.pause()
        } catch (e: Exception) {
            return
        }
        pausedAt = System.currentTimeMillis()
        state.value = s.copy(paused = true, elapsedMs = elapsedNow())
    }

    fun resume() {
        val r = rec ?: return
        val s = state.value
        if (!s.paused) return
        try {
            r.resume()
        } catch (e: Exception) {
            return
        }
        if (pausedAt > 0L) spentPaused += System.currentTimeMillis() - pausedAt
        pausedAt = 0L
        state.value = s.copy(paused = false)
    }

    /** Ends the note and hands back the file to upload, or null when nothing was recorded. */
    fun stopAndTake(): java.io.File? {
        val r = rec ?: return null
        val f = file
        val elapsed = elapsedNow()
        clear()
        var ok = true
        try {
            r.stop()
        } catch (e: Exception) {
            // MediaRecorder refuses a note shorter than a blink, and its file is not playable.
            ok = false
        }
        try {
            r.release()
        } catch (e: Exception) {
        }
        if (!ok || f == null || !f.exists() || f.length() == 0L) {
            f?.delete()
            state.value = State(error = if (elapsed < 700) "التسجيل قصير" else null)
            return null
        }
        state.value = State()
        return f
    }

    /** Throws the note away. */
    fun cancel() {
        val r = rec
        val f = file
        clear()
        f?.delete()
        if (r != null) {
            try {
                r.stop()
            } catch (e: Exception) {
            }
            try {
                r.release()
            } catch (e: Exception) {
            }
        }
        state.value = State()
    }

    /** Drops the recorder without touching the file, which the caller either keeps or deletes. */
    private fun clear() {
        handler.removeCallbacks(tick)
        gate = null
        rec = null
        file = null
        startedAt = 0L
        pausedAt = 0L
        spentPaused = 0L
    }
}

/** m:ss for the recorder bar, so a long note never jumps width as it counts. */
fun clockOf(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val m = total / 60
    val s = total % 60
    return m.toString() + ":" + (if (s < 10) "0" + s else s.toString())
}
