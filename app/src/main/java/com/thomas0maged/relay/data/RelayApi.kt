package com.thomas0maged.relay.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The body of `api/send`: the fields the page sends, plus `thread` only when the link names one.
 * `JSONObject.has("thread")` is the control that matters: the page omits the key entirely in a room
 * without threads, so an empty string here would be a different request, not the same one.
 */
/**
 * A link with a path appended, keeping the query the link itself carries. A link that names its
 * thread does it in the query (`?thread=walk`), and plain concatenation would paste the path onto
 * the value (`?thread=walkapi/send`). The path goes in front of the query, the way a browser builds
 * it; a link with no query is unchanged.
 */
internal fun joinPath(root: String, path: String): String {
    val q = root.indexOf('?')
    if (q < 0) return root + path
    val tail = root.substring(q + 1)
    return root.substring(0, q) + path + (if (tail.isBlank()) "" else "?" + tail)
}

internal fun sendPayload(
    body: String,
    model: String?,
    quoteId: String?,
    thread: String,
    clientId: String? = null
): JSONObject {
    val p = JSONObject()
    p.put("body", body)
    p.put("model", model ?: "instinct")
    p.put("quote_id", if (quoteId == null) JSONObject.NULL else quoteId)
    if (thread.isNotBlank()) p.put("thread", thread)
    // The phone's own id for this row, the same on every attempt. A worker that reads it can drop
    // the second copy of a message it already has; until it does, the client asks the room first
    // (see Repo.retry). The same id on a retry is what makes a duplicate detectable at all.
    if (!clientId.isNullOrBlank()) p.put("client_msg_id", clientId)
    return p
}

