package com.thomas0maged.relay.data

import android.content.Context
import java.util.Locale

object Prefs {
    private const val FILE = "relay.prefs"
    private const val LANG = "lang"

    /** UI language follows the phone's language until the user picks one. */
    fun lang(context: Context): String {
        val saved = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(LANG, null)
        if (saved == "ar" || saved == "en") return saved
        return if (Locale.getDefault().language == "ar") "ar" else "en"
    }

    fun get(context: Context, key: String, fallback: String): String =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(key, fallback) ?: fallback

    fun put(context: Context, key: String, value: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(key, value).apply()
    }

    fun setLang(context: Context, lang: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(LANG, lang).apply()
    }
}
