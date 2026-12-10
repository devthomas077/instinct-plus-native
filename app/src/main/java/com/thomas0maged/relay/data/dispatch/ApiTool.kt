package com.thomas0maged.relay.data.dispatch

import org.json.JSONArray
import org.json.JSONObject

/** One parameter of one public API, exactly as dispatch-tools.json states it. */
data class ApiParam(
    val name: String,
    /** path or query. A path parameter sits in the URL itself and is encoded, not appended. */
    val where: String,
    /** string, number, integer or boolean. Checked before the request, not by the server. */
    val type: String,
    val required: Boolean,
    val example: String,
    val description: String
)

/**
 * One row of dispatch-tools.json, ready to be offered to the agent loop as a tool.
 *
 * The row's own words are kept: `description` is what the model reads to pick the tool, and
 * `rateLimitQuote` is the provider's sentence, not ours. Two rows are registered but held back
 * from the model (`hold`), because a tool that cannot answer is worse than no tool: the model
 * spends a step, gets a number with no label, and reports it to him as if it meant something.
 */
data class ApiTool(
    val id: String,
    val name: String,
    val description: String,
    val method: String,
    val urlTemplate: String,
    val params: List<ApiParam>,
    /** json or xml, so the response is shaped before it reaches a prompt. */
    val returns: String,
    val bucket: String,
    val category: String,
    val rateLimitQuote: String,
    val rateLimitSource: String,
    /** True when the row's own URL was plain http:// and the dispatcher serves it over https. */
    val upgradedToHttps: Boolean = false,
    /** Non-null when the row is registered but never offered to the model; the value says why. */
    val hold: String? = null
) {
    /** The name the model sees. Prefixed so a public API can never shadow a built-in tool. */
    val toolName: String get() = "api_" + id

    val ready: Boolean get() = hold == null

    fun param(name: String): ApiParam? = params.firstOrNull { it.name == name }

    val requiredParams: List<ApiParam> get() = params.filter { it.required }

    /**
     * The line the model picks this tool by: the row's own description, then the arguments, then
     * one worked input built from the row's examples. A model that has never seen this API can
     * copy the shape instead of guessing it, which is the difference between one step and three.
     */
    fun promptLine(): String {
        val sb = StringBuilder()
        sb.append(description.trim().trimEnd('.'))
        if (params.isEmpty()) {
            sb.append(". no arguments; input is ignored")
        } else {
            sb.append(". args: ")
            sb.append(params.joinToString(", ") { p ->
                p.name + ":" + p.type + (if (p.required) "" else "?")
            })
            sb.append(". input = ").append(exampleInput())
        }
        hold?.let { sb.append(" (held: ").append(it).append(")") }
        return sb.toString()
    }

    /** The smallest correct input for this row: every required argument, from the row's examples. */
    fun exampleInput(): String {
        val o = JSONObject()
        for (p in params) {
            if (!p.required) continue
            val v: Any = when (p.type) {
                "number" -> p.example.toDoubleOrNull() ?: 0.0
                "integer" -> p.example.toLongOrNull() ?: 0L
                "boolean" -> p.example.equals("true", true)
                else -> p.example
            }
            o.put(p.name, v)
        }
        return o.toString()
    }
}

/**
 * Reads dispatch-tools.json. The file is data, not code: nothing here knows any API by name, so a
 * row added to the file becomes a tool without a line of Kotlin.
 */
object DispatchCatalog {

    /**
     * Rows that stay in the file and out of the model's list.
     *
     * Datamuse needs a key from 2027-02-01, which the no-key rule forbids, and Daleelak answers
     * with numbers and ids that carry no label, so any answer built on it would be a guess. Both
     * are stopgaps; neither is a foundation.
     */
    val HOLDS: Map<String, String> = mapOf(
        "datamuse" to "a key becomes mandatory on 2027-02-01, and no-key is the rule",
        "daleelak" to "answers with numbers and ids and no labels, so the model cannot read it"
    )

    fun parse(json: String): List<ApiTool> {
        val arr = JSONArray(json)
        val out = ArrayList<ApiTool>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(one(o))
        }
        return out
    }

    fun one(o: JSONObject): ApiTool {
        val id = o.optString("id")
        val raw = o.optString("url_template")
        // Five rows in the file were written as http://. All five answer the same over https on
        // the same path (checked 2026-12-10, bodies compared), and Android refuses cleartext by
        // default, so the scheme is raised here instead of allowing cleartext for five hosts.
        val https = raw.startsWith("https://")
        val url = if (https) raw else raw.replaceFirst("http://", "https://")
        val params = ArrayList<ApiParam>()
        val ps = o.optJSONArray("params") ?: JSONArray()
        for (i in 0 until ps.length()) {
            val p = ps.optJSONObject(i) ?: continue
            params.add(
                ApiParam(
                    name = p.optString("name"),
                    where = p.optString("in", "query"),
                    type = p.optString("type", "string"),
                    required = p.optBoolean("required", false),
                    example = p.optString("example"),
                    description = p.optString("description")
                )
            )
        }
        return ApiTool(
            id = id,
            name = o.optString("name", id),
            description = o.optString("description"),
            method = o.optString("method", "GET"),
            urlTemplate = url,
            params = params,
            returns = o.optString("returns", "json"),
            bucket = o.optString("bucket"),
            category = o.optString("category"),
            rateLimitQuote = o.optString("rate_limit_quote"),
            rateLimitSource = o.optString("rate_limit_source"),
            upgradedToHttps = !https,
            hold = HOLDS[id]
        )
    }
}
