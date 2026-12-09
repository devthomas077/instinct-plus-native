package com.thomas0maged.relay.data

/**
 * The worker answers a turn it gave up on with a saved row that says the reply took too long, and
 * marks it `meta.failed`. That row is a status, not an answer: drawn as a reply it reads as "the
 * app answered with an apology" and the real answer lands under it a moment later, which is what
 * run 48379839424 shows on screen.
 *
 * So the marker row never reaches the chat. The question it was replying to takes the failure
 * instead, which is where the retry lives: a retry that works then leaves nothing stale behind it.
 */
fun withoutGaveUpRows(rows: List<Msg>): List<Msg> {
    // A question that has a real answer is answered, whatever apology sits beside it: that is the
    // state after a retry that worked, and marking it failed there would leave a retry button under
    // an answer that arrived.
    val answered = rows.filter { !it.isOut && !it.metaFailed }.mapNotNull { it.quoteId }.toSet()
    val gaveUp = rows.filter { it.metaFailed && !it.isOut }
        .mapNotNull { it.quoteId }
        .filterNot { answered.contains(it) }
        .toSet()
    if (gaveUp.isEmpty() && rows.none { it.metaFailed }) return rows
    return rows
        .filterNot { it.metaFailed && !it.isOut }
        .map { m -> if (m.isOut && gaveUp.contains(m.id)) m.copy(failed = true) else m }
}
