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
     * The worker writes the reply itself and streams it back as it goes. The callbacks arrive on
     * the calling thread, so the caller marshals them to the main thread itself.
     */
    fun streamChat(
        text: String,
        onDelta: (String) -> Unit,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (!configured) {
            onError("no token")
            return
        }
        val payload = JSONObject().put("text", text)
        val req = Request.Builder()
            .url(BuildConfig.RELAY_BASE + "api/chat_stream")
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody("application/json".toMediaTypeOrNull()))
            .build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) {
                val body = r.body?.string().orEmpty()
                onError("HTTP " + r.code + (if (body.isBlank()) "" else " " + body.take(160)))
                return
            }
            val src = r.body?.source()
            if (src == null) {
                onError("no body")
                return
            }
            var event = ""
            while (true) {
                val line = src.readUtf8Line() ?: break
                when {
                    line.startsWith("event:") -> event = line.removePrefix("event:").trim()
                    line.startsWith("data:") -> {
                        val data = line.removePrefix("data:").trim()
                        val o = try {
                            JSONObject(data)
                        } catch (e: Exception) {
                            null
                        } ?: continue
                        when (event) {
                            "delta" -> onDelta(o.optString("text"))
                            "done" -> {
                                onDone()
                                return
                            }
                            "error" -> {
                                onError(o.optString("error", "error"))
                                return
                            }
                        }
                    }
                }
            }
            onDone()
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
