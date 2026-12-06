package com.thomas0maged.relay.data

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * Local-only state: the PIN that locks the app, the action log, and the
 * switches that decide which parts of the UI are shown. Nothing here talks
 * to the network.
 */
object Pin {
    private const val KEY = "pin.hash"

    private fun hash(pin: String, salt: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val out = md.digest((salt + ":" + pin).toByteArray())
        return out.joinToString("") { "%02x".format(it) }
    }

    fun has(context: Context): Boolean = Prefs.get(context, KEY, "").isNotEmpty()

    fun set(context: Context, pin: String) {
        val salt = (System.currentTimeMillis().toString() + pin.length)
        Prefs.put(context, KEY, salt + "$" + hash(pin, salt))
    }

    fun clear(context: Context) = Prefs.put(context, KEY, "")

    fun check(context: Context, pin: String): Boolean {
        val saved = Prefs.get(context, KEY, "")
        val cut = saved.indexOf('$')
        if (cut <= 0) return false
        val salt = saved.substring(0, cut)
        return saved.substring(cut + 1) == hash(pin, salt)
    }
}

/** Plain append-only record of what the app actually did, readable on the phone. */
object ActionLog {
    private fun file(context: Context) = File(context.filesDir, "actions.log")

    fun add(context: Context, line: String) {
        try {
            val f = file(context)
            f.appendText(RelayLog.stamp() + "  " + line + "\n")
            val lines = f.readLines()
            if (lines.size > 400) f.writeText(lines.takeLast(300).joinToString("\n") + "\n")
        } catch (e: Exception) {
        }
    }

    fun read(context: Context): String = try {
        val f = file(context)
        if (!f.exists()) "" else f.readLines().takeLast(200).joinToString("\n")
    } catch (e: Exception) {
        ""
    }

    fun clear(context: Context) {
        try {
            file(context).writeText("")
        } catch (e: Exception) {
        }
    }
}

/**
 * One send, timed stage by stage. Every stage is written to the event log the
 * moment it happens, so a send that hangs leaves the last line saying exactly
 * where it stopped. Readable in More without a computer.
 */
class Perf(private val context: Context, tag: String) {
    private val t0 = System.currentTimeMillis()
    private var prev = t0
    private var n = 0
    private val id = tag + "-" + (t0 % 1000000L)

    @Synchronized
    fun stage(name: String, extra: String = "") {
        val now = System.currentTimeMillis()
        n++
        val step = now - prev
        prev = now
        val tail = if (extra.isBlank()) "" else " · " + extra
        ActionLog.add(
            context,
            "perf " + id + " " + n + " " + name + " +" + step + "ms · إجمالي " + (now - t0) + "ms" + tail
        )
    }

    /** A line that is not one of the numbered stages: an error, or a note. */
    @Synchronized
    fun note(text: String) {
        ActionLog.add(context, "perf " + id + " " + text + " · إجمالي " + (System.currentTimeMillis() - t0) + "ms")
    }
}

object RelayLog {
    fun stamp(): String {
        val f = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US)
        return f.format(java.util.Date())
    }
}

/** Real switches: each one hides a real part of the screen when off. */
object Flags {
    const val SEARCH = "flag.search"
    const val ATTACH = "flag.attach"
    const val SKILLS = "flag.skills"

    fun on(context: Context, key: String): Boolean = Prefs.get(context, key, "1") == "1"

    fun set(context: Context, key: String, on: Boolean) = Prefs.put(context, key, if (on) "1" else "0")
}
