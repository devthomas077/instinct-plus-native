package com.thomas0maged.relay.data

/**
 * What the app says to itself before it answers: the few past messages that match the question,
 * handed to the model as context.
 *
 * Kept out of the view model on purpose. It is a pure string function, so the shape of the block can
 * be tested on the JVM, and changing it never touches the send path.
 */
object Memory {

    const val HEADER = "من المحادثة السابقة، الأقرب لسؤاله:"

    /**
     * True for a row that is a recalled block and not something he wrote. The block is sent as its
     * own message so the model reads it as context; it is deleted right after, and this is how a
     * block left behind by a crash is found again on the next start.
     */
    fun isBlock(body: String?): Boolean = body != null && body.startsWith(HEADER)
    private const val PER_MESSAGE = 320

    /**
     * The recalled [rows] as one block, or "" when there is nothing worth prepending.
     * [maxChars] is the budget for the whole block: it stops before the limit rather than cutting a
     * message in half.
     */
    fun block(rows: List<Msg>, maxChars: Int = 2400): String {
        if (rows.isEmpty() || maxChars <= HEADER.length + 1) return ""
        val sb = StringBuilder(maxChars.coerceAtMost(HEADER.length + 512))
        sb.append(HEADER)
        var used = HEADER.length
        for (m in rows) {
            val body = m.body.trim()
            if (body.isEmpty()) continue
            val text = if (body.length > PER_MESSAGE) body.take(PER_MESSAGE) + "…" else body
            val who = if (m.isOut) "أنا: " else "انت: "
            val line = "- " + day(m.createdAt) + who + text
            if (used + line.length + 1 > maxChars) break
            sb.append('\n').append(line)
            used += line.length + 1
        }
        return if (used == HEADER.length) "" else sb.toString()
    }

    /** The date part of a stored timestamp, or nothing when the row has none. */
    private fun day(createdAt: String?): String {
        if (createdAt.isNullOrBlank()) return ""
        val date = createdAt.take(10)
        return if (date.length == 10 && date[4] == '-' && date[7] == '-') "[$date] " else ""
    }
}
