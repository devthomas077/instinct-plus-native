package com.thomas0maged.relay.data

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** One provider's daily allowance, exactly as api/quota returns it. */
data class QuotaProvider(val id: String, val used: Int, val cap: Int)

data class Quota(val providers: List<QuotaProvider>, val resetAt: String)

/** 0..100. A missing or zero cap gives 0 instead of a divide by zero. */
fun quotaPercent(used: Int, cap: Int): Int {
    if (cap <= 0) return 0
    val p = used * 100 / cap
    return if (p < 0) 0 else if (p > 100) 100 else p
}

/** Same thresholds the page uses: amber from 60%, red from 90%. */
fun quotaLevel(percent: Int): String = when {
    percent >= 90 -> "bad"
    percent >= 60 -> "warn"
    else -> "ok"
}

fun quotaLeft(used: Int, cap: Int): Int = if (cap - used < 0) 0 else cap - used

/** "HH:mm" on the phone from the worker's reset_at. Empty when the value cannot be read. */
fun resetClock(iso: String): String {
    if (iso.isBlank()) return ""
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss"
    )
    for (pat in patterns) {
        try {
            val inFmt = SimpleDateFormat(pat, Locale.US)
            inFmt.timeZone = TimeZone.getTimeZone("UTC")
            val d = inFmt.parse(iso) ?: continue
            return SimpleDateFormat("HH:mm", Locale.US).format(d)
        } catch (e: Exception) {
        }
    }
    return ""
}

fun providerName(id: String): String = when (id) {
    "wai" -> "Workers AI"
    "gemini" -> "Gemini"
    "groq" -> "Groq"
    "cohere" -> "Cohere"
    "openrouter" -> "OpenRouter"
    else -> id
}
