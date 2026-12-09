package com.thomas0maged.relay.ui.skins

import android.content.Context
import com.thomas0maged.relay.data.Prefs

/**
 * Which look the chat is drawn in. The data layer, the send path and the memory are the same in
 * every one of them: a skin changes the drawing only, so a look that breaks can be left behind
 * without touching a single message.
 */
object Skin {
    private const val KEY = "ui.skin"

    const val CLASSIC = "classic"
    const val MUSE = "muse"
    const val LASTCHAT = "lastchat"
    const val MINI = "mini"

    fun current(context: Context): String {
        val v = Prefs.get(context, KEY, CLASSIC)
        return if (v == MUSE || v == LASTCHAT || v == MINI) v else CLASSIC
    }

    fun set(context: Context, id: String) = Prefs.put(context, KEY, id)
}
