package com.thomas0maged.relay.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

/** Local reminders: an alarm on this phone, no server involved. */
object Reminder {
    const val CHANNEL = "reminders"

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "التنبيهات", NotificationManager.IMPORTANCE_HIGH)
            )
        }
    }

    /** Returns what actually got scheduled, in words the screen can show. */
    fun schedule(ctx: Context, title: String, atMillis: Long): String {
        if (atMillis <= System.currentTimeMillis()) return "الوقت عدّى، مش هيتثبت تنبيه"
        ensureChannel(ctx)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(ctx, ReminderReceiver::class.java).apply {
            putExtra("title", title)
            putExtra("at", atMillis)
        }
        val pi = PendingIntent.getBroadcast(
            ctx,
            (atMillis % 100000).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val exact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
        return if (exact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            "التنبيه اتثبت بالدقيقة"
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            "التنبيه اتثبت تقريبي — أندرويد مش سامح بتنبيه بالدقيقة"
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: "تذكير"
        Reminder.ensureChannel(ctx)
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
        val pi = if (open != null) {
            PendingIntent.getActivity(
                ctx, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else null
        val n = NotificationCompat.Builder(ctx, Reminder.CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText("تذكير من Instinct+")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .apply { if (pi != null) setContentIntent(pi) }
            .build()
        nm.notify((System.currentTimeMillis() % 100000).toInt(), n)
        ActionLog.add(ctx, "reminder fired: " + title)
    }
}