class RelayApi(
    private val base: String,
    private val provider: (() -> String)? = null,
    /** The thread this link writes into, or "" for the room's own thread. Read per call, like the link. */
    private val threadProvider: (() -> String)? = null
) {

    /// The link is read per call, so a link changed in settings takes effect on the next request
    /// without rebuilding anything that holds an api.
    private val root: String get() = provider?.invoke() ?: base

    /**
     * The field is added only when a thread is named. The page does the same: `if(window.RELAY_THREAD)
     * p.thread=window.RELAY_THREAD`, so a room without threads gets a body with no `thread` key at
     * all. An empty string or a null would be a different request, and a worker that validates the
     * name would refuse it.
     */
    private val thread: String get() = threadProvider?.invoke()?.trim().orEmpty()

    /** The link with the path appended, query kept: see [joinPath]. */
    private fun at(path: String): String = joinPath(root, path)

    /** Where the worker serves an uploaded file; the token is already in the path. */

    /** Raw GET, for endpoints that return a document instead of a list. */
    fun raw(path: String): String {
        val c = java.net.URL(at(path)).openConnection() as java.net.HttpURLConnection
        c.requestMethod = "GET"
        c.connectTimeout = 15000
        c.readTimeout = 20000
        val code = c.responseCode
        val body = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) throw RuntimeException("HTTP " + code + " " + body.take(200))
        return body
    }

    /**
     * One image from one prompt. The worker owns the model call (Workers AI) and answers with the
     * picture itself, so the phone holds no provider key and no third-party branding lands in his
     * thread. Nothing here is a percentage: a single image has no real progress to report.
     */
    fun drawImage(prompt: String, side: Int = 1024): ByteArray {
        val q = java.net.URLEncoder.encode(prompt.trim(), "UTF-8")
        val c = java.net.URL(root + "api/image?prompt=" + q + "&size=" + side).openConnection() as java.net.HttpURLConnection
        c.requestMethod = "GET"
        c.connectTimeout = 20000
        c.readTimeout = 120000
        try {
            val code = c.responseCode
            if (code !in 200..299) {
                val err = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IOException("HTTP " + code + (if (err.isBlank()) "" else " " + err.take(160)))
            }
            val type = c.contentType.orEmpty()
            if (!type.startsWith("image/")) throw IOException("مش صورة: " + type.take(40))
            val bytes = c.inputStream.use { it.readBytes() }
            if (bytes.size < 3000) throw IOException("الصورة صغيرة: " + bytes.size)
            return bytes
        } finally {
            c.disconnect()
        }
    }

    /**
     * SSE stream from api/chat_stream. The server saves the row itself, so the
     * caller only needs the message_id from the done event.
     */
    fun streamChat(
        text: String,
        model: String?,
        onDelta: (String) -> Unit,
        onDone: (org.json.JSONObject) -> Unit,
        onError: (String) -> Unit,
        onOpen: () -> Unit = {},
        dialect: String? = null,
        history: List<Pair<String, String>>? = null,
        fork: Boolean = false,
        onStart: (org.json.JSONObject) -> Unit = {},
        clientNow: String? = null,
        clientTz: String? = null,
        clientLocale: String? = null
    ) {
        val payload = JSONObject().put("text", text)
        if (thread.isNotEmpty()) payload.put("thread", thread)
        if (!model.isNullOrBlank()) payload.put("model", model)
        if (!dialect.isNullOrBlank()) payload.put("dialect", dialect)
        // What the worker needs to answer in the right language and on the right date. The worker
        // treats the message's own language as the ruler and these as the fallback when the text is
        // ambiguous ("تمام", an emoji), so they travel with every turn. It also reads its own clock
        // for the date and uses client_now only to cross-check: a phone with a wrong clock must not
        // be why a reply is dated wrong. An empty value is sent as absent, and a worker that does
        // not know these fields yet ignores them, which is why old builds keep working.
        if (!clientNow.isNullOrBlank()) payload.put("client_now", clientNow)
        if (!clientTz.isNullOrBlank()) payload.put("client_tz", clientTz)
        if (!clientLocale.isNullOrBlank()) payload.put("client_locale", clientLocale)
        // A fork sends the branch it is standing in; the plain chat sends nothing and the
        // server reads the thread itself.
        // A fork is generated but never stored: the server thread stays exactly as it was.
        if (fork) payload.put("fork", true)
        if (!history.isNullOrEmpty()) {
            val arr = JSONArray()
            for ((role, content) in history) {
                arr.put(JSONObject().put("role", role).put("content", content))
            }
            payload.put("history", arr)
        }
        val req = Request.Builder().url(at("api/chat_stream"))
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody("application/json".toMediaTypeOrNull()))
            .build()
        client.newCall(req).execute().use { r ->
            // The stream is the app's other write path (the skins use it whenever the model is a
            // real one), so its status belongs in the log next to api/send's: a run that says "the
            // message went out" and a run that says "HTTP 200" are not the same claim.
            android.util.Log.i("I+", "http " + r.code + " url=" + RelayLink.redact(at("api/chat_stream")))
            if (!r.isSuccessful) {
                val body = r.body?.string().orEmpty()
                android.util.Log.w("I+", "http " + r.code + " url=" + RelayLink.redact(at("api/chat_stream")) + " body=" + RelayLink.redact(body))
                onError("HTTP " + r.code + (if (body.isBlank()) "" else " " + body.take(160)))
                return
            }
            onOpen()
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
                        try {
                            val o = JSONObject(data)
                            when (event) {
                                // The server names the send before it starts, so a client that
                                // loses the stream can ask api/reply_status about it later.
                                "start" -> onStart(o)
                                "delta" -> onDelta(o.optString("text"))
                                "done" -> {
                                    onDone(o)
                                    return
                                }
                                "error" -> {
                                    onError(o.optString("error", "error"))
                                    return
                                }
                            }
                        } catch (e: Exception) {
                        }
                    }
                }
            }
        }
    }

    /**
     * What a send that lost its stream became. The worker runs the generation as a job and
     * writes the reply itself, so this answers "pending" or the reply, minutes later.
     */
    fun replyStatus(messageId: String): org.json.JSONObject =
        getJson("api/reply_status?message_id=" + java.net.URLEncoder.encode(messageId, "UTF-8"))

    /** Server-side schedule: the worker sends it even when the phone is off. */
    fun schedule(body: String, atIso: String, model: String?): org.json.JSONObject {
        val payload = JSONObject().put("body", body).put("at", atIso)
        if (!model.isNullOrBlank()) payload.put("model", model)
        return postJson("api/schedule", payload)
    }

    fun scheduledList(): List<Sched> {
        val arr = getJson("api/scheduled").optJSONArray("scheduled") ?: return emptyList()
        val out = ArrayList<Sched>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                Sched(
                    id = o.optString("id"),
                    body = o.optString("body"),
                    sendAt = o.optString("send_at"),
                    status = o.optString("status")
                )
            )
        }
        return out
    }

    fun cancelScheduled(id: String) = postJson("api/schedule_cancel", JSONObject().put("id", id))

    /** Worker turns "بكرة ٥" into a real due time. 422 means it could not read a time. */
    fun parseTime(text: String): org.json.JSONObject {
        val o = try {
            postJson("api/parse_time", JSONObject().put("text", text))
        } catch (e: Exception) {
            val m = e.message ?: ""
            if (m.contains("unparsed")) throw java.io.IOException("unparsed")
            throw e
        }
        return o
    }

    /** Everything that changed since a timestamp, plus what got deleted. */
    fun syncSince(since: String, limit: Int = 100): SyncResult {
        val o = getJson(
            "api/sync?since=" + java.net.URLEncoder.encode(since, "UTF-8") + "&limit=" + limit
        )
        val msgs = ArrayList<Msg>()
        val arr = o.optJSONArray("messages")
        if (arr != null) for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            msgs.add(parse(m))
        }
        val del = ArrayList<String>()
        val d = o.optJSONArray("deleted")
        if (d != null) for (i in 0 until d.length()) {
            val row = d.optJSONObject(i) ?: continue
            val id = row.optString("id")
            if (id.isNotBlank()) del.add(id)
        }
        return SyncResult(msgs, del, o.optString("next_since", since))
    }

    fun searchAll(q: String, limit: Int = 30): List<Found> {
        val o = getJson(
            "api/search_all?q=" + java.net.URLEncoder.encode(q, "UTF-8") + "&limit=" + limit
        )
        val arr = o.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<Found>(arr.length())
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            out.add(
                Found(
                    id = r.optString("id"),
                    body = r.optString("body"),
                    createdAt = r.optString("created_at"),
                    archived = r.optBoolean("archived", false),
                    fileId = if (r.isNull("file_id")) null else r.optString("file_id")
                )
            )
        }
        return out
    }

    /** Worker reads an HTML page and gives back its text. */
    fun pageText(url: String): org.json.JSONObject {
        val o = getJson(
            "api/page_text?url=" + java.net.URLEncoder.encode(url, "UTF-8") + "&max=40000"
        )
        return o
    }

    /** Real web search through the worker proxy. */
    fun webSearch(q: String, limit: Int = 8): List<Hit> {
        val o = try {
            getJson("api/web_search?q=" + java.net.URLEncoder.encode(q, "UTF-8") + "&limit=" + limit)
        } catch (e: Exception) {
            val m = e.message ?: ""
            if (m.contains("no_results")) return emptyList()
            throw e
        }
        val arr = o.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<Hit>(arr.length())
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            out.add(Hit(r.optString("title"), r.optString("url"), r.optString("snippet")))
        }
        return out
    }

    /** Worker-side PDF text extraction; 422 means the file is pictures, not text. */
    fun pdfText(bytes: ByteArray): String {
        val req = Request.Builder().url(root + "api/pdf_text")
            .post(bytes.toRequestBody("application/pdf".toMediaTypeOrNull()))
            .build()
        client.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                if (r.code == 422) throw java.io.IOException("no_text")
                throw java.io.IOException("HTTP " + r.code + " " + text.take(160))
            }
            return org.json.JSONObject(text).optString("text", "")
        }
    }

    /** Honest check: does the worker answer a web-search route yet? */
    fun probeWebSearch(): String = try {
        val body = raw("api/web_search?q=test")
        "الـendpoint بيرد · " + body.take(120)
    } catch (e: Exception) {
        "لسه مش موجود · " + (e.message ?: e.javaClass.simpleName)
    }

    fun conversations(): List<Conv> {
        val o = getJson("api/conversations")
        val arr = o.optJSONArray("conversations") ?: return emptyList()
        val out = ArrayList<Conv>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            out.add(
                Conv(
                    id = c.optString("id"),
                    title = c.optString("title"),
                    lastMessage = c.optString("last_message"),
                    lastAt = c.optString("last_at"),
                    msgCount = c.optInt("msg_count"),
                    unread = c.optInt("unread")
                )
            )
        }
        return out
    }

    fun fileUrl(id: String): String = root + "api/file?id=" + java.net.URLEncoder.encode(id, "UTF-8")

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun getJson(path: String): JSONObject {
        val req = Request.Builder().url(at(path)).header("cache-control", "no-store").get().build()
        client.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                // The whole body, untruncated, so a run can prove what the wire actually said
                // instead of arguing about it from a bubble. Redacted like every other log line.
                android.util.Log.w("I+", "http " + r.code + " url=" + RelayLink.redact(at(path)) + " body=" + RelayLink.redact(text))
                throw IOException("HTTP " + r.code + (if (text.isBlank()) "" else " " + text.take(200)))
            }
            return JSONObject(text)
        }
    }

    private fun postJson(path: String, payload: JSONObject): JSONObject {
        val req = Request.Builder().url(at(path))
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        client.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            // The code on the way through too, not only on the way out: "the message went out" and
            // "HTTP 200" are not the same claim, and only the second one can be read back a month
            // later. Writes only: a GET polls every few seconds and would bury the line.
            android.util.Log.i("I+", "http " + r.code + " url=" + RelayLink.redact(at(path)))
            if (!r.isSuccessful) {
                // The whole body, untruncated, so a run can prove what the wire actually said
                // instead of arguing about it from a bubble. Redacted like every other log line.
                android.util.Log.w("I+", "http " + r.code + " url=" + RelayLink.redact(at(path)) + " body=" + RelayLink.redact(text))
                throw IOException("HTTP " + r.code + (if (text.isBlank()) "" else " " + text.take(200)))
            }
            return JSONObject(text)
        }
    }

    /** One request the person sent from the app, with where it stands. */
    data class ChangeRequest(
        val id: String,
        val body: String,
        val status: String,
        val note: String,
        val createdAt: String
    )

    /** The change requests, newest last. Empty when the worker has none or cannot be reached. */
    fun changeRequests(): List<ChangeRequest> {
        val out = mutableListOf<ChangeRequest>()
        try {
            val arr = getJson("api/requests").optJSONArray("requests") ?: return out
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    ChangeRequest(
                        id = o.optString("id"),
                        body = o.optString("body"),
                        status = o.optString("status"),
                        // The worker sends note as JSON null until someone answers, and optString
                        // turns that into the four letters "null". A request with no answer yet
                        // must have no note at all, so the screen shows no bubble for it.
                        note = if (o.isNull("note")) "" else o.optString("note"),
                        createdAt = o.optString("created_at")
                    )
                )
            }
        } catch (e: Exception) {
            // A screen that cannot read the list still has to show the box.
        }
        return out
    }

    /** Null when the worker took the request, otherwise what went wrong. */
    fun requestChange(body: String): String? = try {
        postJson("api/request", JSONObject().put("body", body))
        null
    } catch (e: Exception) {
        e.message ?: e.javaClass.simpleName
    }

    /**
     * The live chrome document. Null when nothing new arrived: either the worker answered
     * 304 to our stored tag, or it has no document or the body does not parse. The tag is
     * kept per process, so a fresh launch costs one full fetch and every later poll is a 304.
     */
    @Volatile
    private var uiTag: String? = null

    fun uiDoc(): UiConfig? = try {
        val b = Request.Builder().url(root + "api/ui").header("cache-control", "no-store")
        uiTag?.let { b.header("If-None-Match", it) }
        client.newCall(b.get().build()).execute().use { r ->
            if (r.code == 304) return null
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException("HTTP " + r.code + (if (text.isBlank()) "" else " " + text.take(200)))
            r.header("etag")?.takeIf { it.isNotBlank() }?.let { uiTag = it }
            UiConfig.parse(text)
        }
    } catch (e: Exception) {
        null
    }

    fun messages(): List<Msg> {
        val root = getJson("api/messages")
        val arr = root.optJSONArray("messages") ?: JSONArray()
        val out = ArrayList<Msg>(arr.length())
        for (i in 0 until arr.length()) out.add(parse(arr.getJSONObject(i)))
        return out
    }

    fun send(body: String, model: String?, quoteId: String?, clientId: String? = null): JSONObject =
        postJson("api/send", sendPayload(body, model, quoteId, thread, clientId))

    /** Newest page first is how the worker returns it; `older` pages back through history. */
    fun older(before: String, limit: Int = 30): List<Msg> {
        val root = getJson("api/older?before=" + java.net.URLEncoder.encode(before, "UTF-8") + "&limit=" + limit)
        val arr = root.optJSONArray("messages") ?: JSONArray()
        val out = ArrayList<Msg>(arr.length())
        for (i in 0 until arr.length()) out.add(parse(arr.getJSONObject(i)))
        return out
    }

    fun search(query: String): List<Msg> {
        val root = getJson("api/search?q=" + java.net.URLEncoder.encode(query, "UTF-8"))
        val arr = root.optJSONArray("results") ?: JSONArray()
        val out = ArrayList<Msg>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(parse(o))
        }
        return out
    }

    fun react(id: String, emoji: String) = postJson("api/react", JSONObject().put("id", id).put("emoji", emoji))

    fun pin(id: String, on: Boolean) = postJson("api/pin", JSONObject().put("id", id).put("on", on))

    fun edit(id: String, body: String) = postJson("api/edit", JSONObject().put("id", id).put("body", body))

    fun delete(id: String) = postJson("api/delete", JSONObject().put("id", id))

    /** Worker projects, the same list the page's sidebar shows. */
    fun projects(): List<Project> {
        val root = getJson("api/projects")
        val arr = root.optJSONArray("projects") ?: JSONArray()
        val out = ArrayList<Project>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                Project(
                    key = o.optString("key", o.optString("name", "")),
                    name = o.optString("name", o.optString("key", "")),
                    up = if (o.has("up") && !o.isNull("up")) o.optBoolean("up") else null
                )
            )
        }
        return out
    }

    /** Archived conversations, newest first as the worker sends them. */
    fun archives(): List<Archive> {
        val root = getJson("api/archives")
        val arr = root.optJSONArray("archives") ?: JSONArray()
        val out = ArrayList<Archive>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                Archive(
                    id = o.optString("id", ""),
                    title = o.optString("title", ""),
                    endedAt = o.optString("ended_at", ""),
                    msgCount = o.optInt("msg_count", 0),
                    project = if (o.has("project") && !o.isNull("project")) o.optString("project", "") else null
                )
            )
        }
        return out
    }

    /** Files the current conversation under a project and starts a fresh one. 409 means nothing to archive. */
    fun archive(project: String?): JSONObject {
        val payload = JSONObject()
        if (project.isNullOrBlank()) payload.put("project", JSONObject.NULL) else payload.put("project", project)
        return postJson("api/archive", payload)
    }

    fun models(): List<Model> {
        val root = getJson("api/models")
        val arr = root.optJSONArray("models") ?: JSONArray()
        val out = ArrayList<Model>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "")
            out.add(
                Model(
                    id = id,
                    label = o.optString("label", id),
                    dAr = o.optString("d_ar", ""),
                    dEn = o.optString("d_en", ""),
                    state = o.optString("state", ""),
                    skipLeftS = o.optInt("skip_left_s", 0)
                )
            )
        }
        return out
    }

    /** Daily allowance per provider, the same endpoint the page uses. */
    fun quota(): Quota {
        val root = getJson("api/quota")
        val arr = root.optJSONArray("providers") ?: JSONArray()
        val out = ArrayList<QuotaProvider>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(QuotaProvider(o.optString("p", ""), o.optInt("used", 0), o.optInt("cap", 0)))
        }
        return Quota(out, root.optString("reset_at", ""))
    }

    /** Raw body upload, as the site does: kind is image/audio/file, name and caption go in the query. */
    private class ProgressBody(
        private val bytes: ByteArray,
        private val type: okhttp3.MediaType?,
        private val onProgress: (Int) -> Unit
    ) : okhttp3.RequestBody() {
        override fun contentType(): okhttp3.MediaType? = type
        override fun contentLength(): Long = bytes.size.toLong()
        override fun writeTo(sink: okio.BufferedSink) {
            var off = 0
            val step = 64 * 1024
            val total = bytes.size.coerceAtLeast(1)
            while (off < bytes.size) {
                val n = minOf(step, bytes.size - off)
                sink.write(bytes, off, n)
                sink.flush()
                off += n
                onProgress(off * 100 / total)
            }
        }
    }

    fun upload(
        kind: String,
        name: String,
        caption: String,
        bytes: ByteArray,
        mime: String,
        onProgress: (Int) -> Unit = {}
    ): JSONObject {
        val url = root + "api/upload?kind=" + java.net.URLEncoder.encode(kind, "UTF-8") +
            "&name=" + java.net.URLEncoder.encode(name, "UTF-8") +
            "&caption=" + java.net.URLEncoder.encode(caption, "UTF-8")
        val req = Request.Builder().url(url)
            .post(ProgressBody(bytes, mime.toMediaTypeOrNull(), onProgress))
            .build()
        client.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                // The whole body, untruncated, so a run can prove what the wire actually said
                // instead of arguing about it from a bubble. Redacted like every other log line.
                android.util.Log.w("I+", "http " + r.code + " url=" + RelayLink.redact(url) + " body=" + RelayLink.redact(text))
                throw IOException("HTTP " + r.code + (if (text.isBlank()) "" else " " + text.take(200)))
            }
            return JSONObject(text)
        }
    }

    fun markRead(ids: List<String>) {
        if (ids.isEmpty()) return
        val arr = JSONArray()
        ids.forEach { arr.put(it) }
        val p = JSONObject()
        p.put("ids", arr)
        postJson("api/read", p)
    }

    companion object {
        private val FAIL_STATES = setOf(
            "failed", "error", "timeout", "no_reply", "noanswer", "no_answer", "dropped", "undelivered"
        )

        /** The worker ends an unanswered send with its own state (and sometimes an error line). */
        fun serverFailed(o: JSONObject): Boolean {
            val st = o.optString("state", "").lowercase()
            if (st in FAIL_STATES) return true
            val err = o.optString("error", "") + o.optString("error_message", "")
            return err.isNotBlank()
        }

        fun parse(o: JSONObject): Msg = Msg(
            id = o.optString("id", ""),
            direction = o.optString("direction", "in"),
            body = o.optString("body", ""),
            createdAt = if (o.isNull("created_at")) null else o.optString("created_at"),
            state = if (o.isNull("state")) null else o.optString("state"),
            deleted = o.optBoolean("deleted", false),
            pinned = o.optBoolean("pinned", false),
            fileId = if (o.isNull("file_id")) null else o.optString("file_id"),
            quoteId = if (o.isNull("quote_id")) null else o.optString("quote_id"),
            reactions = if (o.isNull("reactions")) null else o.get("reactions").toString(),
            fileKind = o.optJSONObject("file_meta")?.optString("kind"),
            fileName = o.optJSONObject("file_meta")?.optString("name"),
            fileSize = o.optJSONObject("file_meta")?.optLong("size", 0L) ?: 0L,
            failed = serverFailed(o),
            error = (o.optString("error", "") + o.optString("error_message", "")).ifBlank { null },
            model = o.optJSONObject("meta")?.optString("model")?.ifBlank { null },
            modelLabel = o.optJSONObject("meta")?.optString("label")?.ifBlank { null },
            metaFailed = o.optJSONObject("meta")?.optBoolean("failed", false) ?: false
        )
    }
}
