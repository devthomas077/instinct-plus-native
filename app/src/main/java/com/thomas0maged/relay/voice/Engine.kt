package com.thomas0maged.relay.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors

/**
 * The voice that runs on the phone itself: sherpa-onnx reading a piper model that was downloaded
 * once. It exists so an answer is spoken by a voice that always sounds the same, instead of
 * whatever speech engine the phone happens to ship.
 *
 * Nothing here touches the network, and nothing here runs until the model archive is on disk: with
 * no model, [ready] is false and the caller keeps using the device's own engine.
 */
object Engine {
    private var tts: OfflineTts? = null
    private var track: AudioTrack? = null
    private var stopped = false
    private var phonemizerReady = false
    private var heardSound = false
    private var tapAt = 0L
    private val worker = Executors.newSingleThreadExecutor()

    /** The model this engine speaks with: the one the settings picked as default. */
    private fun specOf(ctx: Context) = Models.spec(Models.defaultVoiceId)

    /** True when the archive is downloaded, unpacked, and the model file is where it should be. */
    fun ready(ctx: Context): Boolean {
        val spec = specOf(ctx) ?: return false
        if (!Models.have(ctx, spec)) return false
        if (!Models.unpacked(ctx, spec)) return false
        return modelFile(ctx) != null
    }

    /**
     * Speaks [text] on a background thread. Returns false when there is no model to speak with, so
     * the caller can fall back to the device engine in the same call.
     */
    fun speak(ctx: Context, text: String, speed: Float, onDone: () -> Unit): Boolean {
        if (text.isBlank()) return false
        if (!ready(ctx)) return false
        tapAt = System.currentTimeMillis()
        Timing.mark("engine_tap", 0)
        stopped = false
        heardSound = false
        worker.execute {
            try {
                val engine = tts ?: open(ctx).also { tts = it }
                if (!phonemizerReady) {
                    // piper-phonemize carries its own espeak-ng data; the model archive does not
                    // need to ship one for the phonemizer to work.
                    piperPhonemizeInitialize(ctx.applicationContext)
                    phonemizerReady = true
                }
                prepareTrack(engine.sampleRate())
                val config = GenerationConfig(sid = 0, speed = speed)
                config.phonemeCodepoints = phonemize(text, engine.lang())
                val audio = engine.generateWithConfigAndCallback(text = "", config = config) { samples ->
                    if (stopped) {
                        0
                    } else {
                        if (!heardSound && Loudness.audible(samples)) {
                            heardSound = true
                            Timing.firstSound(tapAt)
                        }
                        // The model is quiet on its own; this is what makes it audible.
                        val loud = Loudness.amplify(samples)
                        track?.write(loud, 0, loud.size, AudioTrack.WRITE_BLOCKING)
                        1
                    }
                }
                if (audio.samples.isEmpty() && !stopped) throw IllegalStateException("مفيش صوت")
                // A wrong phoneme list does not throw: the engine quietly returns near-silence, so
                // a run that never crossed the audible floor is a failure, not a success.
                if (!heardSound && !stopped) throw IllegalStateException("الصوت طلع ساكت")
                Timing.mark("engine_done", tapAt)
            } catch (e: Exception) {
                Timing.mark("engine_error", tapAt)
                state = e.message ?: "المحرك فشل"
            } finally {
                releaseTrack()
                onDone()
            }
        }
        return true
    }

    /** Why the last attempt failed, for the bar above the composer. Empty after a good run. */
    @Volatile
    var state: String = ""
        private set

    /** Stops the clip that is playing now; the worker thread notices and stops writing. */
    fun stop() {
        stopped = true
        try {
            track?.pause()
            track?.flush()
        } catch (e: Exception) {
        }
    }

    private fun modelFile(ctx: Context): File? {
        val spec = specOf(ctx) ?: return null
        val dir = Models.dir(ctx, spec)
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".onnx") }?.firstOrNull()
    }

    private fun open(ctx: Context): OfflineTts {
        val spec = specOf(ctx) ?: throw IllegalStateException("مفيش موديل")
        val dir = Models.dir(ctx, spec)
        val onnx = modelFile(ctx) ?: throw IllegalStateException("ملف الموديل مش موجود")
        val tokens = File(dir, "tokens.txt")
        if (!tokens.exists()) throw IllegalStateException("tokens.txt مش موجود")
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = onnx.absolutePath,
                    tokens = tokens.absolutePath,
                    dataDir = ""
                ),
                numThreads = 2
            ),
            maxNumSentences = 1
        )
        Timing.mark("engine_open", tapAt)
        return OfflineTts(assetManager = null, config = config)
    }

    private fun phonemize(text: String, lang: String): Array<IntArray> {
        val voice = if (lang.isBlank()) "ar" else lang
        val result = piperPhonemizeText(text, voice)
            ?: throw IllegalStateException("النص مش راضي يتحول لصوت")
        try {
            return Array(result.numSentences) { i -> result.getPhonemes(i) }
        } finally {
            result.close()
        }
    }

    private fun prepareTrack(sampleRate: Int) {
        releaseTrack()
        val buf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        )
        val attr = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setSampleRate(sampleRate)
            .build()
        track = AudioTrack(
            attr, format, buf, AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE
        ).also { it.play() }
    }

    private fun releaseTrack() {
        try {
            track?.stop()
            track?.release()
        } catch (e: Exception) {
        }
        track = null
    }
}
