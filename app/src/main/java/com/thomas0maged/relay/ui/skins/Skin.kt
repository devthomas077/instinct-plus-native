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

    /**
     * Muse is the look the app opens on. He chose it from the frames of all three on his own
     * screen size (10 Dec): it was the only one with nothing clipped and nothing extra, and it
     * names the model and the time under every reply, which matters when there are eighty models
     * and the question is which one answered. A stored choice still wins: an install that has
     * `ui.skin` set keeps what it was given, and only an install that never chose moves.
     */
    fun current(context: Context): String {
        val v = Prefs.get(context, KEY, MUSE)
        return if (v == CLASSIC || v == MUSE || v == LASTCHAT || v == MINI) v else MUSE
    }

    fun set(context: Context, id: String) = Prefs.put(context, KEY, id)
}
