package com.thomas0maged.relay.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ArcTopic(val id: String, val name: String, val count: Int, val lastTs: String)

data class ArcMsg(
    val id: String,
    val ts: String,
    val role: String,
    val body: String,
    val topic: String = "",
    val topicName: String = ""
) {
    val fromUser: Boolean get() = role.equals("user", true) || role.equals("thomas", true)
}

data class ArcTopicPage(val topic: String, val messages: List<ArcMsg>, val hasMore: Boolean)

data class ArcDoc(
    val id: String,
    val name: String,
    val kind: String,
    val url: String,
    val updatedAt: String,
    val excerpt: String
) {
    val isLog: Boolean get() = kind.equals("log", true)
}

data class ArcFile(
    val kind: String,
    val name: String,
    val url: String,
    val ts: String,
    val topic: String,
    val topicName: String
)

data class ArcHit(
    val id: String,
    val ts: String,
    val topic: String,
    val topicName: String,
    val body: String
)

/**
 * The archive is core, not a separate product: it reads the worker, which already holds the
 * token, so there is no login here, no Supabase client and no anon key in the app.
 *
 * Read only: this file has no write, delete or edit path anywhere.
 */
object Nest {
    val BASE: String
        get() = com.thomas0maged.relay.BuildConfig.RELAY_ORIGIN + "/b/" + com.thomas0maged.relay.BuildConfig.BRIDGE_TOKEN

    private const val PAGE = 60

