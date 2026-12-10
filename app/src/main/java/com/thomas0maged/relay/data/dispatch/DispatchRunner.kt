package com.thomas0maged.relay.data.dispatch

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** What the network answered. A plain value, so the runner can be tested without a network. */
data class HttpAnswer(val code: Int, val body: String, val contentType: String = "")

/**
 * One row, called.
 *
 * `call` never throws: every failure comes back as text the model reads as its observation, the
 * same contract the rest of the agent loop keeps. What it returns is what the model sees, so it
 * says what happened in the first line: the shaped body on success, `ERROR:` on a refusal, and
 * `RATE LIMITED:` when the dispatcher itself said no.
 */
class DispatchRunner(
    private val guard: DispatchGuard = DispatchGuard(),
    private val maxChars: Int = DispatchShape.MAX_CHARS,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val fetch: (String, String) -> HttpAnswer = ::httpGet
) {

    fun call(tool: ApiTool, input: String): String {
        if (!tool.ready) return "ERROR: " + tool.name + " is not available: " + (tool.hold ?: "held")
        val args = try {
            DispatchUrl.args(tool, input)
        } catch (e: DispatchError) {
            return "ERROR: " + e.message
        }
        val url = try {
            DispatchUrl.build(tool, args)
        } catch (e: DispatchError) {
            return "ERROR: " + e.message
        }

        val key = tool.id + " " + url
        guard.recall(key)?.let { (at, text) ->
            val age = (clock() - at) / 1000
            return "[same request made " + age + "s ago, not sent again] " + text
        }

        when (val v = guard.verdict(tool.id)) {
            is DispatchVerdict.Allowed -> Unit
            is DispatchVerdict.TooSoon ->
                return "RATE LIMITED: " + tool.name + " was called less than " + (guard.perToolGapMs / 1000) +
                    "s ago. Wait " + ceilSeconds(v.waitMs) + "s before calling it again. " +
                    "Do not retry in this turn; answer from what you have."
            is DispatchVerdict.OutOfBudget ->
                return "RATE LIMITED: " + v.why + " is spent. Wait " + ceilSeconds(v.waitMs) + "s. " +
                    "Do not retry in this turn; answer from what you have."
            is DispatchVerdict.Bury ->
                return "ERROR: " + tool.name + " was dropped: " + v.reason
        }

        guard.took(tool.id)
        val answer = try {
            fetch(url, if (tool.returns == "xml") "application/xml, text/xml;q=0.9, */*;q=0.8" else "application/json, */*;q=0.8")
        } catch (e: Exception) {
            return "ERROR: " + tool.name + " could not be reached: " + (e.message ?: e.javaClass.simpleName)
        }

        // A key is what the file promises not to need. A 401/403 means that promise changed, and
        // the rule is to drop the row rather than start carrying credentials for it.
        if (answer.code == 401 || answer.code == 403) {
            guard.bury(tool.id, "it answered HTTP " + answer.code + ", so it wants a key now")
            return "ERROR: " + tool.name + " answered HTTP " + answer.code + " for a keyless call. " +
                "This tool now needs a key, so it is off. Do not retry it."
        }
        if (answer.code !in 200..299) {
            return "ERROR: " + tool.name + " answered HTTP " + answer.code + ": " + answer.body.take(200).replace("\n", " ")
        }

        val shaped = DispatchShape.shape(answer.body, tool.returns, maxChars)
        guard.remember(key, shaped)
        return shaped
    }

    private fun ceilSeconds(ms: Long): Long = (ms + 999) / 1000
}

/**
 * GET, capped at 2 MB and decoded with the charset the server declares.
 *
 * The charset is not a detail: the Bank of Russia answers windows-1251 and the Czech National
 * Bank declares UTF-8, and reading either as the other turns every name into question marks that
 * the model would then quote back to him. Content-Type first, then the XML declaration, then
 * UTF-8, then windows-1252 as the last resort for a body that is not valid UTF-8.
 */
fun httpGet(url: String, accept: String): HttpAnswer {
    val c = URL(url).openConnection() as HttpURLConnection
    c.requestMethod = "GET"
    c.connectTimeout = 15_000
    c.readTimeout = 20_000
    c.instanceFollowRedirects = true
    // Named so a provider that publishes a limit can tell who is calling, and so nothing here
    // pretends to be a browser.
    c.setRequestProperty("User-Agent", "InstinctPlus/1.0 (Android; +https://relay.thomas0maged.workers.dev)")
    c.setRequestProperty("Accept", accept)
    try {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else (c.errorStream ?: c.inputStream)
        val bytes = stream?.use { input ->
            val buf = ByteArray(16 * 1024)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            while (total < 2_000_000) {
                val n = input.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                total += n
            }
            out.toByteArray()
        } ?: ByteArray(0)
        return HttpAnswer(code, decode(bytes, c.contentType.orEmpty()), c.contentType.orEmpty())
    } finally {
        c.disconnect()
    }
}

/** Content-Type charset, then the XML declaration, then UTF-8, then windows-1252. */
fun decode(bytes: ByteArray, contentType: String): String {
    if (bytes.isEmpty()) return ""
    val declared = charsetOf(contentType) ?: charsetOfXml(bytes)
    if (declared != null) {
        try {
            return String(bytes, charset(declared))
        } catch (e: Exception) {
            // An unknown or unsupported name: fall through to the guesses below.
        }
    }
    return try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(bytes))
            .toString()
    } catch (e: Exception) {
        String(bytes, charset("windows-1252"))
    }
}

private fun charset(name: String): java.nio.charset.Charset = java.nio.charset.Charset.forName(name.trim())

private fun charsetOf(contentType: String): String? {
    val i = contentType.lowercase().indexOf("charset=")
    if (i < 0) return null
    return contentType.substring(i + 8).trim().trim('"').substringBefore(';').ifBlank { null }
}

/** `<?xml version="1.0" encoding="windows-1251"?>` sits in plain ASCII, so it reads before decoding. */
private fun charsetOfXml(bytes: ByteArray): String? {
    val head = String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1)
    if (!head.startsWith("<?xml")) return null
    val m = Regex("""encoding\s*=\s*["']([A-Za-z0-9_.:-]+)["']""").find(head) ?: return null
    return m.groupValues[1]
}
