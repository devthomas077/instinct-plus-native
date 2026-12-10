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
 * Home-screen widget: the last answer, and a way to ask without opening the app.
 *
 * It never invents content and it never polls. The text is written by whoever saw the answer
 * arrive, the chat screen when the app is open ([remember]) and the push service when it is not,
 * and read here, because a widget process can be started long after the app was killed.
 * `updatePeriodMillis` stays 0 on purpose: repainting on a timer would spend the phone's battery
 * on a screen that is usually not even visible.
 */
class InstinctWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, build(context))
    }

    companion object {
        private const val KEY_LAST = "widget.last"
        private const val KEY_AT = "widget.at"
        private const val KEY_ID = "widget.id"

        /**
         * Keeps the widget in step with the chat; called whenever an answer lands, by the chat
         * when the app is open and by the push service when it is closed.
         *
         * Two answers can race (a push and a refresh), so each one carries its own stamp and an
         * older one never replaces a newer one on the home screen.
         */
        fun remember(context: Context, body: String, atMillis: Long, messageId: String = "") {
            val clean = body.replace(Regex("\\s+"), " ").trim()
            if (clean.isEmpty()) return
            val had = Prefs.get(context, KEY_AT, "").toLongOrNull() ?: 0L
            if (atMillis < had) return
            Prefs.put(context, KEY_LAST, clean.take(400))
            Prefs.put(context, KEY_AT, atMillis.toString())
            Prefs.put(context, KEY_ID, messageId)
            refresh(context)
        }

        /** The same RemoteViews the launcher is handed; the walk photographs this. */
        fun previewViews(context: Context): RemoteViews = build(context)

        /** What the widget currently holds, for the tests and the walk. */
        fun lastAnswer(context: Context): String = Prefs.get(context, KEY_LAST, "")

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
                    if (ar) "لسه مفيش رد — اسأل من هنا" else "No answer yet — ask from here"
                )
                views.setViewVisibility(R.id.widget_when, View.GONE)
            } else {
                views.setTextViewText(R.id.widget_last, body)
                views.setViewVisibility(R.id.widget_when, View.VISIBLE)
                // Locale.US on purpose: his phone is Arabic, and the default locale would print
                // the time in Arabic-Indic digits. Every number in this app is western.
                views.setTextViewText(
                    R.id.widget_when,
                    if (at > 0L) SimpleDateFormat("HH:mm", Locale.US).format(Date(at)) else ""
                )
            }
            views.setTextViewText(
                R.id.widget_ask,
                if (ar) "اكتب سؤالك…" else "Ask something…"
            )
            views.setTextViewText(R.id.widget_mic, if (ar) "بصوتك" else "Voice")

            // The answer opens the conversation on the message it came from.
            val open = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                putExtra("message_id", Prefs.get(context, KEY_ID, ""))
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            views.setOnClickPendingIntent(
                R.id.widget_last,
                PendingIntent.getActivity(
                    context, 1, open,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            views.setOnClickPendingIntent(R.id.widget_root, askIntent(context, WidgetAsk.MODE_TEXT, 2))
            views.setOnClickPendingIntent(R.id.widget_ask, askIntent(context, WidgetAsk.MODE_TEXT, 3))
            views.setOnClickPendingIntent(R.id.widget_mic, askIntent(context, WidgetAsk.MODE_VOICE, 4))
            return views
        }

        /**
         * The ask dialog, not the app. Asking from the home screen must not cost a launch of the
         * whole chat: the dialog is the surface, and it says so by staying on top of the home
         * screen.
         */
        private fun askIntent(context: Context, mode: String, code: Int): PendingIntent {
            val i = Intent(context, WidgetAsk::class.java).apply {
                putExtra(WidgetAsk.EXTRA_MODE, mode)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return PendingIntent.getActivity(
                context, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
