package com.thomas0maged.relay.data

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Four facts about the phone, said once, so nobody has to ask him for them: the model, the
 * Android version, how much RAM it has and how it is connected.
 *
 * Sent once per install and then never again. No screen, no prompt, no permission beyond the
 * two the app already holds, and nothing personal in it: no phone number, no account, no id
 * that ties to a person. The install id is a random string this app makes for itself.
 */
object Device {
    private const val ID_KEY = "install.id"
    private const val SENT_KEY = "device.sent"

    /** A random id for this install, made once and kept. Letters, digits and a dash only. */
    fun installId(ctx: Context): String {
        val have = Prefs.get(ctx, ID_KEY, "")
        if (have.length in 6..64) return have
        val bytes = ByteArray(9)
        java.security.SecureRandom().nextBytes(bytes)
        val id = "iplus-" + bytes.joinToString("") { String.format("%02x", it) }
        Prefs.put(ctx, ID_KEY, id)
        return id
    }

    private fun ramMb(ctx: Context): Long {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return mi.totalMem / (1024L * 1024L)
    }

    private fun conn(ctx: Context): String {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return "none"
        val cap = cm.getNetworkCapabilities(net) ?: return "none"
        return when {
            cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            cap.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "other"
        }
    }

    /** First launch after install, off the main thread, and silent whatever happens. */
    fun pingOnce(ctx: Context) {
        if (Prefs.get(ctx, SENT_KEY, "0") == "1") return
        val app = ctx.applicationContext
        Thread {
            try {
                val body = JSONObject()
                    .put("id", installId(app))
                    .put("model", android.os.Build.MODEL)
                    .put("manufacturer", android.os.Build.MANUFACTURER)
                    .put("sdk_int", android.os.Build.VERSION.SDK_INT)
                    .put("release", android.os.Build.VERSION.RELEASE)
                    .put("ram_mb", ramMb(app))
                    .put("conn", conn(app))
                val req = Request.Builder()
                    .url(com.thomas0maged.relay.BuildConfig.RELAY_BASE + "api/device")
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                OkHttpClient().newCall(req).execute().use { r ->
                    // Only a 200 means it landed; a failure is retried on the next launch.
                    if (r.isSuccessful) Prefs.put(app, SENT_KEY, "1")
                }
            } catch (e: Exception) {
            }
        }.start()
    }
}
