package com.thomas0maged.relay.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.thomas0maged.relay.MainActivity
import com.thomas0maged.relay.R
import com.thomas0maged.relay.data.Prefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Home-screen widget: the last answer, and a way back in.
 *
 * It never invents content: before the first answer it says so and only offers to open the
 * chat. The text is written by the chat screen as answers arrive ([remember]) and read here,
 * because a widget process can be started long after the app was killed.
 */
class InstinctWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, build(context))
    }

    companion object {
        private const val KEY_LAST = "widget.last"
        private const val KEY_AT = "widget.at"

        /** Keeps the widget in step with the chat; called whenever an answer lands. */
        fun remember(context: Context, body: String, atMillis: Long) {
            val clean = body.replace(Regex("\\s+"), " ").trim()
            if (clean.isEmpty()) return
            Prefs.put(context, KEY_LAST, clean.take(400))
            Prefs.put(context, KEY_AT, atMillis.toString())
            refresh(context)
        }

        /** The same RemoteViews the launcher is handed; the walk photographs this. */
        fun previewViews(context: Context): RemoteViews = build(context)

        /** Repaint every widget on the home screen. Silent when there are none. */
        fun refresh(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(context, InstinctWidget::class.java))
                if (ids == null || ids.isEmpty()) return
                val views = build(context)
                for (id in ids) manager.updateAppWidget(id, views)
            } catch (e: Exception) {
                // A widget that cannot repaint must never take the app down with it.
            }
        }

        private fun build(context: Context): RemoteViews {
            val ar = Prefs.lang(context) == "ar"
            val views = RemoteViews(context.packageName, R.layout.widget_instinct)

            val body = Prefs.get(context, KEY_LAST, "")
            val at = Prefs.get(context, KEY_AT, "").toLongOrNull() ?: 0L
            views.setTextViewText(R.id.widget_title, "Instinct+")
            if (body.isBlank()) {
                views.setTextViewText(
                    R.id.widget_last,
                    if (ar) "لسه مفيش رد — افتح واكتب أول سؤال" else "No answer yet — open and ask"
                )
                views.setViewVisibility(R.id.widget_when, View.GONE)
            } else {
                views.setTextViewText(R.id.widget_last, body)
                views.setViewVisibility(R.id.widget_when, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_when,
                    if (at > 0L) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at)) else ""
                )
            }
            views.setTextViewText(R.id.widget_action, if (ar) "اسأل بصوتك" else "Ask by voice")

            val open = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    context, 1, open,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            val voice = Intent(context, MainActivity::class.java).apply {
                action = "com.thomas0maged.relay.VOICE"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            views.setOnClickPendingIntent(
                R.id.widget_action,
                PendingIntent.getActivity(
                    context, 2, voice,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            return views
        }
    }
}
