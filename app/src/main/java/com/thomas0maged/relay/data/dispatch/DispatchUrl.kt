package com.thomas0maged.relay.data.dispatch

import org.json.JSONObject
import java.io.UnsupportedEncodingException

/** A call the dispatcher refuses to make, with a sentence the model can act on. */
class DispatchError(message: String) : Exception(message)

/**
 * Turns a model's argument object into the exact URL the row describes.
 *
 * Every substituted value is percent-encoded, path and query alike. The rows in the file were
 * built by substituting raw examples, so a query value like `type:journal-article` or a path
 * value like `77.1.2.3` carries characters that mean something else once they sit in a URL. This
 * is the one place that decides the request, so it is the one place that encodes.
 */
object DispatchUrl {

    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    /** RFC 3986 unreserved characters stay; every other byte becomes %XX of its UTF-8 form. */
    fun encode(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (b in value.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (UNRESERVED.indexOf(ch) >= 0) sb.append(ch)
            else {
                sb.append('%')
                sb.append(Character.toUpperCase(Character.forDigit((c shr 4) and 0xF, 16)))
                sb.append(Character.toUpperCase(Character.forDigit(c and 0xF, 16)))
            }
        }
        return sb.toString()
    }

    /**
     * The model's input, checked against the row's own parameter list.
     *
     * Input is a JSON object of named arguments. A tool with exactly one parameter also accepts a
     * bare value, because a model that reads `input = "Cairo"` in the description will send
     * exactly that, and failing it on punctuation would cost a step for nothing.
     */
    fun args(tool: ApiTool, input: String): Map<String, String> {
        val raw = input.trim()
        val given = LinkedHashMap<String, String>()
        if (tool.params.isEmpty()) return given
        if (raw.isEmpty()) {
            // Falls through to the required check below, which names what is missing.
        } else if (raw.startsWith("{")) {
            val o = try {
                JSONObject(raw)
            } catch (e: Exception) {
                throw DispatchError("input starts with { but is not valid JSON: " + (e.message ?: "parse error"))
            }
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = o.opt(k) ?: continue
                if (v == JSONObject.NULL) continue
                given[k] = v.toString()
            }
        } else if (tool.params.size == 1) {
            given[tool.params[0].name] = raw.trim('"')
        } else {
            throw DispatchError(
                "input must be a JSON object with these keys: " +
                    tool.params.joinToString(", ") { it.name + (if (it.required) "" else "?") } +
                    ". Example: " + tool.exampleInput()
            )
        }

        for (p in tool.params) {
            val v = given[p.name]
            if (v == null || v.isBlank()) {
                given.remove(p.name)
                if (p.required) {
                    throw DispatchError(
                        "missing required argument \"" + p.name + "\" (" + p.type +
                            ", e.g. \"" + p.example + "\"). Input was: " + raw.take(200)
                    )
                }
                continue
            }
            given[p.name] = check(p, v.trim())
        }
        return given
    }

    private fun check(p: ApiParam, v: String): String = when (p.type) {
        "number" -> if (v.toDoubleOrNull() == null) {
            throw DispatchError("\"" + p.name + "\" must be a number, got \"" + v + "\"")
        } else v
        "integer" -> if (v.toLongOrNull() == null) {
            throw DispatchError("\"" + p.name + "\" must be an integer, got \"" + v + "\"")
        } else v
        "boolean" -> when (v.lowercase()) {
            "true", "1" -> "true"
            "false", "0" -> "false"
            else -> throw DispatchError("\"" + p.name + "\" must be true or false, got \"" + v + "\"")
        }
        else -> v
    }

    /**
     * The request URL: path placeholders filled in place, query parameters appended in the order
     * the row declares them, so a URL is reproducible from the same input.
     */
    fun build(tool: ApiTool, args: Map<String, String>): String {
        var url = tool.urlTemplate
        for (p in tool.params) {
            if (p.where != "path") continue
            val v = args[p.name]
            url = if (v != null) {
                url.replace("{" + p.name + "}", encode(v))
            } else {
                // An optional path parameter that was not given takes its segment with it,
                // rather than leaving a literal {name} in the request.
                url.replace("/{" + p.name + "}", "")
            }
        }
        val query = tool.params
            .filter { it.where == "query" }
            .mapNotNull { p -> args[p.name]?.let { p.name + "=" + encode(it) } }
        if (query.isNotEmpty()) url += (if (url.contains('?')) "&" else "?") + query.joinToString("&")
        if (url.contains('{')) throw DispatchError("the row left a placeholder unfilled: " + url)
        // Belt and braces: the catalog already raised the scheme, and nothing below it may send
        // cleartext, whatever a future row says.
        if (!url.startsWith("https://")) throw DispatchError("refusing a non-https request: " + url)
        return url
    }

    /** Kept for callers that build a value outside [build]; same rules. */
    @Throws(UnsupportedEncodingException::class)
    fun queryValue(value: String): String = encode(value)
}
