package com.thomas0maged.relay.data

import android.util.Base64
import com.thomas0maged.relay.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * The worker's speech routes, for phones with no Arabic recogniser or no Arabic voice.
 *
 * api/stt: raw audio bytes with their content-type, or JSON {audio_b64, mime}, lang=ar.
 *   ok:true with text, or ok:false with no_speech (HTTP 200, an empty result, not a failure)
 *   or bad_audio (HTTP 415).
 * api/tts: {text, lang:"ar", voice:"Kore"} back as audio/wav, and ?json=1 for {ok, mime, b64, bytes, ms}.
 *   The flag is a query parameter; inside the body it is ignored and raw wav comes back.
 *   It refuses a bare word (HTTP 400), so only full sentences are sent.
 */
object Speech {

    const val MAX_STT_BYTES = 20_000_000
    const val MAX_TTS_CHARS = 4000

    data class Heard(val text: String, val model: String, val ms: Int)

    class Failed(message: String, val code: Int = 0) : Exception(message)

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    /** A recorded clip in, the words out. A clip with no speech is an empty [Heard], not an error. */
    fun stt(bytes: ByteArray, mime: String, lang: String = "ar"): Heard {
        if (bytes.isEmpty()) throw Failed("مفيش تسجيل")
        if (bytes.size > MAX_STT_BYTES) throw Failed("التسجيل كبير")
        val type = if (mime.isBlank()) "audio/mp4" else mime
        val req = Request.Builder()
            .url(BuildConfig.RELAY_BASE + "api/stt?lang=" + lang)
            .header("User-Agent", "InstinctPlus/1.59 (Android)")
            .post(bytes.toRequestBody(type.toMediaType()))
            .build()
        client.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            val o = try {
                JSONObject(body)
            } catch (e: Exception) {
                JSONObject()
            }
            val why = o.optString("error", "")
            when {
                why == "bad_audio" || r.code == 415 -> throw Failed("التسجيل مش مقروء")
                why == "no_speech" -> return Heard("", o.optString("model", ""), o.optInt("ms", 0))
            }
            if (!r.isSuccessful) throw Failed(why.ifBlank { "HTTP " + r.code })
            val text = o.optString("text", "")
            if (text.isBlank()) return Heard("", o.optString("model", ""), o.optInt("ms", 0))
            return Heard(text, o.optString("model", ""), o.optInt("ms", 0))
        }
    }

    /** A full sentence in, 24 kHz mono WAV out. One retry, because the model behind it stalls. */
    fun tts(text: String, lang: String = "ar", voice: String = "Kore"): ByteArray {
        val clean = text.trim()
        if (clean.isBlank()) throw Failed("مفيش كلام")
        if (clean.length > MAX_TTS_CHARS) throw Failed("النص طويل على الصوت")
        if (clean.split(" ").size < 3) throw Failed("النص قصير على الصوت")
        val payload = JSONObject()
            .put("text", clean)
            .put("lang", lang)
            .put("voice", voice)
        val req = Request.Builder()
            .url(BuildConfig.RELAY_BASE + "api/tts?json=1")
            .header("User-Agent", "InstinctPlus/1.59 (Android)")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        var last = "الصوت من السيرفر فشل"
        var lastCode = 0
        for (attempt in 0..1) {
            client.newCall(req).execute().use { r ->
                val body = r.body?.string().orEmpty()
                lastCode = r.code
                if (r.isSuccessful) {
                    val o = try {
                        JSONObject(body)
                    } catch (e: Exception) {
                        throw Failed("الرد مش صوت")
                    }
                    val b64 = o.optString("b64", "")
                    if (b64.isBlank()) throw Failed("مفيش صوت في الرد")
                    return Base64.decode(b64, Base64.DEFAULT)
                }
                last = try {
                    JSONObject(body).optString("error", "")
                } catch (e: Exception) {
                    ""
                }.ifBlank { "HTTP " + r.code }
            }
        }
        throw Failed(last, lastCode)
    }
}
