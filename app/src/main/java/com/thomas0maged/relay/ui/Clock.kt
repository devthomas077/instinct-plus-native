package com.thomas0maged.relay.ui

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * "HH:mm" in the phone's own zone, from a timestamp the worker sent.
 *
 * The worker sends `2026-12-09T10:53:10.872168+00:00`, and printing the digits at 11..16 drew
 * 10:53 on a phone whose own clock said 12:53. MuseSkin, MiniChatSkin and the sidebar all took
 * those digits raw, so a Cairo phone read every time two hours behind. The offset inside the
 * string is the truth: read the instant in that offset, then print it where the phone is. A row
 * that arrives with +02:00 and one with +00:00 for the same moment draw the same time.
 */
internal fun localClock(iso: String?): String {
    if (iso == null || iso.length < 19) return ""
    return try {
        val inFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        inFmt.timeZone = offsetOf(iso)
        val d = inFmt.parse(iso.substring(0, 19)) ?: return ""
        // No timezone on this one on purpose: it prints in the phone's zone, which is the point.
        SimpleDateFormat("HH:mm", Locale.US).format(d)
    } catch (e: Exception) {
        ""
    }
}

/** The offset at the end of an ISO stamp, or UTC when the string carries none. */
private fun offsetOf(iso: String): TimeZone {
    if (iso.endsWith("Z", ignoreCase = true)) return TimeZone.getTimeZone("GMT")
    val m = Regex("([+-])(\\d{2}):?(\\d{2})$").find(iso) ?: return TimeZone.getTimeZone("GMT")
    return TimeZone.getTimeZone(
        "GMT" + m.groupValues[1] + m.groupValues[2] + ":" + m.groupValues[3]
    )
}
