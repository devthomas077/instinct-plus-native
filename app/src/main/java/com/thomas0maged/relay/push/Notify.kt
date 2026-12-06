package com.thomas0maged.relay.push

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.thomas0maged.relay.MainActivity

object Notify {
    const val CH_SERVICE = "relay_service"
    const val CH_MESSAGES = "relay_messages"
    const val SERVICE_ID = 1001

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, "Connection", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Keeps Instinct+ connected so replies arrive"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                setLockscreenVisibility(Notification.VISIBILITY_SECRET)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_MESSAGES, "Replies", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A reply from Instinct"
            }
        )
    }

    fun serviceNotification(ctx: Context): Notification {
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(ctx, CH_SERVICE) else @Suppress("DEPRECATION") Notification.Builder(ctx)
        return b
            .setContentTitle("Instinct+")
            .setContentText("متصل — الردود بتوصلك")
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentIntent(open)
            .setOngoing(false)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
    }

    fun message(ctx: Context, title: String, body: String, messageId: String) {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            putExtra("message_id", messageId)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val open = PendingIntent.getActivity(
            ctx, messageId.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(ctx, CH_MESSAGES) else @Suppress("DEPRECATION") Notification.Builder(ctx)
        val n = b
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java)?.notify(messageId.hashCode(), n)
    }
}
