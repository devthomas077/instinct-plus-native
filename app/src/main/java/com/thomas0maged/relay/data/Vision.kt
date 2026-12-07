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
 * POST api/vision: an image in, the text inside it out. The worker runs two free
 * models in order (Gemini 3.1 Flash Lite first for Arabic, then Llama 4 Scout).
 */
object Vision {
    const val MAX_BYTES = 4_500_000

    data class Read(val text: String, val model: String, val ms: Int)

    class Failed(message: String) : Exception(message)

    fun read(bytes: ByteArray, mime: String, prompt: String = ""): Read {
        if (bytes.isEmpty()) throw Failed("مفيش صورة")
        if (bytes.size > MAX_BYTES) throw Failed("الصورة كبيرة — أقصى حجم 4.5 ميجا")
        val payload = JSONObject()
            .put("image_b64", Base64.encodeToString(bytes, Base64.NO_WRAP))
            .put("mime", if (mime.isBlank()) "image/png" else mime)
        if (prompt.isNotBlank()) payload.put("prompt", prompt)
        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()
        val req = Request.Builder()
            .url(BuildConfig.RELAY_BASE + "api/vision")
            .header("User-Agent", "InstinctPlus/1.59 (Android)")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            val o = try {
                JSONObject(body)
            } catch (e: Exception) {
                JSONObject()
            }
            when (r.code) {
                400 -> throw Failed("الطلب مش فيه صورة")
                413 -> throw Failed("الصورة كبيرة — أقصى حجم 4.5 ميجا")
            }
            if (!r.isSuccessful) {
                val why = o.optString("error", "").ifBlank { "HTTP " + r.code }
                throw Failed(if (why == "no_text") "مفيش نص واضح في الصورة" else why)
            }
            val text = o.optString("text", "")
            if (text.isBlank()) throw Failed("مفيش نص واضح في الصورة")
            return Read(text, o.optString("model", ""), o.optInt("ms", 0))
        }
    }
}
