package com.thomas0maged.relay.push

import org.json.JSONObject

data class Inbound(val id: String, val body: String)

/**
 * Contract with the worker (the sprint agent owns that side):
 *   server -> app  {"type":"message","message":{...same shape as an api/messages row...}}
 *   server -> app  {"type":"ping"}    app answers {"type":"pong"}
 *   app    -> server {"type":"hello"} sent once after connect
 */
object Frames {

    fun inbound(frame: String): Inbound? {
        val json = try {
            JSONObject(frame)
        } catch (e: Exception) {
            return null
        }
        val type = json.optString("type")
        val obj = if (type == "message" || type.isEmpty()) json.optJSONObject("message") else null
        val row = obj ?: return null
        if (row.optString("direction", "in") != "in") return null
        val id = row.optString("id")
        val body = row.optString("body")
        if (id.isEmpty() || body.isEmpty()) return null
        return Inbound(id, body)
    }

    fun isPing(frame: String): Boolean = frame.contains("\"ping\"") && !frame.contains("\"message\"")
}
