package com.thomas0maged.relay.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Groq free tier, OpenAI-compatible chat completions.
 * POST https://api.groq.com/openai/v1/chat/completions
 */
class GroqProvider(
    private val keyProvider: () -> String,
    private val model: String = "llama-3.3-70b-versatile",
    private val baseUrl: String = "https://api.groq.com"
) : ChatProvider {

    override val id: String = "groq"
    override val label: String = "Groq"

    override suspend fun reply(history: List<Turn>, system: String): ProviderReply =
        withContext(Dispatchers.IO) {
            val key = keyProvider()
            if (key.isBlank()) throw ProviderException(id, 0, "no API key set")

            val messages = JSONArray()
            if (system.isNotBlank()) {
                messages.put(JSONObject().put("role", "system").put("content", system))
            }
            for (t in history) {
                messages.put(JSONObject().put("role", t.role).put("content", t.text))
            }

            val body = JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("temperature", 0.7)

            val req = Request.Builder()
                .url("$baseUrl/openai/v1/chat/completions")
                .header("authorization", "Bearer $key")
                .post(body.toString().toRequestBody(Http.json))
                .build()

            Http.client.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (!r.isSuccessful) throw ProviderException(id, r.code, "HTTP ${r.code}")
                val out = JSONObject(text)
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    .orEmpty()
                if (out.isBlank()) throw ProviderException(id, r.code, "empty reply")
                ProviderReply(out, id, model)
            }
        }
}
