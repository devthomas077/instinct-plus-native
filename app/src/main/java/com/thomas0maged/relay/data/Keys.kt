package com.thomas0maged.relay.data

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL

/**
 * Provider keys typed by the user, kept on this phone only (SharedPreferences,
 * not encrypted) and used for one real test request per provider.
 */
object Keys {
    data class Prov(val id: String, val label: String, val needsAccount: Boolean)

    val LIST = listOf(
        Prov("gemini", "Gemini", false),
        Prov("groq", "Groq", false),
        Prov("cloudflare", "Cloudflare Workers AI", true)
    )

    private fun keyName(id: String) = "key." + id
    private fun acctName(id: String) = "key." + id + ".account"
    private fun onName(id: String) = "key." + id + ".on"

    fun get(ctx: Context, id: String): String = Prefs.get(ctx, keyName(id), "")
    fun account(ctx: Context, id: String): String = Prefs.get(ctx, acctName(id), "")
    fun set(ctx: Context, id: String, value: String) = Prefs.put(ctx, keyName(id), value.trim())
    fun setAccount(ctx: Context, id: String, value: String) = Prefs.put(ctx, acctName(id), value.trim())
    fun clear(ctx: Context, id: String) = Prefs.put(ctx, keyName(id), "")
    fun enabled(ctx: Context, id: String): Boolean = Prefs.get(ctx, onName(id), "1") == "1"
    fun setEnabled(ctx: Context, id: String, on: Boolean) = Prefs.put(ctx, onName(id), if (on) "1" else "0")

    /** Shows only the tail so a key on screen is never the whole key. */
    fun masked(value: String): String =
        if (value.isEmpty()) "مفيش مفتاح" else "••••" + value.takeLast(4)

    /** One real request against the provider, so the state on screen is measured, not assumed. */
    fun test(ctx: Context, id: String): String {
        val key = get(ctx, id)
        if (key.isEmpty()) return "مفيش مفتاح"
        return try {
            val url: String
            when (id) {
                "gemini" -> url = "https://generativelanguage.googleapis.com/v1beta/models?key=" + key
                "groq" -> url = "https://api.groq.com/openai/v1/models"
                else -> {
                    val acct = account(ctx, id)
                    if (acct.isEmpty()) return "محتاج Account ID"
                    url = "https://api.cloudflare.com/client/v4/accounts/" + acct + "/ai/models"
                }
            }
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.requestMethod = "GET"
            if (id != "gemini") c.setRequestProperty("Authorization", "Bearer " + key)
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            c.disconnect()
            if (code in 200..299) {
                "متصل · HTTP " + code
            } else {
                // What went wrong in words, not the provider's raw body on the screen.
                when (code) {
                    401, 403 -> "المفتاح مرفوض (كود " + code + ")"
                    404 -> "مش لاقي الحساب — راجع الـAccount ID (كود 404)"
                    429 -> "المزوّد بيقول استنى شوية (كود 429)"
                    else -> "مش متصل (كود " + code + ")"
                }
            }
        } catch (e: Exception) {
            "مفيش اتصال بالنت"
        }
    }
}
