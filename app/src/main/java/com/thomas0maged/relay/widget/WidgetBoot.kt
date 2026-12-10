package com.thomas0maged.relay.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Puts the widget back after the phone restarts, or after this app is updated.
 *
 * A launcher restores its widgets on boot, but the RemoteViews it restores were built in a
 * process that no longer exists, so the answer on them can be a day old. This receiver rebuilds
 * them from what is on the phone the moment the system is up. It costs one broadcast on boot and
 * nothing at all in between: there is no timer anywhere in this widget.
 */
class WidgetBoot : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> InstinctWidget.refresh(context)
        }
    }
}
