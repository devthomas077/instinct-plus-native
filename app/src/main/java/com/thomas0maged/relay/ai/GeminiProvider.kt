package com.thomas0maged.relay.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Google AI Studio / Gemini free tier.
 * POST https://generativelanguage.googleapis.com/v1beta/models/<model>:generateContent?key=<key>
 */
class GeminiProvider(
    private val keyProvider: () -> String,
    private val model: String = "gemini-2.5-flash",
    private val baseUrl: String = "https://generativelanguage.googleapis.com"
) : ChatProvider {

    override val id: String = "gemini"
    override val label: String = "Gemini"

    override suspend fun reply(history: List<Turn>, system: String): ProviderReply =
        withContext(Dispatchers.IO) {
            val key = keyProvider()
            if (key.isBlank()) throw ProviderException(id, 0, "no API key set")

            val contents = JSONArray()
            for (t in history) {
                val part = JSONObject().put("text", t.text)
                val parts = JSONArray().put(part)
                contents.put(
                    JSONObject()
                        .put("role", if (t.role == "assistant") "model" else "user")
                        .put("parts", parts)
                )
            }

            val body = JSONObject().put("contents", contents)
            if (system.isNotBlank()) {
                body.put(
                    "system_instruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system)))
                )
            }

            val url = "$baseUrl/v1beta/models/$model:generateContent?key=$key"
            val req = Request.Builder()
                .url(url)
                .post(body.toString().toRequestBody(Http.json))
                .build()

            Http.client.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (!r.isSuccessful) throw ProviderException(id, r.code, "HTTP ${r.code}")
                val out = JSONObject(text)
                    .optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    .orEmpty()
                if (out.isBlank()) throw ProviderException(id, r.code, "empty reply")
                ProviderReply(out, id, model)
            }
        }
}
