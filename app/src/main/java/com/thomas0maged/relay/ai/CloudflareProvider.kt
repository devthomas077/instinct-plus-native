package com.thomas0maged.relay.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Cloudflare Workers AI, free daily allowance on his own Cloudflare account.
 * POST https://api.cloudflare.com/client/v4/accounts/<account>/ai/run/<model>
 * Body {"messages":[...]}, reply at result.response
 */
class CloudflareProvider(
    private val accountProvider: () -> String,
    private val keyProvider: () -> String,
    private val model: String = "@cf/meta/llama-3.1-8b-instruct",
    private val baseUrl: String = "https://api.cloudflare.com"
) : ChatProvider {

    override val id: String = "cloudflare"
    override val label: String = "Cloudflare"

    override suspend fun reply(history: List<Turn>, system: String): ProviderReply =
        withContext(Dispatchers.IO) {
            val account = accountProvider()
            val key = keyProvider()
            if (account.isBlank()) throw ProviderException(id, 0, "no account id set")
            if (key.isBlank()) throw ProviderException(id, 0, "no API key set")

            val messages = JSONArray()
            if (system.isNotBlank()) messages.put(JSONObject().put("role", "system").put("content", system))
            for (t in history) messages.put(JSONObject().put("role", t.role).put("content", t.text))

            val body = JSONObject().put("messages", messages)
            val req = Request.Builder()
                .url("$baseUrl/client/v4/accounts/$account/ai/run/$model")
                .header("authorization", "Bearer $key")
                .post(body.toString().toRequestBody(Http.json))
                .build()

            Http.client.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (!r.isSuccessful) throw ProviderException(id, r.code, "HTTP ${r.code}")
                val result = JSONObject(text).optJSONObject("result")
                val out = result?.optString("response").orEmpty()
                if (out.isBlank()) throw ProviderException(id, r.code, "empty reply")
                ProviderReply(out, id, model)
            }
        }
}
