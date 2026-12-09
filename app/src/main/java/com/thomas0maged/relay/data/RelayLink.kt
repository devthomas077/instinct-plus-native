package com.thomas0maged.relay.data

import android.content.Context
import com.thomas0maged.relay.BuildConfig

/**
 * Where the app talks to the worker.
 *
 * The page token is a secret. It cannot sit in the repository, and it cannot sit in a published
 * APK either, because a release asset is public: anyone who downloaded it could read his chat.
 * So it is typed once on the phone and kept in Prefs, and the build value stays only as the
 * fallback for the walk and preview builds, which are handed a token when they are built.
 */
object RelayLink {

    private const val KEY = "relay.base"
    private const val ORIGIN = "https://relay.thomas0maged.workers.dev"

    /** What a successful check says. One string so the caller never parses prose. */
    const val OK = "Connected"

    /** The address in use, or "" when nothing is set anywhere. */
    fun get(context: Context): String {
        val saved = Prefs.get(context, KEY, "").trim()
        return if (saved.isNotEmpty()) saved else BuildConfig.RELAY_BASE.trim()
    }

    fun isSet(context: Context): Boolean = get(context).isNotBlank()

    /**
     * What he pasted, as a base URL: a full link is taken as it comes, a bare token becomes the
     * /r/ route it belongs to. "" means it cannot be a link at all.
     */
    fun normalise(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        if (t.startsWith("http://") || t.startsWith("https://")) return if (t.endsWith("/")) t else "$t/"
        if (t.matches(Regex("[A-Za-z0-9_-]{8,64}"))) return "$ORIGIN/r/$t/"
        return ""
    }

    fun save(context: Context, base: String) = Prefs.put(context, KEY, base)

    /** Everything that reaches a screen, a log or a crash message goes through here first. */
    fun redact(text: String?): String {
        if (text.isNullOrEmpty()) return ""
        return text.replace(Regex("(/r/|/b/)[A-Za-z0-9_-]{8,64}"), "$1...")
    }

    /** One real call, so a wrong link costs him one message instead of an afternoon. */
    fun check(base: String): String {
        if (base.isBlank()) return "No link set"
        return try {
            val c = java.net.URL(base + "api/messages").openConnection() as java.net.HttpURLConnection
            c.requestMethod = "GET"
            c.connectTimeout = 15000
            c.readTimeout = 20000
            val code = c.responseCode
            (if (code in 200..299) c.inputStream else c.errorStream)?.close()
            c.disconnect()
            if (code in 200..299) OK else "HTTP $code"
        } catch (e: Exception) {
            redact(e.message ?: e.javaClass.simpleName)
        }
    }
}
