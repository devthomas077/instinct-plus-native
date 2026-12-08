/*
 * Copyright 2026 Thomas Maged
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.thomas0maged.relay.preview

import com.example.compose.jetchat.BuildConfig
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** One row exactly as the worker serves it: no interpretation, no invention. */
data class Sent(val messageId: String, val inlineReply: String)

data class Row(
    val id: String,
    val out: Boolean,
    val body: String,
    val at: String?,
)

/**
 * The engine, unchanged in shape from the app that already runs on his phone: the same
 * `api/messages` read and the same `api/chat_stream` server-sent events. The page token is in the
 * base URL, and it is baked in at build time, never stored in this repository.
 */
object Relay {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    val configured: Boolean get() = BuildConfig.RELAY_BASE.isNotBlank()

    fun messages(): List<Row> {
        if (!configured) throw IOException("no token")
        val req = Request.Builder()
            .url(BuildConfig.RELAY_BASE + "api/messages")
            .header("cache-control", "no-store")
            .get()
            .build()
        client.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException("HTTP " + r.code)
            val arr = JSONObject(text).optJSONArray("messages") ?: return emptyList()
            val rows = ArrayList<Row>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optBoolean("deleted", false)) continue
                rows.add(
                    Row(
                        id = o.optString("id"),
                        out = o.optString("direction") == "out",
                        body = o.optString("body"),
                        at = if (o.isNull("created_at")) null else o.optString("created_at"),
                    ),
                )
            }
            return rows
        }
    }

    /**
     * The same route the app on his phone uses for the assistant: the row is written by the
     * worker, which then answers in its own time. `chat_stream` is the raw-model path and is not
     * this one; sending to it stored nothing and looked, on screen, like a message that vanished.
     */
    fun send(text: String): Sent {
        if (!configured) throw IOException("no token")
        val payload = JSONObject()
            .put("body", text)
            .put("model", "instinct")
            .put("quote_id", JSONObject.NULL)
        val req = Request.Builder()
            .url(BuildConfig.RELAY_BASE + "api/send")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
            .build()
        client.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                throw IOException("HTTP " + r.code + (if (body.isBlank()) "" else " " + body.take(160)))
            }
            val o = JSONObject(body)
            val msg = if (o.has("message") && !o.isNull("message")) o.optJSONObject("message") else null
            val inline = o.optJSONObject("reply")?.optString("body").orEmpty()
            return Sent(messageId = msg?.optString("id").orEmpty(), inlineReply = inline)
        }
    }

    /** What became of a send: the reply, once the worker has one. */
    fun replyStatus(messageId: String): JSONObject {
        val req = Request.Builder()
            .url(
                BuildConfig.RELAY_BASE + "api/reply_status?message_id=" +
                    java.net.URLEncoder.encode(messageId, "UTF-8"),
            )
            .header("cache-control", "no-store")
            .get()
            .build()
        client.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException("HTTP " + r.code)
            return JSONObject(body)
        }
    }

    /** A worker timestamp as the clock reads it here, or the raw value when it does not parse. */
    fun clock(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss",
        )
        for (p in patterns) {
            try {
                val f = SimpleDateFormat(p, Locale.US)
                f.timeZone = TimeZone.getTimeZone("UTC")
                val d = f.parse(iso) ?: continue
                val out = SimpleDateFormat("HH:mm", Locale.US)
                out.timeZone = TimeZone.getDefault()
                return out.format(d)
            } catch (e: Exception) {
                // try the next shape
            }
        }
        return iso
    }
}
