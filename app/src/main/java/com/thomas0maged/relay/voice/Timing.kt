package com.thomas0maged.relay.voice

import android.util.Log

/**
 * The speed of the voice, measured on the phone instead of guessed: one line for the tap that
 * asked for sound, one for the engine being ready, and one for the moment sound starts.
 *
 * Read them back with: adb logcat -s I+VOICE
 */
object Timing {
    const val TAG = "I+VOICE"

    fun mark(stage: String, since: Long) {
        val now = System.currentTimeMillis()
        val delta = if (since > 0L) " +" + (now - since) + "ms" else ""
        Log.i(TAG, stage + delta)
    }

    /**
     * The first non-silent sample of a clip. Only a local engine can report this: the device's own
     * speech engine hands us no audio, so for that path [mark] at "first_utterance" is the closest
     * thing to the first sound.
     */
    fun firstSound(since: Long) = mark("first_sound", since)
}
