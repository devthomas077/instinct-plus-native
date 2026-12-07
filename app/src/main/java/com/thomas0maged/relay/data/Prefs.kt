package com.thomas0maged.relay.data

import android.content.Context
import java.util.Locale

object Prefs {
    private const val FILE = "relay.prefs"
    private const val LANG = "lang"
    private const val DIALECT = "dialect"
    private const val AUTO_SPEAK = "auto.speak"

    /** Arabic until he picks otherwise: this is his app, and one language everywhere. */
    fun lang(context: Context): String {
        val saved = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(LANG, null)
        if (saved == "ar" || saved == "en") return saved
        return "ar"
    }

    fun get(context: Context, key: String, fallback: String): String =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(key, fallback) ?: fallback

    fun put(context: Context, key: String, value: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(key, value).apply()
    }

    /** Which Arabic the assistant answers in. Empty means "let the server decide". */
    fun dialect(context: Context): String =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(DIALECT, "") ?: ""

    fun setDialect(context: Context, id: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(DIALECT, id).apply()
    }

    /**
     * Whether every answer is read out, not only the answers to a spoken turn. Off until he
     * turns it on: an answer read aloud on a phone that is sitting in a room with people in it
     * is the wrong thing to do by default.
     */
    fun autoSpeak(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(AUTO_SPEAK, false)

    fun setAutoSpeak(context: Context, on: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(AUTO_SPEAK, on).apply()
    }

    fun setLang(context: Context, lang: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(LANG, lang).apply()
    }
}