    fun topics(): Pair<Int, List<ArcTopic>> {
        val o = JSONObject(get(BASE + "/archive"))
        val arr = o.optJSONArray("topics") ?: JSONArray()
        val out = ArrayList<ArcTopic>(arr.length())
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            out.add(
                ArcTopic(
                    id = t.optString("id", ""),
                    name = t.optString("name", t.optString("id", "")),
                    count = t.optInt("count", 0),
                    lastTs = t.optString("last_ts", "")
                )
            )
        }
        out.sortByDescending { it.lastTs }
        return Pair(o.optInt("total", 0), out)
    }

    fun topic(id: String, before: String = "", limit: Int = PAGE): ArcTopicPage {
        var url = BASE + "/archive/topic?id=" + URLEncoder.encode(id, "UTF-8") + "&limit=" + limit
        if (before.isNotBlank()) url += "&before=" + URLEncoder.encode(before, "UTF-8")
        val o = JSONObject(get(url))
        val arr = o.optJSONArray("messages") ?: JSONArray()
        val msgs = ArrayList<ArcMsg>(arr.length())
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            msgs.add(
                ArcMsg(
                    id = m.optString("id", ""),
                    ts = m.optString("ts", ""),
                    role = m.optString("role", ""),
                    body = m.optString("body", "")
                )
            )
        }
        return ArcTopicPage(o.optString("topic", id), msgs, o.optBoolean("has_more", false))
    }

    /**
     * The whole archive across topics, newest `limit` older than `before`, oldest first inside the
     * page. This is what lets the chat keep scrolling past the top of one topic into the one before.
     */
    fun all(before: String = "", limit: Int = PAGE): Pair<List<ArcMsg>, Boolean> {
        var url = BASE + "/archive/all?limit=" + limit
        if (before.isNotBlank()) url += "&before=" + URLEncoder.encode(before, "UTF-8")
        val o = JSONObject(get(url))
        val arr = o.optJSONArray("messages") ?: JSONArray()
        val out = ArrayList<ArcMsg>(arr.length())
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            out.add(
                ArcMsg(
                    id = m.optString("id", ""),
                    ts = m.optString("ts", ""),
                    role = m.optString("role", ""),
                    body = m.optString("body", ""),
                    topic = m.optString("topic", ""),
                    topicName = m.optString("topic_name", "")
                )
            )
        }
        return Pair(out, o.optBoolean("has_more", false))
    }

    fun search(q: String, limit: Int = 50): List<ArcHit> {
        val o = JSONObject(get(BASE + "/archive/search?q=" + URLEncoder.encode(q, "UTF-8") + "&limit=" + limit))
        val arr = o.optJSONArray("hits") ?: JSONArray()
        val out = ArrayList<ArcHit>(arr.length())
        for (i in 0 until arr.length()) {
            val h = arr.optJSONObject(i) ?: continue
            out.add(
                ArcHit(
                    id = h.optString("id", ""),
                    ts = h.optString("ts", ""),
                    topic = h.optString("topic", ""),
                    topicName = h.optString("topic_name", ""),
                    body = h.optString("body", "")
                )
            )
        }
        return out
    }

    /** Every file and link in the archive, newest first. A 404 means the worker has no such route yet. */
    fun files(): List<ArcFile> {
        val o = JSONObject(get(BASE + "/archive/files"))
        val arr = o.optJSONArray("items") ?: JSONArray()
        val out = ArrayList<ArcFile>(arr.length())
        for (i in 0 until arr.length()) {
            val f = arr.optJSONObject(i) ?: continue
            out.add(
                ArcFile(
                    kind = f.optString("kind", ""),
                    name = f.optString("name", ""),
                    url = f.optString("url", ""),
                    ts = f.optString("ts", ""),
                    topic = f.optString("topic", ""),
                    topicName = f.optString("topic_name", "")
                )
            )
        }
        return out
    }

    /** His own documents and the living log, newest first, plus when the worker last wrote them. */
    fun drive(): Pair<String, List<ArcDoc>> {
        val o = JSONObject(get(BASE + "/drive"))
        val arr = o.optJSONArray("items") ?: JSONArray()
        val out = ArrayList<ArcDoc>(arr.length())
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            out.add(
                ArcDoc(
                    id = d.optString("id", ""),
                    name = d.optString("name", ""),
                    kind = d.optString("kind", ""),
                    url = d.optString("url", ""),
                    updatedAt = d.optString("updated_at", ""),
                    excerpt = d.optString("excerpt", "")
                )
            )
        }
        out.sortByDescending { it.updatedAt }
        return Pair(o.optString("updated_at", ""), out)
    }

    fun saveDrive(ctx: Context, stamp: String, docs: List<ArcDoc>) {
        try {
            val arr = JSONArray()
            for (d in docs) {
                arr.put(
                    JSONObject().put("id", d.id).put("name", d.name).put("kind", d.kind)
                        .put("url", d.url).put("updated_at", d.updatedAt).put("excerpt", d.excerpt)
                )
            }
            val root = JSONObject().put("stamp", stamp).put("items", arr)
            File(ctx.filesDir, "arc_drive.json").writeText(root.toString())
        } catch (e: Exception) {
        }
    }

    fun cachedDrive(ctx: Context): Pair<String, List<ArcDoc>>? {
        val f = File(ctx.filesDir, "arc_drive.json")
        if (!f.exists()) return null
        return try {
            val root = JSONObject(f.readText())
            val arr = root.optJSONArray("items") ?: JSONArray()
            val out = ArrayList<ArcDoc>(arr.length())
            for (i in 0 until arr.length()) {
                val d = arr.optJSONObject(i) ?: continue
                out.add(
                    ArcDoc(
                        d.optString("id", ""), d.optString("name", ""), d.optString("kind", ""),
                        d.optString("url", ""), d.optString("updated_at", ""), d.optString("excerpt", "")
                    )
                )
            }
            Pair(root.optString("stamp", ""), out)
        } catch (e: Exception) {
            null
        }
    }

    /** The worker's own markdown for a topic. */
    fun exportMarkdown(topicId: String): String =
        get(BASE + "/archive/export?topic=" + URLEncoder.encode(topicId, "UTF-8"))

    // ---- the local cache: a topic opens with no network ----

    private fun cacheFile(ctx: Context, topicId: String) =
        File(ctx.filesDir, "arc_" + topicId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    fun saveTopic(ctx: Context, page: ArcTopicPage) {
        try {
            val arr = JSONArray()
            for (m in page.messages) {
                arr.put(
                    JSONObject()
                        .put("id", m.id).put("ts", m.ts).put("role", m.role).put("body", m.body)
                )
            }
            cacheFile(ctx, page.topic).writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    fun cachedTopic(ctx: Context, topicId: String): List<ArcMsg>? {
        val f = cacheFile(ctx, topicId)
        if (!f.exists()) return null
        return try {
            val arr = JSONArray(f.readText())
            val out = ArrayList<ArcMsg>(arr.length())
            for (i in 0 until arr.length()) {
                val m = arr.optJSONObject(i) ?: continue
                out.add(
                    ArcMsg(
                        m.optString("id", ""), m.optString("ts", ""),
                        m.optString("role", ""), m.optString("body", "")
                    )
                )
            }
            out
        } catch (e: Exception) {
            null
        }
    }

    fun saveTopics(ctx: Context, topics: List<ArcTopic>) {
        try {
            val arr = JSONArray()
            for (t in topics) {
                arr.put(
                    JSONObject().put("id", t.id).put("name", t.name)
                        .put("count", t.count).put("last_ts", t.lastTs)
                )
            }
            File(ctx.filesDir, "arc_topics.json").writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    fun cachedTopics(ctx: Context): List<ArcTopic>? {
        val f = File(ctx.filesDir, "arc_topics.json")
        if (!f.exists()) return null
        return try {
            val arr = JSONArray(f.readText())
            val out = ArrayList<ArcTopic>(arr.length())
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                out.add(
                    ArcTopic(
                        t.optString("id", ""), t.optString("name", ""),
                        t.optInt("count", 0), t.optString("last_ts", "")
                    )
                )
            }
            out
        } catch (e: Exception) {
            null
        }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "GET"
        c.connectTimeout = 15000
        c.readTimeout = 45000
        c.setRequestProperty("Accept", "application/json")
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) throw java.io.IOException("HTTP " + code)
        return text
    }
}
