package com.thomas0maged.relay.push

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.thomas0maged.relay.BuildConfig
import com.thomas0maged.relay.MainActivity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Firebase push. The worker holds the token and sends the notification when a
 * reply is ready, so a reply reaches him with the app closed.
 *
 * The token goes to the worker's devicetoken endpoint. If that endpoint is not
 * live yet the call fails quietly and is retried the next time the app opens.
 */
object Fcm {
    const val CH = "instinct"
    const val PREF_TOKEN = "fcm.token"
    const val PREF_OK = "fcm.registered"
    const val PREF_WHY = "fcm.lastError"
    const val PREF_AT = "fcm.lastTry"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences("relay.prefs", Context.MODE_PRIVATE)

    /** True once the worker has answered 2xx for this token. Settings shows this line. */
    fun isRegistered(ctx: Context): Boolean = prefs(ctx).getBoolean(PREF_OK, false)

    /** The last reason registration did not land, for the settings line and the log. */
    fun lastError(ctx: Context): String = prefs(ctx).getString(PREF_WHY, "").orEmpty()

    private fun note(ctx: Context, ok: Boolean, why: String) {
        prefs(ctx).edit()
            .putBoolean(PREF_OK, ok)
            .putString(PREF_WHY, if (ok) "" else why)
            .putLong(PREF_AT, System.currentTimeMillis())
            .apply()
    }

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH, "Instinct+", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "ردود إنستنكت والتنبيهات اللي بتوصل من السيرفر"
                enableVibration(true)
            }
        )
    }

    /** Called on start and on every token refresh. */
    fun start(ctx: Context) {
        ensureChannel(ctx)
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { t ->
                val token = if (t.isSuccessful) t.result else null
                com.thomas0maged.relay.data.ActionLog.add(
                    ctx,
                    "fcm token " + (if (token.isNullOrBlank()) "none: " + (t.exception?.message ?: "empty")
                    else "ok …" + token.takeLast(6))
                )
                if (!token.isNullOrBlank()) {
                    prefs(ctx).edit().putString(PREF_TOKEN, token).apply()
                    // The token is kept whether or not the send lands, so a later launch
                    // retries with it instead of waiting for a refresh that may never come.
                    Thread { register(ctx, token) }.start()
                }
            }
        } catch (e: Exception) {
            com.thomas0maged.relay.data.ActionLog.add(ctx, "fcm start failed: " + (e.message ?: ""))
        }
    }

    /**
     * The token lives under the bridge route, the same one the archive reads from:
     * /b/<bridge token>/devicetoken. Building it from RELAY_BASE produced
     * /b/<relay token>/devicetoken, which the worker answers with 404, so no device ever
     * registered and the worker had nothing to send to.
     */
    fun deviceTokenUrl(): String = deviceTokenUrls().first()

    /**
     * Two shapes, tried in order until one answers 2xx:
     *  - the bridge route /b/<bridge token>/devicetoken, which the worker answers 200 today
     *    (checked by hand: 200, devices went 0 -> 1)
     *  - the app's own /r/<relay token>/devicetoken, which the worker is adding; before that
     *    route existed it answered 404 "Not found", which is why devices stayed 0 for days.
     * Whichever one lands, the worker holds the token and the push works.
     */
    fun deviceTokenUrls(): List<String> = listOf(
        com.thomas0maged.relay.data.Nest.BASE.trimEnd('/') + "/devicetoken",
        BuildConfig.RELAY_BASE.trimEnd('/') + "/devicetoken"
    )

    /**
     * Sends the token, and when that fails keeps trying with a backoff while the app is
     * alive. The token stays in prefs the whole time, so the next launch tries again too.
     */
    fun register(ctx: Context, token: String) {
        val waits = longArrayOf(0, 30_000, 120_000, 300_000, 900_000)
        var lastWhy = ""
        for ((i, w) in waits.withIndex()) {
            if (w > 0) try { Thread.sleep(w) } catch (e: InterruptedException) { return }
            if (send(ctx, token)) return
            lastWhy = lastError(ctx)
            com.thomas0maged.relay.data.ActionLog.add(
                ctx, "fcm retry " + (i + 1) + "/" + waits.size + " after: " + lastWhy
            )
            // A token the server refuses outright will not start working on its own.
            if (lastWhy.startsWith("token rejected")) return
        }
        com.thomas0maged.relay.data.ActionLog.add(ctx, "fcm gave up this launch: " + lastWhy)
    }

    /** True when one of the two routes took the token. */
    fun send(ctx: Context, token: String): Boolean {
        val body = JSONObject()
            .put("token", token)
            .put("platform", "android")
            .put("package", BuildConfig.APPLICATION_ID)
            // So the worker can name the device instead of showing two anonymous tokens:
            // his own phone reads "SM-… / samsung", a CI emulator reads "sdk_gphone64… / Google".
            // The worker reads "model"; "device" is sent too so either name works.
            .put("model", android.os.Build.MODEL)
            .put("device", android.os.Build.MODEL)
            .put("manufacturer", android.os.Build.MANUFACTURER)
            // The same id the device ping sends, so the token row and the device row are one
            // device instead of two strangers.
            .put("install_id", com.thomas0maged.relay.data.Device.installId(ctx))
            .put("id", com.thomas0maged.relay.data.Device.installId(ctx))
            .toString()
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
        for (url in deviceTokenUrls()) {
            val shape = if (url.contains("/b/")) "/b/…/devicetoken" else "/r/…/devicetoken"
            val req = Request.Builder()
                .url(url)
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            try {
                client.newCall(req).execute().use { r ->
                    val resp = try { r.body?.string().orEmpty().take(100) } catch (e: Exception) { "" }
                    com.thomas0maged.relay.data.ActionLog.add(
                        ctx, "devicetoken " + shape + " " + r.code + " " + resp
                    )
                    if (r.isSuccessful) {
                        note(ctx, true, "")
                        return true
                    }
                    note(ctx, false, "HTTP " + r.code + " " + resp.take(60))
                }
            } catch (e: Exception) {
                note(ctx, false, "network: " + (e.message ?: "failed"))
                com.thomas0maged.relay.data.ActionLog.add(
                    ctx, "devicetoken " + shape + " failed: " + (e.message ?: "")
                )
            }
        }
        return false
    }

    /** Tapping the notification lands on the chat. */
    fun open(ctx: Context, messageId: String): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            putExtra("message_id", messageId)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            ctx, messageId.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun show(ctx: Context, title: String, body: String, messageId: String) {
        ensureChannel(ctx)
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(ctx, CH) else @Suppress("DEPRECATION") Notification.Builder(ctx)
        val n = b
            .setContentTitle(title.ifBlank { "Instinct+" })
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentIntent(open(ctx, messageId))
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java)?.notify(messageId.hashCode(), n)
    }
}

class FcmService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        getSharedPreferences("relay.prefs", MODE_PRIVATE).edit().putString(Fcm.PREF_TOKEN, token).apply()
        Thread { Fcm.register(this, token) }.start()
    }

    override fun onMessageReceived(m: RemoteMessage) {
        val d = m.data
        val title = d["title"] ?: m.notification?.title ?: "Instinct+"
        val body = d["body"] ?: m.notification?.body ?: ""
        val id = d["message_id"] ?: d["id"] ?: System.currentTimeMillis().toString()
        Fcm.show(this, title, body, id)
        // The home-screen widget shows the last answer, and with the app closed this is the only
        // place that sees it arrive.
        if (body.isNotBlank()) {
            com.thomas0maged.relay.widget.InstinctWidget.remember(this, body, System.currentTimeMillis(), id)
        }
    }
}
