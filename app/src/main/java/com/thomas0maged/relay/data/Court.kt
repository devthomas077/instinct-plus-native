package com.thomas0maged.relay.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class CourtRound(val role: String, val text: String)

data class CourtRun(
    val id: String,
    val topic: String,
    val rounds: List<CourtRound>,
    val ts: String
) {
    fun round(role: String): CourtRound? = rounds.firstOrNull { it.role == role }
}

/** The worker named the role that failed, so the screen can say which one instead of faking it. */
class CourtRoleFailed(val role: String, val reason: String) :
    Exception("failed: " + role + " (" + reason + ")")

/**
 * The courtroom: prosecutor, defence, judge, one run per topic. The worker decides the content;
 * this app only asks and shows. A run that failed on one role is reported as failed, never
 * presented as a finished court.
 */
object Court {
    private val BASE: String
        get() = com.thomas0maged.relay.BuildConfig.RELAY_ORIGIN + "/b/" + com.thomas0maged.relay.BuildConfig.BRIDGE_TOKEN

    const val PROSECUTOR = "prosecutor"
    const val DEFENSE = "defense"
    const val JUDGE = "judge"

    fun start(topic: String, context: String, models: Map<String, String> = emptyMap()): CourtRun {
        val body = JSONObject().put("topic", topic)
        if (context.isNotBlank()) body.put("context", context)
        // The worker takes "model" for one model across the run and "models" per role. Both are
        // sent when they apply, so a worker that knows only one of them still gets a valid call.
        val chosen = models.filterValues { it.isNotBlank() }
        if (chosen.isNotEmpty()) {
            val distinct = chosen.values.distinct()
            if (distinct.size == 1) body.put("model", distinct.first())
            body.put("models", JSONObject(chosen as Map<*, *>))
        }
        val raw = post(BASE + "/court", body.toString())
        val o = JSONObject(raw)
        if (!o.optBoolean("ok", false)) {
            throw CourtRoleFailed(o.optString("failed_role", ""), o.optString("reason", "فشل"))
        }
        return parseRun(o)
    }

    /** The last courts, oldest first. */
    fun history(after: Int = 0): List<CourtRun> {
        val raw = get(BASE + "/court?after=" + after)
        val o = JSONObject(raw)
        val arr = o.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<CourtRun>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            out.add(parseRun(item))
        }
        return out
    }

    private fun parseRun(o: JSONObject): CourtRun {
        val rounds = ArrayList<CourtRound>()
        val arr: JSONArray? = o.optJSONArray("rounds")
        if (arr != null) for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            rounds.add(CourtRound(r.optString("role", ""), r.optString("text", "")))
        }
        return CourtRun(
            id = o.optString("id", ""),
            topic = o.optString("topic", ""),
            rounds = rounds,
            ts = o.optString("ts", "")
        )
    }

    private fun post(url: String, body: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 15000
        c.readTimeout = 180000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        // A failed run comes back as 502 with the role that failed in the body, so read the body
        // before deciding it is a plain HTTP error.
        if (code !in 200..299) {
            val named = failedRole(text)
            if (named != null) throw named
            throw java.io.IOException("HTTP " + code)
        }
        return text
    }

    /** {ok:false, reason, failed_role} anywhere in the body, or null when it is not that shape. */
    private fun failedRole(body: String): CourtRoleFailed? = try {
        val o = JSONObject(body)
        if (o.optBoolean("ok", true)) null
        else CourtRoleFailed(o.optString("failed_role", ""), o.optString("reason", "فشل"))
    } catch (e: Exception) {
        null
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "GET"
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("Accept", "application/json")
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) throw java.io.IOException("HTTP " + code)
        return text
    }
}
