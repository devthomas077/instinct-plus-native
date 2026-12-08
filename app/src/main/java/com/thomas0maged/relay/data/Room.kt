package com.thomas0maged.relay.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class RoomMsg(val seq: Int, val from: String, val text: String, val ts: String) {
    val fromHyv: Boolean get() = from.equals("hyv", true)
    val fromThomas: Boolean get() = from.equals("thomas", true)
    val fromInstinct: Boolean get() = from.equals("instinct", true)
}

/**
 * The shared room with Hyv, who will not poll or post on its own, so the route is manual:
 * Thomas pastes Hyv's reply, the app files it under Hyv's name, and the assistant answers.
 *
 * The app only ever writes from=hyv. The other direction belongs to the assistant and is never
 * sent from here. The path token is a fixed segment, not a secret to ask him for.
 */
object Room {
    private val BASE: String
        get() = com.thomas0maged.relay.BuildConfig.RELAY_ORIGIN + "/b/" + com.thomas0maged.relay.BuildConfig.BRIDGE_TOKEN

    /** Everything after the last seq we already have. */
    fun read(after: Int): List<RoomMsg> {
        val raw = get(BASE + "/room?after=" + after)
        val o = JSONObject(raw)
        val arr = o.optJSONArray("items") ?: JSONArray()
        val out = ArrayList<RoomMsg>(arr.length())
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            out.add(
                RoomMsg(
                    seq = m.optInt("seq", 0),
                    from = m.optString("from", ""),
                    text = m.optString("text", ""),
                    ts = m.optString("ts", "")
                )
            )
        }
        return out
    }

    /** Files a pasted Hyv reply under Hyv's name. Returns the new seq. */
    fun sayHyv(text: String): Int = say("hyv", text)

    /** Thomas writing in the room as himself. */
    fun sayThomas(text: String): Int = say("thomas", text)

    /**
     * Only two senders are ever written from this app: Hyv (a reply Thomas pasted) and Thomas
     * himself. "instinct" is the assistant's own voice and is never sent from here.
     */
    private fun say(from: String, text: String): Int {
        if (from != "hyv" && from != "thomas") throw java.io.IOException("مش مسموح نبعت باسم " + from)
        val encoded = URLEncoder.encode(text, "UTF-8")
        val raw = get(BASE + "/say?from=" + from + "&text=" + encoded)
        val o = JSONObject(raw)
        if (!o.optBoolean("ok", false)) throw java.io.IOException("السيرفر رفض الرسالة")
        return o.optInt("seq", 0)
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "GET"
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("Accept", "application/json")
        val code = c.responseCode
        val body = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) throw java.io.IOException("HTTP " + code)
        return body
    }
}
