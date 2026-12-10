package com.thomas0maged.relay.voice

import android.content.Context
import com.thomas0maged.relay.data.Prefs

/**
 * What this phone has spent of the month's cloud characters. The plan's own counter cannot be read
 * from here (the key only speaks), so this counts what left the phone and the settings call it an
 * estimate. A new month starts from zero.
 */
object CloudCount {
    private const val SPENT = "voice.cloud.spent"
    private const val MONTH = "voice.cloud.month"

    fun spent(ctx: Context): Int {
        val now = Choices.monthKey(System.currentTimeMillis())
        val n = Prefs.get(ctx, SPENT, "0").toIntOrNull() ?: 0
        return Choices.spentIn(Prefs.get(ctx, MONTH, ""), n, now)
    }

    fun add(ctx: Context, chars: Int) {
        if (chars <= 0) return
        val now = Choices.monthKey(System.currentTimeMillis())
        val total = spent(ctx) + chars
        Prefs.put(ctx, MONTH, now)
        Prefs.put(ctx, SPENT, "" + total)
    }

    fun left(ctx: Context): Int = Choices.left(spent(ctx))
}
