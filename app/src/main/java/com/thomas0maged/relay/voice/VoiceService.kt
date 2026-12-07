package com.thomas0maged.relay.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.thomas0maged.relay.MainActivity

/**
 * Keeps voice mode alive with the screen off. Android stops an activity's microphone the moment
 * the screen locks, so hands-free listening runs from here, in the foreground, with a partial
 * wake lock and a notification that has one real Stop button.
 */
class VoiceService : Service() {

    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        lock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "instinctplus:voice")?.apply {
            setReferenceCounted(false)
            try { acquire(60 * 60 * 1000L) } catch (e: Exception) { }
        }
        channel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Voice.cancel()
            Voice.stopSpeaking()
            Voice.setHandsFree(false)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIF_ID, note())
        return START_STICKY
    }

    private fun channel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(CHANNEL, "الوضع الصوتي", NotificationManager.IMPORTANCE_LOW)
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
    }

    private fun note(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, VoiceService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = if (Build.VERSION.SDK_INT >= 26)
            Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setContentTitle("الوضع الصوتي شغال")
            .setContentText("بيسمعك ويرد بالصوت. دوس إيقاف لو خلصت.")
            .setSmallIcon(com.thomas0maged.relay.R.drawable.logo_instinct_mono)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "إيقاف", stop).build())
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        try { lock?.release() } catch (e: Exception) { }
        lock = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "voice"
        const val NOTIF_ID = 44
        const val ACTION_STOP = "com.thomas0maged.relay.voice.STOP"

        fun start(ctx: Context) {
            val i = Intent(ctx, VoiceService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, VoiceService::class.java))
        }
    }
}
