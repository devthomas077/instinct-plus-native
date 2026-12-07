package com.thomas0maged.relay.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Live chrome config from the worker (GET api/ui). It carries strings, numbers, booleans and
 * string lists only: nothing here is executed, and nothing becomes a URL or an intent.
 * A missing key, a broken body or a failed fetch all fall back to what is compiled in the APK.
 */
/** One of the worker's themes: a name in both languages, its mode, and the page's own tokens. */
data class LiveTheme(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val dark: Boolean,
    val tokens: Map<String, String>
)

data class UiConfig(
    val version: Int = 0,
    val strings: Map<String, String> = emptyMap(),
    val numbers: Map<String, Int> = emptyMap(),
    val flags: Map<String, Boolean> = emptyMap(),
    val lists: Map<String, List<String>> = emptyMap(),
    val themes: List<LiveTheme> = emptyList()
) {
    fun str(key: String, fallback: String): String =
        strings[key]?.takeIf { it.isNotBlank() } ?: fallback

    fun num(key: String, fallback: Int): Int = numbers[key] ?: fallback

    fun flag(key: String, fallback: Boolean): Boolean = flags[key] ?: fallback

    fun list(key: String, fallback: List<String>): List<String> =
        lists[key]?.takeIf { it.isNotEmpty() } ?: fallback

    /**
     * base_ar / base_en, and only ever in the language the screen is wearing. A server label
     * with no value in that language falls through to the app's own string, because an English
     * label inside an Arabic screen is the mix-up that was complained about.
     */
    fun text(lang: String, base: String, fallback: String): String {
        str(base + "_" + lang, "").let { if (it.isNotEmpty()) return it }
        str(base, "").let { if (it.isNotEmpty() && base.endsWith("_" + lang)) return it }
        return fallback
    }

    fun textList(lang: String, base: String, fallback: List<String>): List<String> {
        list(base + "_" + lang, emptyList()).let { if (it.isNotEmpty()) return it }
        return list(base, fallback)
    }

    /** Fills {left} / {cap} style placeholders; the braces never reach the screen. */
    fun fill(template: String, values: Map<String, String>): String {
        var out = template
        for ((k, v) in values) out = out.replace("{" + k + "}", v)
        return out
    }

    /** "#RRGGBB" or "RRGGBB" only; anything else keeps the built-in colour. */
    fun color(key: String, fallback: Long): Long {
        val raw = strings[key]?.trim() ?: return fallback
        val hex = raw.removePrefix("#")
        if (hex.length != 6) return fallback
        return try {
            0xFF000000L or hex.toLong(16)
        } catch (e: Exception) {
            fallback
        }
    }

    companion object {
        private val KEY = Regex("^[a-z0-9_]{1,64}$")

        /** Theme ids are hyphenated: d-default, d-oled, d-ink. */
        private val THEME_ID = Regex("^[a-z0-9_-]{1,64}$")
        private const val MAX_TEXT = 400
        private const val MAX_ITEMS = 40

        fun parse(body: String?): UiConfig? {
            if (body.isNullOrBlank()) return null
            return try {
                val root = JSONObject(body)
                val data = root.optJSONObject("data") ?: return null
                val strings = HashMap<String, String>()
                val numbers = HashMap<String, Int>()
                val flags = HashMap<String, Boolean>()
                val lists = HashMap<String, List<String>>()
                val keys = data.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (!KEY.matches(key)) continue
                    when (val v = data.opt(key)) {
                        null -> {}
                        is String -> clean(v)?.let { safe -> strings[key] = safe }
                        is Boolean -> flags[key] = v
                        is Int -> numbers[key] = v
                        is Long -> numbers[key] = v.toInt()
                        is Double -> if (!v.isNaN() && !v.isInfinite()) numbers[key] = v.toInt()
                        is JSONArray -> {
                            val out = ArrayList<String>()
                            for (i in 0 until minOf(v.length(), MAX_ITEMS)) {
                                val item = v.opt(i)
                                if (item is String && item.isNotEmpty()) out.add(item.take(MAX_TEXT))
                            }
                            if (out.isNotEmpty()) lists[key] = out
                        }
                        else -> {}
                    }
                }
                UiConfig(
                    version = root.optInt("version", 0),
                    strings = strings,
                    numbers = numbers,
                    flags = flags,
                    lists = lists,
                    themes = parseThemes(data.optJSONArray("themes"))
                )
            } catch (e: Exception) {
                null
            }
        }

        /** data.themes: [{id, name_ar, name_en, dark, bg, accent, tokens{...}}]. Bad entries are dropped. */
        private fun parseThemes(arr: JSONArray?): List<LiveTheme> {
            if (arr == null) return emptyList()
            val out = ArrayList<LiveTheme>()
            for (i in 0 until minOf(arr.length(), 200)) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                if (id.isEmpty() || !THEME_ID.matches(id)) continue
                val tokens = HashMap<String, String>()
                o.optJSONObject("tokens")?.let { t ->
                    val k = t.keys()
                    while (k.hasNext()) {
                        val key = k.next()
                        val v = t.optString(key, "")
                        if (v.isNotEmpty() && v.length <= 32) tokens[key] = v
                    }
                }
                o.optString("bg", "").takeIf { it.isNotEmpty() }?.let { tokens.putIfAbsent("--bg", it) }
                o.optString("accent", "").takeIf { it.isNotEmpty() }?.let { tokens.putIfAbsent("--ac", it) }
                out.add(
                    LiveTheme(
                        id = id,
                        nameAr = o.optString("name_ar", "").take(60).ifBlank { id },
                        nameEn = o.optString("name_en", "").take(60).ifBlank { id },
                        dark = o.optBoolean("dark", true),
                        tokens = tokens
                    )
                )
            }
            return out
        }

        /** Rejects control characters and anything too long to be a label. */
        private fun clean(v: String): String? {
            if (v.length > MAX_TEXT) return null
            for (c in v) if (c < ' ') return null
            return v
        }
    }
}
