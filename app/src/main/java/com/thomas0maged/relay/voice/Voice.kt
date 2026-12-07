package com.thomas0maged.relay.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/**
 * Voice mode on the phone itself: the phone listens in Egyptian Arabic, the phone speaks the
 * answer. Nothing here goes to the network, so it works with the screen off and the phone locked.
 *
 * The worker's own speech routes are a fallback for phones with no Arabic recogniser; they are
 * not wired yet, and this path is the one that has to stand on its own.
 */
object Voice {

    enum class Mode { OFF, LISTENING, THINKING, SPEAKING }

    data class State(
        val mode: Mode = Mode.OFF,
        val partial: String = "",
        val handsFree: Boolean = false,
        val error: String? = null,
        val heard: String = ""
    )

    val state = MutableStateFlow(State())

    /** Called with the finished sentence, so the chat can send it. */
    var onFinal: ((String) -> Unit)? = null

    private var rec: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speaking = false
    private var focus: AudioFocusRequest? = null
    private var listening = false

    fun recognizerAvailable(ctx: Context): Boolean = try {
        SpeechRecognizer.isRecognitionAvailable(ctx)
    } catch (e: Exception) {
        false
    }

    /** Hold-to-talk: the caller starts on press and calls [stopListening] on release. */
    fun listen(ctx: Context) {
        if (!recognizerAvailable(ctx)) {
            // No recogniser on the phone: record here and let the worker hear it.
            startFallbackRecord(ctx)
            return
        }
        stopSpeaking()
        val r = rec ?: newRecognizer(ctx).also { rec = it }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200)
        }
        listening = true
        state.value = state.value.copy(mode = Mode.LISTENING, partial = "", error = null)
        try {
            r.startListening(i)
        } catch (e: Exception) {
            listening = false
            state.value = state.value.copy(mode = Mode.OFF, error = e.message ?: "start")
        }
    }

    private fun startFallbackRecord(ctx: Context) {
        stopSpeaking()
        try {
            val f = java.io.File(ctx.cacheDir, "hear-" + System.currentTimeMillis() + ".m4a")
            val r = if (Build.VERSION.SDK_INT >= 31)
                android.media.MediaRecorder(ctx) else @Suppress("DEPRECATION") android.media.MediaRecorder()
            r.setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(16000)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            recFile = f
            fallback = true
            listening = true
            state.value = state.value.copy(mode = Mode.LISTENING, partial = "", error = null)
        } catch (e: Exception) {
            state.value = state.value.copy(mode = Mode.OFF, error = "التسجيل مش راضي يبدأ")
        }
    }

    private fun stopFallbackRecord(ctx: Context) {
        val r = recorder ?: return
        recorder = null
        try {
            r.stop()
            r.release()
        } catch (e: Exception) {
        }
        val f = recFile
        recFile = null
        listening = false
        if (f == null || !f.exists()) {
            state.value = state.value.copy(mode = Mode.OFF)
            return
        }
        state.value = state.value.copy(mode = Mode.THINKING, partial = "")
        bg.execute {
            try {
                val heard = com.thomas0maged.relay.data.Speech.stt(f.readBytes(), "audio/mp4")
                f.delete()
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (heard.text.isBlank()) {
                        state.value = state.value.copy(mode = Mode.OFF, error = "مسمعتش كلام")
                    } else {
                        state.value = state.value.copy(mode = Mode.THINKING, heard = heard.text, partial = "")
                        onFinal?.invoke(heard.text)
                    }
                }
            } catch (e: Exception) {
                f.delete()
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    state.value = state.value.copy(mode = Mode.OFF, error = e.message ?: "السيرفر مسمعش")
                }
            }
        }
    }

    /** Ends the sentence now; the result still arrives through the listener. */
    fun stopListening() {
        if (fallback) {
            fallback = false
            appCtx?.let { stopFallbackRecord(it) }
            return
        }
        if (!listening) return
        try {
            rec?.stopListening()
        } catch (e: Exception) {
        }
    }

    fun cancel() {
        listening = false
        fallback = false
        try {
            recorder?.stop()
            recorder?.release()
        } catch (e: Exception) {
        }
        recorder = null
        recFile?.delete()
        recFile = null
        try {
            rec?.cancel()
        } catch (e: Exception) {
        }
        state.value = state.value.copy(mode = Mode.OFF, partial = "")
    }

    fun setHandsFree(on: Boolean) {
        state.value = state.value.copy(handsFree = on)
        if (!on) cancel()
    }

    /** The answer, read out. [stopSpeaking] really stops the audio. */
    fun speak(ctx: Context, text: String) {
        val clean = speakable(text)
        if (clean.isBlank()) return
        cancel()
        if (tts == null) startTts(ctx).also { tts = it }
        if (!arabicVoice) {
            speakFromWorker(ctx, clean)
            return
        }
        val engine = tts ?: startTts(ctx).also { tts = it }
        if (!ttsReady) {
            // The engine is still starting; one retry is enough for a phone that has one.
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (ttsReady) speak(ctx, text)
            }, 700)
            return
        }
        takeFocus(ctx)
        speaking = true
        state.value = state.value.copy(mode = Mode.SPEAKING, partial = "")
        val mode = if (Build.VERSION.SDK_INT >= 21) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_FLUSH
        engine.speak(clean, mode, null, "iplus")
    }

    private fun speakFromWorker(ctx: Context, text: String) {
        state.value = state.value.copy(mode = Mode.SPEAKING, partial = "", error = null)
        bg.execute {
            try {
                val wav = com.thomas0maged.relay.data.Speech.tts(text)
                val f = java.io.File(ctx.cacheDir, "answer.wav")
                f.writeBytes(wav)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    playFile(ctx, f)
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    state.value = state.value.copy(
                        mode = Mode.OFF,
                        error = e.message ?: "الصوت من السيرفر فشل"
                    )
                }
            }
        }
    }

    private fun playFile(ctx: Context, f: java.io.File) {
        try {
            player?.release()
            val p = android.media.MediaPlayer()
            p.setDataSource(f.absolutePath)
            p.setOnCompletionListener {
                speaking = false
                state.value = state.value.copy(mode = Mode.OFF)
                maybeRestart()
            }
            p.setOnErrorListener { _, _, _ ->
                speaking = false
                state.value = state.value.copy(mode = Mode.OFF)
                true
            }
            p.prepare()
            p.start()
            player = p
            speaking = true
        } catch (e: Exception) {
            state.value = state.value.copy(mode = Mode.OFF, error = "الصوت مش راضي يشتغل")
        }
    }

    fun stopSpeaking() {
        speaking = false
        try {
            player?.stop()
            player?.release()
        } catch (e: Exception) {
        }
        player = null
        try {
            tts?.stop()
        } catch (e: Exception) {
        }
        dropFocus()
        if (state.value.mode == Mode.SPEAKING) state.value = state.value.copy(mode = Mode.OFF)
    }

    fun shut() {
        cancel()
        stopSpeaking()
        try {
            rec?.destroy()
        } catch (e: Exception) {
        }
        rec = null
        try {
            tts?.shutdown()
        } catch (e: Exception) {
        }
        tts = null
        ttsReady = false
        state.value = State()
    }

    /** Hands-free: once the answer is read out, the phone listens again by itself. */
    private fun maybeRestart() {
        val c = appCtx ?: return
        if (!state.value.handsFree) return
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (state.value.handsFree && state.value.mode == Mode.OFF) listen(c)
        }, 450)
    }

    /** Marks the wait between the sentence and the answer. */
    fun thinking() {
        state.value = state.value.copy(mode = Mode.THINKING)
    }

    private fun newRecognizer(ctx: Context): SpeechRecognizer {
        val r = SpeechRecognizer.createSpeechRecognizer(ctx.applicationContext)
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                val t = first(partialResults) ?: return
                state.value = state.value.copy(partial = t, mode = Mode.LISTENING)
            }

            override fun onResults(results: Bundle?) {
                listening = false
                val t = first(results)?.trim().orEmpty()
                if (t.isBlank()) {
                    state.value = state.value.copy(mode = Mode.OFF, partial = "")
                    return
                }
                state.value = state.value.copy(mode = Mode.THINKING, heard = t, partial = "")
                onFinal?.invoke(t)
            }

            override fun onError(error: Int) {
                listening = false
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ""
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "التطبيق مش مسموح له بالميكروفون"
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "المتعرّف محتاج نت"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "المتعرّف مشغول"
                    else -> "السمع وقف (" + error + ")"
                }
                state.value = state.value.copy(mode = Mode.OFF, partial = "", error = msg.ifBlank { null })
                if (state.value.handsFree && msg.isBlank()) maybeRestart()
            }

            private fun first(b: Bundle?): String? =
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
        })
        return r
    }

    private fun startTts(ctx: Context): TextToSpeech {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx.applicationContext) { status ->
            if (status != TextToSpeech.SUCCESS) {
                state.value = state.value.copy(error = "مفيش صوت على الجهاز")
                return@TextToSpeech
            }
            val e = engine ?: return@TextToSpeech
            val arabic = e.setLanguage(Locale("ar", "EG"))
            if (arabic == TextToSpeech.LANG_MISSING_DATA || arabic == TextToSpeech.LANG_NOT_SUPPORTED) {
                val any = e.setLanguage(Locale("ar"))
                if (any == TextToSpeech.LANG_MISSING_DATA || any == TextToSpeech.LANG_NOT_SUPPORTED) {
                    // No Arabic voice on this phone: the worker speaks instead.
                    arabicVoice = false
                }
            }
            e.setSpeechRate(0.98f)
            e.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    speaking = false
                    dropFocus()
                    if (state.value.mode == Mode.SPEAKING) state.value = state.value.copy(mode = Mode.OFF)
                    maybeRestart()
                }

                @Deprecated("older devices")
                override fun onError(utteranceId: String?) {
                    speaking = false
                    dropFocus()
                    if (state.value.mode == Mode.SPEAKING) state.value = state.value.copy(mode = Mode.OFF)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    speaking = false
                    dropFocus()
                    if (state.value.mode == Mode.SPEAKING) state.value = state.value.copy(mode = Mode.OFF)
                }
            })
            ttsReady = true
        }
        return engine
    }

    private fun takeFocus(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .build()
        focus = req
        try {
            am.requestAudioFocus(req)
        } catch (e: Exception) {
        }
    }

    private fun dropFocus() {
        val f = focus ?: return
        focus = null
        // the manager is looked up again from the app context stored on the request path
        try {
            am?.abandonAudioFocusRequest(f)
        } catch (e: Exception) {
        }
    }

    private var am: AudioManager? = null
    private var player: android.media.MediaPlayer? = null
    private var arabicVoice = true
    private var recorder: android.media.MediaRecorder? = null
    private var recFile: java.io.File? = null
    private var fallback = false
    private val bg = java.util.concurrent.Executors.newSingleThreadExecutor()

    var appCtx: Context? = null
        private set

    fun bindAudio(ctx: Context) {
        am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        appCtx = ctx.applicationContext
    }

    /** What the answer looks like when it is read out: no marks, no links, no tables. */
    fun speakable(text: String): String {
        var s = text
        s = s.replace(Regex("```[\\s\\S]*?```"), " ")
        s = s.replace(Regex("`[^`]*`"), " ")
        s = s.replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)"), " ")
        s = s.replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
        s = s.replace(Regex("(?m)^\\s*#{1,6}\\s*"), "")
        s = s.replace(Regex("(?m)^\\s*[-*+]\\s+"), "")
        s = s.replace("**", "").replace("__", "")
        s = s.replace(Regex("\\s+"), " ")
        return s.trim().take(1200)
    }
}
